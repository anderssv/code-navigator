package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.bytecode.KotlinMethodFilter
import no.f12.codenavigator.navigation.bytecode.ScanResult
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.navigation.bytecode.UnsupportedBytecodeVersionException
import no.f12.codenavigator.navigation.bytecode.createClassReader

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File

data class MethodRef(
    val className: ClassName,
    val methodName: String,
) {
    val qualifiedName: String get() = "$className.$methodName"

    fun isGenerated(treatLambdaBodyAsGenerated: Boolean = true, treatInitializersAsGenerated: Boolean = true): Boolean =
        KotlinMethodFilter.isGenerated(methodName, treatLambdaBodyAsGenerated, treatInitializersAsGenerated)
}

class CallGraph(
    callerToCallees: Map<MethodRef, Set<MethodRef>>,
    private val sourceFiles: Map<ClassName, String> = emptyMap(),
    private val lineNumbers: Map<MethodRef, Int> = emptyMap(),
    private val sourceSets: Map<ClassName, SourceSet> = emptyMap(),
    private val declaredMethods: Map<ClassName, Set<String>> = emptyMap(),
    private val testAnnotatedClasses: Set<ClassName> = emptySet(),
    /** Each class's direct superclass and interfaces, project and library alike. */
    private val supertypes: Map<ClassName, List<ClassName>> = emptyMap(),
) {
    private val callerToCallees: Map<MethodRef, Set<MethodRef>> =
        AnonymousBodies.link(DeclaringClasses.resolve(callerToCallees, declaredMethods, supertypes), declaredMethods, supertypes)

    private val calleeToCallers: Map<MethodRef, Set<MethodRef>> by lazy {
        val inverted = mutableMapOf<MethodRef, MutableSet<MethodRef>>()
        this.callerToCallees.forEach { (caller, callees) ->
            callees.forEach { callee ->
                inverted.getOrPut(callee) { mutableSetOf() }.add(caller)
            }
        }
        inverted
    }

    private val allMethods: Set<MethodRef> by lazy {
        this.callerToCallees.keys + this.callerToCallees.values.flatten()
    }

    fun callersOfClass(className: ClassName): Set<MethodRef> =
        calleeToCallers
            .filter { (callee, _) -> callee.className == className }
            .values
            .flatten()
            .toSet()

    /**
     * The method as written in the source: a lambda body, object-expression method or coroutine body maps to the
     * function it is written in (`Routes$register$1$1.invokeSuspend` -> `Routes.register`). Use it to show one line
     * per place in the source instead of one per compiler-made method.
     */
    fun sourceMethodOf(method: MethodRef): MethodRef = AnonymousBodies.sourceMethodOf(method, declaredMethods)

    fun callersOf(className: ClassName, methodName: String): Set<MethodRef> =
        calleeToCallers[MethodRef(className, methodName)] ?: emptySet()

    /**
     * The functions written in the source when any match: `install` also matches the lambdas the compiler made of it
     * (`App${'$'}install${'$'}1`, `install${'$'}lambda${'$'}0`), which aren't what the pattern names. Only lambdas when only they match.
     */
    private fun List<MethodRef>.preferWritten(): List<MethodRef> {
        fun compilerMade(m: MethodRef) = m.className.isSynthetic() || "${'$'}lambda${'$'}" in m.methodName
        return filterNot(::compilerMade).ifEmpty { this }
    }

    fun calleesOf(className: ClassName, methodName: String): Set<MethodRef> =
        callerToCallees[MethodRef(className, methodName)] ?: emptySet()

    fun findMethods(pattern: String): List<MethodRef> {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
        val directMatches = allMethods
            .filter { regex.containsMatchIn(it.qualifiedName) }
            .sortedBy { it.qualifiedName }
            .preferWritten()
        if (directMatches.isNotEmpty()) return directMatches

        val innerClassExpanded = expandInnerClassMethods(pattern)
        if (innerClassExpanded != null) {
            val innerMatches = allMethods
                .filter { innerClassExpanded.containsMatchIn(it.qualifiedName) }
                .sortedBy { it.qualifiedName }
            if (innerMatches.isNotEmpty()) return innerMatches
        }

        val expanded = expandPropertyAccessors(pattern) ?: return emptyList()
        return allMethods
            .filter { expanded.containsMatchIn(it.qualifiedName) }
            .sortedBy { it.qualifiedName }
    }

    private fun expandInnerClassMethods(pattern: String): Regex? {
        val (classPrefix, methodPart) = splitClassAndMethod(pattern) ?: return null
        if (methodPart.isEmpty()) return null
        val innerClassSegment = """(?:\$\w+)*\."""
        return Regex("$classPrefix$innerClassSegment$methodPart", RegexOption.IGNORE_CASE)
    }

    private fun expandPropertyAccessors(pattern: String): Regex? {
        val (classPrefix, methodPart) = splitClassAndMethod(pattern) ?: return null
        if (methodPart.isEmpty()) return null
        val capitalized = methodPart.replaceFirstChar { it.uppercase() }
        val innerClassSegment = """(?:\$\w+)*\."""
        val accessorPattern = "$classPrefix$innerClassSegment(?:get$capitalized|set$capitalized|is$capitalized)"
        return Regex(accessorPattern, RegexOption.IGNORE_CASE)
    }

    private fun splitClassAndMethod(pattern: String): Pair<String, String>? {
        val escapedDotIndex = pattern.lastIndexOf("\\.")
        val plainDotIndex = if (escapedDotIndex < 0) pattern.lastIndexOf('.') else -1
        val (classEnd, methodStart) = when {
            escapedDotIndex >= 0 -> escapedDotIndex to (escapedDotIndex + 2)
            plainDotIndex >= 0 -> plainDotIndex to (plainDotIndex + 1)
            else -> return null
        }
        return pattern.substring(0, classEnd) to pattern.substring(methodStart)
    }

    fun sourceFileOf(className: ClassName): String {
        sourceFiles[className]?.let { return it }
        var current = className
        while (true) {
            val outer = current.outerClass()
            if (outer == current) return "<unknown>"
            sourceFiles[outer]?.let { return it }
            current = outer
        }
    }

    fun projectClasses(): Set<ClassName> = sourceFiles.keys

    fun lineNumberOf(method: MethodRef): Int? = lineNumbers[method]

    fun sourceSetOf(className: ClassName): SourceSet? = sourceSets[className]

    fun projectClassFilter(): (MethodRef) -> Boolean {
        val classes = projectClasses()
        // A class named by `is`, `as`, `catch` or `X::class` is used, not called: it is no callee.
        return { it.className in classes && it.methodName != "<class-literal>" }
    }

    fun forEachEdge(action: (caller: MethodRef, callee: MethodRef) -> Unit) {
        callerToCallees.forEach { (caller, callees) ->
            callees.forEach { callee -> action(caller, callee) }
        }
    }

    fun forEachSourceFile(action: (className: ClassName, sourceFile: String) -> Unit) {
        sourceFiles.forEach { (className, sourceFile) -> action(className, sourceFile) }
    }

    fun forEachLineNumber(action: (method: MethodRef, lineNumber: Int) -> Unit) {
        lineNumbers.forEach { (method, lineNumber) -> action(method, lineNumber) }
    }

    fun forEachSourceSet(action: (className: ClassName, sourceSet: SourceSet) -> Unit) {
        sourceSets.forEach { (className, sourceSet) -> action(className, sourceSet) }
    }

    fun declaredMethodsOf(className: ClassName): Set<String> =
        declaredMethods[className] ?: emptySet()

    fun allDeclaredMethods(): Map<ClassName, Set<String>> = declaredMethods

    fun hasTestAnnotations(className: ClassName): Boolean = className in testAnnotatedClasses

    fun testAnnotatedClasses(): Set<ClassName> = testAnnotatedClasses

    /** Every superclass and interface of [className], at any depth. */
    fun allSupertypesOf(className: ClassName): Set<ClassName> = DeclaringClasses.allSupertypes(className, supertypes)

    fun forEachSupertype(action: (className: ClassName, supertypes: List<ClassName>) -> Unit) {
        supertypes.forEach { (cls, types) -> action(cls, types) }
    }

    fun forEachDeclaredMethod(action: (className: ClassName, methods: Set<String>) -> Unit) {
        declaredMethods.forEach { (className, methods) -> action(className, methods) }
    }
}

/**
 * A lambda or object expression compiled to its own class (`Svc$removeAll$2`) is only constructed by the
 * method that writes it: no bytecode call reaches its body, which a suspend lambda or an old-style lambda
 * runs from `invoke`/`invokeSuspend`. Adds an edge from the method that constructs such a class to the class's
 * body methods, so callees and paths continue into the lambda. Done when the graph is created, so graphs read
 * from caches written by older versions get it too.
 *
 * A suspend function's continuation class (`Svc$remove$1`) has the same shape, but its `invokeSuspend` calls
 * the function back; that class is skipped.
 */
/**
 * A call names the class it is made through, not the class that declares the method: `sub.buildOptions()` is
 * `ConcreteTask.buildOptions` in bytecode even when `BaseTask` declares it, and `subPort.op()` names the sub-interface.
 * Resolved here, once, to the declaring project class (superclasses before interfaces, at any depth), so callers,
 * usages, impact, paths and dead code all see the call on the method that has it. Applied in [CallGraph]'s
 * constructor, so graphs read back from the cache get it too. Library classes, and methods no project supertype
 * declares, are left as they are.
 */
internal object DeclaringClasses {

    fun resolve(
        edges: Map<MethodRef, Set<MethodRef>>,
        declared: Map<ClassName, Set<String>>,
        supertypes: Map<ClassName, List<ClassName>>,
    ): Map<MethodRef, Set<MethodRef>> {
        if (supertypes.isEmpty()) return edges
        val cache = mutableMapOf<MethodRef, MethodRef>()
        var result: MutableMap<MethodRef, Set<MethodRef>>? = null
        for ((caller, callees) in edges) {
            val resolved = callees.mapTo(mutableSetOf()) { callee -> cache.getOrPut(callee) { declaringOf(callee, declared, supertypes) } }
            if (resolved != callees) {
                if (result == null) result = edges.toMutableMap()
                result[caller] = resolved
            }
        }
        return result ?: edges
    }

    private fun declaringOf(callee: MethodRef, declared: Map<ClassName, Set<String>>, supertypes: Map<ClassName, List<ClassName>>): MethodRef {
        val name = callee.methodName
        if (callee.className !in supertypes || name.startsWith("<")) return callee
        if (name in declared[callee.className].orEmpty()) return callee
        val queue = ArrayDeque(supertypes[callee.className].orEmpty())
        val seen = mutableSetOf(callee.className)
        while (queue.isNotEmpty()) {
            val type = queue.removeFirst()
            if (!seen.add(type)) continue
            if (name in declared[type].orEmpty()) return MethodRef(type, name)
            queue.addAll(supertypes[type].orEmpty())
        }
        return callee
    }

    fun allSupertypes(cls: ClassName, supertypes: Map<ClassName, List<ClassName>>): Set<ClassName> {
        val result = linkedSetOf<ClassName>()
        val queue = ArrayDeque(supertypes[cls].orEmpty())
        while (queue.isNotEmpty()) {
            val type = queue.removeFirst()
            if (result.add(type)) queue.addAll(supertypes[type].orEmpty())
        }
        return result
    }
}

/**
 * Links compiler-made bodies (lambdas, object expressions, coroutine state machines) to the method they are
 * written in. Nothing in bytecode calls such a body directly, so without this a call inside a lambda has no path
 * back to the function containing it. Applied in [CallGraph]'s constructor, so every task built on the call graph
 * (and graphs read back from the cache) sees the same edges: this is the one place to fix it.
 */
internal object AnonymousBodies {

    private val NOT_BODY = setOf("<init>", "<clinit>", "create")
    private const val INVOKE_SUSPEND = "invokeSuspend"
    private const val INSTANCE_FIELD = "<field:INSTANCE>"
    private const val ACCESSOR_PREFIX = "access$"
    private const val CONTINUATION_IMPL = "kotlin.coroutines.jvm.internal.ContinuationImpl"
    private const val DEFAULT_BRIDGE = "\$default"
    private const val DEFAULT_IMPLS = "\$DefaultImpls"
    private val PLUMBING = setOf("<init>", "create", "invoke", INVOKE_SUSPEND)
    private const val D = "\\$"
    private val TRAILING_INDEX = Regex(D + "\\d+" + "\$")
    private val KOTLIN_LAMBDA_METHOD = Regex("^(.+)" + D + "lambda" + D + "\\d+(?:" + D + "\\d+)*" + "\$")
    private val JAVA_LAMBDA_METHOD = Regex("^lambda" + D + "(.+)" + D + "\\d+" + "\$")

    /**
     * A suspend function's state machine extends `ContinuationImpl`; a suspend lambda extends `SuspendLambda` (itself a
     * `ContinuationImpl`, so only the direct superclass tells them apart). Without supertypes (an old cache), a class
     * whose body calls its creator back is taken for a state machine, which mistakes recursion inside a lambda for one.
     */
    private fun isStateMachine(cls: ClassName, callsBack: Boolean, supertypes: Map<ClassName, List<ClassName>>): Boolean =
        supertypes[cls]?.firstOrNull()?.let { it.toString() == CONTINUATION_IMPL } ?: callsBack

    fun link(
        original: Map<MethodRef, Set<MethodRef>>,
        declared: Map<ClassName, Set<String>>,
        supertypes: Map<ClassName, List<ClassName>> = emptyMap(),
    ): Map<MethodRef, Set<MethodRef>> {
        if (declared.isEmpty()) return original
        val edges = throughAccessors(original)
        val result = edges.mapValuesTo(mutableMapOf()) { it.value.toMutableSet() }
        var changed = edges !== original
        val continuations = mutableSetOf<ClassName>()

        for ((caller, callees) in edges) {
            for (created in callees) {
                if (created.className == caller.className || !created.className.isSynthetic()) continue
                if (created.methodName != "<init>" && created.methodName != INSTANCE_FIELD) continue
                val methods = bodyCandidates(created.className, declared)
                // A coroutine continuation's invokeSuspend calls its own function back: plumbing, not a caller.
                val callsBack = methods.filter { caller in edges[it].orEmpty() }
                if (isStateMachine(created.className, callsBack.isNotEmpty(), supertypes)) {
                    continuations += created.className
                    callsBack.forEach { result[it]?.remove(caller) }
                    changed = true
                    continue
                }
                val bodies = preferInvokeSuspend(methods)
                if (bodies.isNotEmpty() && result.getValue(caller).addAll(bodies)) changed = true
            }
        }

        // invoke -> create -> <init>, invoke -> invokeSuspend, the invoke bridge: plumbing inside one compiler-made class.
        // Not in the source, and only noise as callers.
        for ((caller, callees) in result) {
            if (!caller.className.isSynthetic() || !TRAILING_INDEX.containsMatchIn(caller.className.toString())) continue
            if (callees.removeAll { it.className == caller.className && it.methodName in PLUMBING }) changed = true
        }

        // Fallback by name, for bodies still unreached: lambda classes the compiler reached in a way not seen above,
        // and lambda methods. The name says where the body is written (Outer$method$1, method$lambda$0).
        val reached = result.values.flatMapTo(mutableSetOf()) { it }
        for ((cls, methods) in declared) {
            for (name in methods) {
                val body = MethodRef(cls, name)
                if (body in reached || name in NOT_BODY || cls in continuations) continue
                val enclosing = enclosingOf(body, declared) ?: continue
                result.getOrPut(enclosing) { mutableSetOf() }.add(body)
                changed = true
            }
        }
        return if (changed) result else edges
    }

    /**
     * Two compiler bridges every task filters out as generated, taking the real caller with them: a lambda or inner
     * class calling a private member goes through `access$name`, and a call that leaves out default arguments goes
     * through `name$default`. Calls are made through to the member. First, so the rest (a continuation calling its
     * private function back through the accessor) sees the real target.
     */
    private fun throughAccessors(edges: Map<MethodRef, Set<MethodRef>>): Map<MethodRef, Set<MethodRef>> {
        var result: MutableMap<MethodRef, Set<MethodRef>>? = null
        for ((caller, callees) in edges) {
            val members = callees.filter { it.methodName.startsWith(ACCESSOR_PREFIX) }.flatMap { accessor ->
                edges[accessor].orEmpty().filter { it.className == accessor.className && !it.methodName.startsWith(ACCESSOR_PREFIX) }
            } + callees.filter { it.methodName.endsWith(DEFAULT_BRIDGE) }.flatMap { bridge ->
                val function = bridge.methodName.removeSuffix(DEFAULT_BRIDGE)
                edges[bridge].orEmpty().filter { it.className in bridgeOwners(bridge.className) && it.methodName == function }
            }
            if (members.isEmpty() || callees.containsAll(members)) continue
            if (result == null) result = edges.toMutableMap()
            result[caller] = callees + members
        }
        return result ?: edges
    }

    /**
     * The class a `$default` bridge calls into: its own, or for an interface compiled with `-jvm-default=disable` (the
     * default before Kotlin 2.2) the interface its `DefaultImpls` belongs to.
     */
    private fun bridgeOwners(bridgeClass: ClassName): Set<ClassName> {
        val name = bridgeClass.toString()
        return if (name.endsWith(DEFAULT_IMPLS)) setOf(bridgeClass, ClassName(name.removeSuffix(DEFAULT_IMPLS))) else setOf(bridgeClass)
    }

    private fun bodyCandidates(cls: ClassName, declared: Map<ClassName, Set<String>>): List<MethodRef> =
        declared[cls].orEmpty()
            .filter { it !in NOT_BODY && !KotlinMethodFilter.isGenerated(it, treatLambdaBodyAsGenerated = false) }
            .map { MethodRef(cls, it) }

    // A suspend lambda's invoke only creates a copy and calls invokeSuspend, where the body is.
    private fun preferInvokeSuspend(methods: List<MethodRef>) = methods.filter { it.methodName == INVOKE_SUSPEND }.ifEmpty { methods }

    /** The method a compiler-made body is written in, read from its name; null when it isn't one or that method isn't declared. */
    /** The user-written method a compiler-made body belongs to, following nested lambdas out; [method] itself otherwise. */
    fun sourceMethodOf(method: MethodRef, declared: Map<ClassName, Set<String>>): MethodRef {
        var current = method
        repeat(32) { current = enclosingOf(current, declared) ?: return current }
        return current
    }

    private fun enclosingOf(body: MethodRef, declared: Map<ClassName, Set<String>>): MethodRef? {
        val cls = body.className
        KOTLIN_LAMBDA_METHOD.matchEntire(body.methodName)?.let { m -> return declaredOrNull(cls, m.groupValues[1], declared) ?: enclosingOf(MethodRef(cls, m.groupValues[1]), declared) }
        JAVA_LAMBDA_METHOD.matchEntire(body.methodName)?.let { m -> return declaredOrNull(cls, m.groupValues[1], declared) }
        if (!TRAILING_INDEX.containsMatchIn(cls.toString())) return null
        if (body.methodName in NOT_BODY) return null
        // Outer$method$1, Outer$method$1$1 (nested), Outer$method$result$1 (assigned to a local variable): walk the
        // name's prefixes from the longest. The nearest enclosing lambda class wins, else the declared method.
        val parts = cls.toString().split('$')
        for (i in parts.size - 1 downTo 1) {
            val prefix = ClassName(parts.subList(0, i).joinToString("$"))
            val methods = declared[prefix] ?: continue
            if (prefix.isSynthetic()) return preferInvokeSuspend(bodyCandidates(prefix, declared)).firstOrNull()
            // Functions taking or returning a value class (Result too) get a mangled JVM name: name-hash.
            methods.firstOrNull { it == parts[i] || it.substringBefore('-') == parts[i] }?.let { return MethodRef(prefix, it) }
        }
        return null
    }

    private fun declaredOrNull(cls: ClassName, name: String, declared: Map<ClassName, Set<String>>) =
        MethodRef(cls, name).takeIf { name in declared[cls].orEmpty() }
}

object CallGraphBuilder {
    fun build(classDirectories: List<File>): ScanResult<CallGraph> =
        buildTagged(classDirectories.map { it to SourceSet.MAIN })

    fun buildTagged(taggedDirectories: List<Pair<File, SourceSet>>): ScanResult<CallGraph> {
        val callerToCallees = mutableMapOf<MethodRef, MutableSet<MethodRef>>()
        val sourceFiles = mutableMapOf<ClassName, String>()
        val lineNumbers = mutableMapOf<MethodRef, Int>()
        val sourceSets = mutableMapOf<ClassName, SourceSet>()
        val declaredMethods = mutableMapOf<ClassName, MutableSet<String>>()
        val testAnnotatedClasses = mutableSetOf<ClassName>()
        val skipped = mutableListOf<UnsupportedBytecodeVersionException>()
        val inlineCalls = mutableListOf<Pair<MethodRef, MethodRef>>()
        val supertypes = mutableMapOf<ClassName, List<ClassName>>()

        taggedDirectories
            .filter { it.first.exists() }
            .forEach { (dir, sourceSet) ->
                dir.walkTopDown()
                    .filter { it.isFile && it.extension == "class" }
                    .forEach { classFile ->
                        try {
                            val classNames = extractCalls(classFile, callerToCallees, sourceFiles, lineNumbers, declaredMethods, testAnnotatedClasses, inlineCalls, supertypes)
                            classNames.forEach { className -> sourceSets[className] = sourceSet }
                        } catch (e: UnsupportedBytecodeVersionException) {
                            skipped.add(e)
                        }
                    }
            }

        // Only edges to inline functions the project itself declares: the markers also name every inlined stdlib
        // function (let, map, ...), and an edge to a class we don't scan would invent a method.
        for ((caller, callee) in inlineCalls) {
            // An inline function carries its own marker in its body: that isn't a call.
            if (caller != callee && callee.methodName in declaredMethods[callee.className].orEmpty()) {
                callerToCallees.getOrPut(caller) { mutableSetOf() }.add(callee)
            }
        }

        return ScanResult(
            data = CallGraph(callerToCallees, sourceFiles, lineNumbers, sourceSets, declaredMethods, testAnnotatedClasses, supertypes),
            skippedFiles = skipped,
        )
    }

    private fun extractCalls(
        classFile: File,
        graph: MutableMap<MethodRef, MutableSet<MethodRef>>,
        sourceFiles: MutableMap<ClassName, String>,
        lineNumbers: MutableMap<MethodRef, Int>,
        declaredMethods: MutableMap<ClassName, MutableSet<String>>,
        testAnnotatedClasses: MutableSet<ClassName>,
        inlineCalls: MutableList<Pair<MethodRef, MethodRef>> = mutableListOf(),
        supertypes: MutableMap<ClassName, List<ClassName>> = mutableMapOf(),
    ): List<ClassName> {
        val reader = createClassReader(classFile)
        var ownerClassName = ClassName("")
        var inlinedFrom: List<ClassName> = emptyList()
        var smap: Smap? = null
        val discoveredClasses = mutableListOf<ClassName>()

        reader.accept(
            object : ClassVisitor(Opcodes.ASM9) {
                override fun visit(
                    version: Int,
                    access: Int,
                    name: String,
                    signature: String?,
                    superName: String?,
                    interfaces: Array<out String>?,
                ) {
                    ownerClassName = ClassName.fromInternal(name)
                    discoveredClasses.add(ownerClassName)
                    supertypes[ownerClassName] = (listOfNotNull(superName) + interfaces.orEmpty()).map { ClassName.fromInternal(it) }
                }

                override fun visitSource(source: String?, debug: String?) {
                    if (source != null) {
                        sourceFiles[ownerClassName] = source
                    }
                    if (debug != null) {
                        inlinedFrom = smapClasses(debug)
                        smap = Smap.parse(debug)
                    }
                }

                override fun visitMethod(
                    access: Int,
                    name: String,
                    descriptor: String,
                    signature: String?,
                    exceptions: Array<out String>?,
                ): MethodVisitor {
                    val caller = MethodRef(ownerClassName, name)
                    declaredMethods.getOrPut(ownerClassName) { mutableSetOf() }.add(name)

                    return object : MethodVisitor(Opcodes.ASM9) {
                        private var firstLineNumber: Int? = null
                        private val labelOrder = mutableListOf<org.objectweb.asm.Label>()
                        private val lineAt = mutableMapOf<org.objectweb.asm.Label, Int>()

                        override fun visitLabel(label: org.objectweb.asm.Label) {
                            labelOrder += label
                        }

                        /** The first line at or after [label]: where an inlined body starts. */
                        private fun lineFrom(label: org.objectweb.asm.Label?): Int? {
                            val from = labelOrder.indexOf(label).takeIf { it >= 0 } ?: return null
                            return labelOrder.subList(from, labelOrder.size).firstNotNullOfOrNull { lineAt[it] }
                        }

                        override fun visitAnnotation(descriptor: String, visible: Boolean): org.objectweb.asm.AnnotationVisitor? {
                            if (isTestAnnotation(descriptor)) {
                                testAnnotatedClasses.add(ownerClassName)
                            }
                            return null
                        }

                        override fun visitLocalVariable(
                            name: String,
                            descriptor: String?,
                            signature: String?,
                            start: org.objectweb.asm.Label?,
                            end: org.objectweb.asm.Label?,
                            index: Int,
                        ) {
                            if (!name.startsWith(INLINE_MARKER)) return
                            val inlined = name.removePrefix(INLINE_MARKER)
                            // The marker's first line, mapped through the SMAP, names the class the body came from;
                            // without that, every inlined class with a function of that name gets the edge.
                            val from = lineFrom(start)?.let { smap?.classAt(it) }
                            (from?.let(::listOf) ?: inlinedFrom).forEach { inlineCalls += caller to MethodRef(it, inlined) }
                        }

                        override fun visitLineNumber(line: Int, start: org.objectweb.asm.Label) {
                            lineAt.putIfAbsent(start, line)
                            if (firstLineNumber == null) {
                                firstLineNumber = line
                            }
                        }

                        override fun visitMethodInsn(
                            opcode: Int,
                            owner: String,
                            name: String,
                            descriptor: String,
                            isInterface: Boolean,
                        ) {
                            val callee = MethodRef(ClassName.fromInternal(owner), name)
                            graph.getOrPut(caller) { mutableSetOf() }.add(callee)
                        }

                        override fun visitInvokeDynamicInsn(
                            name: String,
                            descriptor: String,
                            bootstrapMethodHandle: org.objectweb.asm.Handle,
                            vararg bootstrapMethodArguments: Any,
                        ) {
                            for (arg in bootstrapMethodArguments) {
                                if (arg is org.objectweb.asm.Handle) {
                                    val callee = MethodRef(ClassName.fromInternal(arg.owner), arg.name)
                                    graph.getOrPut(caller) { mutableSetOf() }.add(callee)
                                }
                            }
                        }

                        override fun visitFieldInsn(
                            opcode: Int,
                            owner: String,
                            name: String,
                            descriptor: String,
                        ) {
                            val fieldOwner = ClassName.fromInternal(owner)
                            if (fieldOwner != ownerClassName) {
                                val syntheticRef = MethodRef(fieldOwner, "<field:$name>")
                                graph.getOrPut(caller) { mutableSetOf() }.add(syntheticRef)
                            }
                        }

                        override fun visitTypeInsn(opcode: Int, type: String) {
                            if (opcode == Opcodes.INSTANCEOF || opcode == Opcodes.CHECKCAST) referenceClass(ClassName.fromInternal(type))
                        }

                        override fun visitTryCatchBlock(start: org.objectweb.asm.Label?, end: org.objectweb.asm.Label?, handler: org.objectweb.asm.Label?, type: String?) {
                            if (type != null) referenceClass(ClassName.fromInternal(type))
                        }

                        /** `is`, `as` and `catch` name a class without calling it: it is still used. */
                        private fun referenceClass(referenced: ClassName) {
                            if (referenced != ownerClassName) graph.getOrPut(caller) { mutableSetOf() }.add(MethodRef(referenced, "<class-literal>"))
                        }

                        override fun visitLdcInsn(value: Any?) {
                            if (value is org.objectweb.asm.Type && value.sort == org.objectweb.asm.Type.OBJECT) {
                                val referencedClass = ClassName.fromInternal(value.internalName)
                                if (referencedClass != ownerClassName) {
                                    val syntheticRef = MethodRef(referencedClass, "<class-literal>")
                                    graph.getOrPut(caller) { mutableSetOf() }.add(syntheticRef)
                                }
                            }
                        }

                        override fun visitEnd() {
                            firstLineNumber?.let { lineNumbers[caller] = it }
                        }
                    }
                }
            },
            ClassReader.SKIP_FRAMES,
        )
        return discoveredClasses
    }

    /** The compiler's marker for an inlined call of a function: a local variable `$i$f$<function>` in the caller. */
    private const val INLINE_MARKER = "\$i\$f\$"

    /** The classes named in the first stratum's file section of an SMAP (`+ 2 File.kt` then `a/b/FileKt`). */
    internal fun smapClasses(smap: String): List<ClassName> {
        val lines = smap.lines()
        val start = lines.indexOf("*F").takeIf { it >= 0 } ?: return emptyList()
        val result = mutableListOf<ClassName>()
        var i = start + 1
        while (i < lines.size && !lines[i].startsWith("*")) {
            if (lines[i].startsWith("+ ") && i + 1 < lines.size) {
                result += ClassName.fromInternal(lines[i + 1])
                i += 2
            } else {
                i++
            }
        }
        return result
    }

    private val TEST_ANNOTATION_DESCRIPTORS = setOf(
        "Lorg/junit/Test;",
        "Lorg/junit/jupiter/api/Test;",
        "Lkotlin/test/Test;",
        "Lorg/testng/annotations/Test;",
    )

    private fun isTestAnnotation(descriptor: String): Boolean =
        descriptor in TEST_ANNOTATION_DESCRIPTORS
}

/**
 * The first stratum of a Kotlin SMAP: which source class each output line of a class file comes from. Inlined code is
 * given output lines past the end of the file, each range pointing at the file (class) it was copied from.
 */
internal class Smap private constructor(private val ranges: List<Triple<Int, Int, ClassName>>) {

    fun classAt(outputLine: Int): ClassName? = ranges.firstOrNull { (from, to, _) -> outputLine in from..to }?.third

    companion object {
        private val LINE = Regex("""^(\d+)(?:#(\d+))?(?:,(\d+))?:(\d+)(?:,(\d+))?$""")

        fun parse(smap: String): Smap? {
            val lines = smap.lines()
            val f = lines.indexOf("*F").takeIf { it >= 0 } ?: return null
            val files = mutableMapOf<Int, ClassName>()
            var i = f + 1
            while (i < lines.size && !lines[i].startsWith("*")) {
                val header = lines[i]
                if (header.startsWith("+ ") && i + 1 < lines.size) {
                    header.removePrefix("+ ").substringBefore(' ').toIntOrNull()?.let { files[it] = ClassName.fromInternal(lines[i + 1]) }
                    i += 2
                } else i++
            }
            if (i >= lines.size || lines[i] != "*L") return null
            val ranges = mutableListOf<Triple<Int, Int, ClassName>>()
            var file = 1
            i++
            while (i < lines.size && !lines[i].startsWith("*")) {
                val m = LINE.matchEntire(lines[i].trim())
                i++
                if (m == null) continue
                m.groupValues[2].toIntOrNull()?.let { file = it }
                val count = m.groupValues[3].toIntOrNull() ?: 1
                val increment = m.groupValues[5].toIntOrNull() ?: 1
                val out = m.groupValues[4].toInt()
                val cls = files[file] ?: continue
                ranges += Triple(out, out + count * increment - 1, cls)
            }
            return Smap(ranges)
        }
    }
}
