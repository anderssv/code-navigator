package no.f12.codenavigator.navigation.ktor

import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File

/** An HTTP endpoint as Ktor routing builds it, with the guards (authenticate, the project's own wrappers) around it. */
data class Endpoint(val verb: String, val path: String, val guards: List<String>) {
    override fun toString(): String = "$verb $path" + if (guards.isEmpty()) "" else ", inside ${guards.joinToString(" → ")}"
}

/**
 * Ktor routes rebuilt from compiled classes. A routing call (`post("/submit") { … }`) leaves its path as a string
 * constant right before the call and its handler as a lambda (a class, or an invokedynamic method); `route`,
 * `authenticate` and the project's own wrapper functions nest the same way. Reading those gives, for any handler
 * body, its verb, full path and guards, and for any path the test classes that call it over HTTP.
 */
class KtorRoutes private constructor(
    private val defs: List<Def>,
    private val classStrings: Map<ClassName, Set<String>>,
    private val graph: CallGraph,
) {

    /** ROOT: `routing { }`, where a route tree starts; what calls it (an app module, a test) isn't part of the routes. */
    internal enum class Kind { ROOT, VERB, ROUTE, AUTH, WRAPPER, OTHER }

    internal sealed interface Lambda {
        data class Method(val ref: MethodRef) : Lambda
        data class Type(val cls: ClassName) : Lambda
    }

    internal data class Def(val caller: MethodRef, val kind: Kind, val name: String, val strings: List<String>, val lambda: Lambda, val target: MethodRef)

    /** [viaTest]: reached through test code, e.g. an E2E harness that installs the app's routes itself. */
    private data class Context(val segments: List<String>, val guards: List<String>, val viaTest: Boolean = false)

    fun all(): List<Endpoint> = defs.filter { it.kind == Kind.VERB }.flatMap(::endpointsFor).distinct()

    /** The endpoints whose handler is [method] (or a lambda written inside that handler). Empty for anything else. */
    fun endpointsOf(method: MethodRef): List<Endpoint> = handlerDefs(method, mutableSetOf()).flatMap(::endpointsFor).distinct()

    /** Test classes that use [endpoint]'s path as a string, which is how testApplication tests call it. */
    fun testsCalling(endpoint: Endpoint): Set<ClassName> {
        val pattern = Regex(endpoint.path.split('/').joinToString("/") { seg ->
            if (seg.startsWith("{") && seg.endsWith("}")) "[^/]+" else Regex.escape(seg)
        } + "(\\?.*)?")
        return classStrings.filter { (cls, strings) -> graph.sourceSetOf(cls) == SourceSet.TEST && strings.any { pattern.matches(it) } }
            .keys.mapTo(sortedSetOf(compareBy { it.toString() })) { it.outermost() }
    }

    val isEmpty: Boolean get() = defs.none { it.kind == Kind.VERB }

    private fun ClassName.outermost() = ClassName(toString().substringBefore('$'))

    private fun defsFor(body: MethodRef): List<Def> = defs.filter { def ->
        when (val l = def.lambda) {
            is Lambda.Method -> l.ref == body
            is Lambda.Type -> body.className == l.cls || body.className.toString().startsWith("${l.cls}$")
        }
    }

    private fun handlerDefs(body: MethodRef, seen: MutableSet<MethodRef>): List<Def> {
        if (!seen.add(body)) return emptyList()
        val defs = defsFor(body)
        val verbs = defs.filter { it.kind == Kind.VERB }
        if (verbs.isNotEmpty()) return verbs
        return defs.flatMap { handlerDefs(it.caller, seen) }
    }

    private fun endpointsFor(verb: Def): List<Endpoint> =
        contexts(verb.caller, mutableSetOf(), 0)
            // The app's own registration wins: a test harness installing the same routes isn't another endpoint.
            .let { all -> all.filterNot { it.viaTest }.ifEmpty { all } }
            .map { ctx ->
            Endpoint(verb.name, joinPath(ctx.segments + verb.strings.lastOrNull().orEmpty()), ctx.guards)
        }

    /** Every way [body] is reached from the routing root: path segments and guards from the outside in. */
    private fun contexts(body: MethodRef, seen: MutableSet<MethodRef>, depth: Int): List<Context> {
        if (!seen.add(body) || depth > 16) return listOf(Context(emptyList(), emptyList()))
        val defs = defsFor(body)
        if (defs.isEmpty()) {
            val callers = graph.callersOf(body.className, body.methodName)
            if (callers.isEmpty()) return listOf(Context(emptyList(), emptyList()))
            return callers.flatMap { caller -> contexts(caller, seen.toMutableSet(), depth + 1) }.distinct()
        }
        return defs.flatMap { def ->
            // The root of a route tree: a harness installing the app's routes from test code roots them in a test.
            if (def.kind == Kind.ROOT) return@flatMap listOf(Context(emptyList(), emptyList(), viaTest = graph.sourceSetOf(def.caller.className) == SourceSet.TEST))
            contexts(def.caller, seen.toMutableSet(), depth + 1).map { it.throughTest(def.caller) }.map { parent ->
                when (def.kind) {
                    Kind.ROUTE -> parent.copy(segments = parent.segments + def.strings.lastOrNull().orEmpty())
                    Kind.AUTH -> parent.copy(guards = parent.guards + "authenticate(${def.strings.joinToString(", ")})")
                    Kind.WRAPPER -> parent.copy(guards = parent.guards + def.name + guardsInside(def.target))
                    Kind.ROOT, Kind.VERB, Kind.OTHER -> parent
                }
            }
        }.distinct()
    }

    private fun Context.throughTest(method: MethodRef) =
        if (viaTest || graph.sourceSetOf(method.className) != SourceSet.TEST) this else copy(viaTest = true)

    /** authenticate(…) applied inside a project wrapper function, so the wrapper's guard is spelled out. */
    private fun guardsInside(function: MethodRef): List<String> =
        defs.filter { it.caller == function && it.kind == Kind.AUTH }.map { "authenticate(${it.strings.joinToString(", ")})" }

    private fun joinPath(segments: List<String>): String =
        "/" + segments.flatMap { it.split('/') }.filter { it.isNotEmpty() }.joinToString("/")

    companion object {
        private val VERBS = setOf("get", "post", "put", "delete", "patch", "head", "options")

        /** A call that registers a handler: `post("/submit") { … }`. */
        fun isVerb(callee: MethodRef): Boolean =
            callee.className.value.startsWith("io.ktor.server.routing.") && callee.methodName.removeSuffix("\$default") in VERBS

        fun scan(classDirectories: List<File>, graph: CallGraph): KtorRoutes {
            val defs = mutableListOf<Def>()
            val strings = mutableMapOf<ClassName, MutableSet<String>>()
            val project = graph.projectClasses()
            classDirectories.filter { it.exists() }.forEach { dir ->
                dir.walkTopDown().filter { it.isFile && it.extension == "class" }.forEach { file ->
                    runCatching { scanClass(file, project, defs, strings) }
                }
            }
            return KtorRoutes(defs, strings, graph)
        }

        private fun scanClass(file: File, project: Set<ClassName>, defs: MutableList<Def>, strings: MutableMap<ClassName, MutableSet<String>>) {
            val reader = ClassReader(file.readBytes())
            val owner = ClassName.fromInternal(reader.className)
            reader.accept(object : ClassVisitor(Opcodes.ASM9) {
                override fun visitMethod(access: Int, name: String, descriptor: String?, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                    val caller = MethodRef(owner, name)
                    return object : MethodVisitor(Opcodes.ASM9) {
                        val pending = mutableListOf<String>()
                        var lambda: Lambda? = null

                        override fun visitLdcInsn(value: Any?) {
                            if (value !is String) return
                            pending += value
                            strings.getOrPut(owner) { mutableSetOf() } += value
                        }

                        override fun visitFieldInsn(opcode: Int, fieldOwner: String, fieldName: String, fieldDescriptor: String?) {
                            val cls = ClassName.fromInternal(fieldOwner)
                            if (opcode == Opcodes.GETSTATIC && fieldName == "INSTANCE" && cls.isSynthetic()) lambda = Lambda.Type(cls)
                        }

                        override fun visitInvokeDynamicInsn(n: String?, d: String?, bsm: Handle?, vararg args: Any?) {
                            args.filterIsInstance<Handle>().firstOrNull()?.let { lambda = Lambda.Method(MethodRef(ClassName.fromInternal(it.owner), it.name)) }
                        }

                        override fun visitMethodInsn(opcode: Int, calleeOwner: String, calleeName: String, calleeDescriptor: String, isInterface: Boolean) {
                            val cls = ClassName.fromInternal(calleeOwner)
                            if (calleeName == "<init>" && cls.isSynthetic() && cls != owner) {
                                lambda = Lambda.Type(cls)
                                return
                            }
                            val l = lambda
                            if (l != null && calleeDescriptor.contains("Lkotlin/jvm/functions/Function")) {
                                val bare = calleeName.removeSuffix("\$default")
                                val kind = when {
                                    calleeOwner.startsWith("io/ktor/server/routing/") && bare in VERBS -> Kind.VERB
                                    calleeOwner.startsWith("io/ktor/server/routing/") && bare == "route" -> Kind.ROUTE
                                    calleeOwner.startsWith("io/ktor/server/routing/") && bare == "routing" -> Kind.ROOT
                                    calleeOwner.startsWith("io/ktor/server/auth/") && bare.startsWith("authenticate") -> Kind.AUTH
                                    cls in project -> Kind.WRAPPER
                                    else -> Kind.OTHER
                                }
                                val label = if (kind == Kind.VERB) bare.uppercase() else bare
                                val args = if (kind == Kind.VERB || kind == Kind.ROUTE || kind == Kind.AUTH) pending.toList() else emptyList()
                                defs += Def(caller, kind, label, args, l, MethodRef(cls, bare))
                            }
                            pending.clear()
                            lambda = null
                        }
                    }
                }
            }, ClassReader.SKIP_FRAMES)
        }
    }
}
