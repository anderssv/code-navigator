package no.f12.codenavigator.navigation.stringconstant

import no.f12.codenavigator.navigation.relations.callgraph.AnonymousBodies
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.bytecode.ScanResult
import no.f12.codenavigator.navigation.bytecode.UnsupportedBytecodeVersionException
import java.io.File

object StringConstantScanner {

    fun scan(classDirectories: List<File>, pattern: Regex): ScanResult<List<StringConstantMatch>> {
        val matches = mutableListOf<StringConstantMatch>()
        val declared = mutableMapOf<ClassName, Set<String>>()
        val skipped = mutableListOf<UnsupportedBytecodeVersionException>()

        classDirectories
            .filter { it.exists() }
            .forEach { dir ->
                dir.walkTopDown()
                    .filter { it.isFile && it.extension == "class" }
                    .forEach { classFile ->
                        try {
                            StringConstantExtractor.declaredMethods(classFile).let { (cls, methods) -> declared[cls] = methods }
                            StringConstantExtractor.extract(classFile)
                                .filter { pattern.containsMatchIn(it.value) }
                                .let { matches.addAll(it) }
                        } catch (e: UnsupportedBytecodeVersionException) {
                            skipped.add(e)
                        }
                    }
            }

        // A literal inside a lambda or coroutine body is shown under the function it is written in.
        val inSource = matches.map { m ->
            val source = AnonymousBodies.sourceMethodOf(MethodRef(m.className, m.methodName), declared)
            m.copy(className = source.className, methodName = source.methodName)
        }.distinct()

        return ScanResult(
            data = inSource.sortedWith(compareBy({ it.className.value }, { it.methodName }, { it.value })),
            skippedFiles = skipped,
        )
    }
}
