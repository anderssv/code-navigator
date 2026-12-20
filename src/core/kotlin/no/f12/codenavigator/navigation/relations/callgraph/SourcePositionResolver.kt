package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.registry.TaskRegistry
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File

/**
 * Turns a source position (`file` + `line`, as in a diff or a stack trace) into what find-usages searches for, from
 * the line numbers the compiler wrote into the class files. No fully qualified name needed.
 */
object SourcePositionResolver {

    sealed interface Target {
        data class Method(val owner: String, val name: String) : Target
        data class Type(val owner: String) : Target
        /** The line is not inside any declaration: package, imports, a comment or a blank line between declarations. */
        data class None(val reason: String) : Target
    }

    internal data class MethodLines(val owner: String, val name: String, val lines: List<Int>) {
        val first: Int get() = lines.min()
        val last: Int get() = lines.max()

        /** Inlined library code gets line numbers past the end of the file: they say nothing about where this method is. */
        fun within(lineCount: Int?): MethodLines? =
            if (lineCount == null) this else lines.filter { it <= lineCount }.takeIf { it.isNotEmpty() }?.let { copy(lines = it) }
    }

    internal data class ClassLines(val owner: String, val packageDir: String, val fileName: String, val methods: List<MethodLines>)

    /** A function's header sits just above its first body line; this is how far above the header may be. */
    private const val HEADER_LINES = 3

    /** Every class's source file and method line ranges, scanned once, for any number of lookups. */
    class Index internal constructor(private val classes: List<ClassLines>) {

        /** [sourceLines] is the file's text when it can be read; it tells a blank or import line from an annotation line. */
        fun resolve(file: String, line: Int, sourceLines: List<String>? = null): Target {
            val normalized = file.replace('\\', '/')
            val fileName = normalized.substringAfterLast('/')
            val matching = classes.filter { c ->
                c.fileName == fileName && (!normalized.contains('/') || normalized.endsWith(if (c.packageDir.isEmpty()) fileName else "${c.packageDir}/$fileName"))
            }
            val topLevel = matching.map { it.owner }.filter { !it.contains('$') }
            require(topLevel.isNotEmpty()) {
                "No compiled classes come from $file. Check the path (relative paths are matched by package directory and file name) and that it is compiled."
            }
            val methods = matching.flatMap { it.methods }.mapNotNull { it.within(sourceLines?.size) }
            val text = sourceLines?.getOrNull(line - 1)?.trim()
            if (text != null && (text.isEmpty() || text.startsWith("import ") || text.startsWith("package ") || text.startsWith("//") || text.startsWith("/*") || text.startsWith("*"))) {
                return Target.None(OUTSIDE)
            }
            val constructorHeader = methods.firstOrNull { it.name == "<init>" && it.first == line }
            if (constructorHeader != null) return Target.Type(constructorHeader.owner)

            val containing = methods.filter { it.name != "<init>" && line in it.first..it.last }.minByOrNull { it.last - it.first }
            if (containing != null) return Target.Method(containing.owner, containing.name)

            val below = methods.filter { it.name != "<init>" && it.first > line && it.first - line <= HEADER_LINES }.minByOrNull { it.first }
            if (below != null && methods.none { it.name == "<init>" && line in it.first..it.last }) return Target.Method(below.owner, below.name)

            // Property initialisers and init blocks run in the constructor: a change there is a change to the class.
            methods.firstOrNull { it.name == "<init>" && line in it.first..it.last }?.let { return Target.Type(it.owner) }
            return Target.None(OUTSIDE)
        }
    }

    fun index(classDirectories: List<File>): Index {
        val classes = mutableListOf<ClassLines>()
        classDirectories.filter { it.exists() }.forEach { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "class" }.forEach { classFile -> scan(classFile)?.let { classes += it } }
        }
        return Index(classes)
    }

    private const val OUTSIDE = "not inside a declaration (package, imports or between declarations)"

    fun resolve(classDirectories: List<File>, file: String, line: Int, baseDir: File? = null): Target =
        index(classDirectories).resolve(file, line, sourceLines(file, baseDir))

    /** The file's lines, when [file] can be found as given or under [baseDir]. */
    fun sourceLines(file: String, baseDir: File?): List<String>? =
        listOfNotNull(baseDir?.let { File(it, file) }, File(file)).firstOrNull { it.isFile }?.readLines()

    private fun scan(classFile: File): ClassLines? {
        val reader = ClassReader(classFile.readBytes())
        val owner = reader.className.replace('/', '.')
        val packageDir = reader.className.substringBeforeLast('/', "")
        var source: String? = null
        val methods = mutableListOf<MethodLines>()
        reader.accept(object : ClassVisitor(Opcodes.ASM9) {
            override fun visitSource(s: String?, debug: String?) {
                source = s
            }

            override fun visitMethod(access: Int, name: String, descriptor: String?, signature: String?, exceptions: Array<out String>?): MethodVisitor? {
                if (access and (Opcodes.ACC_SYNTHETIC or Opcodes.ACC_BRIDGE) != 0) return null
                if (name == "<clinit>" || name.contains('$')) return null
                return object : MethodVisitor(Opcodes.ASM9) {
                    val lines = mutableSetOf<Int>()
                    override fun visitLineNumber(line: Int, start: Label?) { lines += line }
                    override fun visitEnd() {
                        if (lines.isNotEmpty()) methods += MethodLines(owner, name, lines.sorted())
                    }
                }
            }
        }, ClassReader.SKIP_FRAMES)
        return source?.let { ClassLines(owner, packageDir, it, methods) }
    }

    /** Replaces `file` + `line` with the find-usages properties they point at; other properties pass through. */
    fun toUsageProperties(classDirectories: List<File>, properties: Map<String, String?>, baseDir: File? = null): Map<String, String?> {
        val file = properties[TaskRegistry.POSITION_FILE.name] ?: return properties
        val line = properties[TaskRegistry.POSITION_LINE.name]?.toIntOrNull()
            ?: throw IllegalArgumentException("'${TaskRegistry.POSITION_FILE.name}' needs '${TaskRegistry.POSITION_LINE.name}' (a line number) too")
        val rest = properties - TaskRegistry.POSITION_FILE.name - TaskRegistry.POSITION_LINE.name
        return when (val target = resolve(classDirectories, file, line, baseDir)) {
            is Target.None -> throw IllegalArgumentException("$file:$line is ${target.reason}; give the line of a method or class")
            is Target.Method -> rest + mapOf(TaskRegistry.OWNER_CLASS.name to target.owner, TaskRegistry.METHOD.name to target.name)
            is Target.Type -> rest + mapOf(TaskRegistry.TYPE.name to target.owner)
        }
    }
}
