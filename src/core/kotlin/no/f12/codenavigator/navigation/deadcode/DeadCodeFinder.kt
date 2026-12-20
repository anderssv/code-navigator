package no.f12.codenavigator.navigation.deadcode

import no.f12.codenavigator.navigation.types.AnnotationName
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.bytecode.KotlinMethodFilter
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef

enum class DeadCodeKind {
    CLASS,
    METHOD,
}

enum class DeadCodeConfidence {
    HIGH,
    MEDIUM,
    LOW,
    ;

    companion object {
        /** Parse a min-confidence threshold. Defaults to LOW (show everything) when absent/unknown. */
        fun parse(value: String?): DeadCodeConfidence = when (value?.lowercase()) {
            "high" -> HIGH
            "medium" -> MEDIUM
            else -> LOW
        }
    }
}

enum class DeadCodeReason {
    /** Not referenced in production or test code — highest removal confidence. */
    NO_REFERENCES,
    /** Referenced in test code but not in production — needs human judgment. */
    TEST_ONLY,
}

data class DeadCode(
    val className: ClassName,
    val memberName: String?,
    val kind: DeadCodeKind,
    val sourceFile: String,
    val confidence: DeadCodeConfidence,
    val reason: DeadCodeReason,
)

data class DeadCodeQuery(
    val graph: CallGraph,
    val filter: Regex? = null,
    val exclude: Regex? = null,
    val classesOnly: Boolean = false,
    val excludeAnnotated: Set<String> = emptySet(),
    val classAnnotations: Map<ClassName, Set<AnnotationName>> = emptyMap(),
    val methodAnnotations: Map<MethodRef, Set<AnnotationName>> = emptyMap(),
    val classAnnotationParameters: Map<ClassName, Map<AnnotationName, Map<String, String>>> = emptyMap(),
    val methodAnnotationParameters: Map<MethodRef, Map<AnnotationName, Map<String, String>>> = emptyMap(),
    /** When true (default), items annotated @Suppress("unused") are excluded. */
    val ignoreSuppress: Boolean = true,
    val testGraph: CallGraph? = null,
    val interfaceImplementors: Map<ClassName, Set<ClassName>> = emptyMap(),
    val classFields: Map<ClassName, Set<String>> = emptyMap(),
    val inlineMethods: Set<MethodRef> = emptySet(),
    val classExternalInterfaces: Map<ClassName, Set<ClassName>> = emptyMap(),
    val scope: Scope = Scope.ALL,
    val modifierAnnotated: Set<String> = emptySet(),
    val supertypeEntryPoints: Set<ClassName> = emptySet(),
    val testClasses: Set<ClassName> = emptySet(),
    val classReceiverTypes: Map<ClassName, Set<ClassName>> = emptyMap(),
    val receiverTypeEntryPoints: Set<ClassName> = emptySet(),
    val delegationMethods: Set<MethodRef> = emptySet(),
    val bridgeMethods: Set<MethodRef> = emptySet(),
    val declaredMethods: Map<ClassName, Set<String>> = emptyMap(),
    val constValHolders: Set<ClassName> = emptySet(),
)

object DeadCodeFinder {

    fun find(query: DeadCodeQuery): List<DeadCode> = find(
        graph = query.graph,
        filter = query.filter,
        exclude = query.exclude,
        classesOnly = query.classesOnly,
        excludeAnnotated = query.excludeAnnotated,
        classAnnotations = query.classAnnotations,
        methodAnnotations = query.methodAnnotations,
        classAnnotationParameters = query.classAnnotationParameters,
        methodAnnotationParameters = query.methodAnnotationParameters,
        ignoreSuppress = query.ignoreSuppress,
        testGraph = query.testGraph,
        interfaceImplementors = query.interfaceImplementors,
        classFields = query.classFields,
        inlineMethods = query.inlineMethods,
        classExternalInterfaces = query.classExternalInterfaces,
        scope = query.scope,
        modifierAnnotated = query.modifierAnnotated,
        supertypeEntryPoints = query.supertypeEntryPoints,
        testClasses = query.testClasses,
        classReceiverTypes = query.classReceiverTypes,
        receiverTypeEntryPoints = query.receiverTypeEntryPoints,
        delegationMethods = query.delegationMethods,
        bridgeMethods = query.bridgeMethods,
        declaredMethods = query.declaredMethods,
        constValHolders = query.constValHolders,
    )

    fun find(
        graph: CallGraph,
        filter: Regex?,
        exclude: Regex?,
        classesOnly: Boolean,
        excludeAnnotated: Set<String>,
        classAnnotations: Map<ClassName, Set<AnnotationName>>,
        methodAnnotations: Map<MethodRef, Set<AnnotationName>>,
        classAnnotationParameters: Map<ClassName, Map<AnnotationName, Map<String, String>>> = emptyMap(),
        methodAnnotationParameters: Map<MethodRef, Map<AnnotationName, Map<String, String>>> = emptyMap(),
        ignoreSuppress: Boolean = true,
        testGraph: CallGraph?,
        interfaceImplementors: Map<ClassName, Set<ClassName>> = emptyMap(),
        classFields: Map<ClassName, Set<String>> = emptyMap(),
        inlineMethods: Set<MethodRef> = emptySet(),
        classExternalInterfaces: Map<ClassName, Set<ClassName>> = emptyMap(),
        scope: Scope = Scope.ALL,
        modifierAnnotated: Set<String> = emptySet(),
        supertypeEntryPoints: Set<ClassName> = emptySet(),
        testClasses: Set<ClassName> = emptySet(),
        classReceiverTypes: Map<ClassName, Set<ClassName>> = emptyMap(),
        receiverTypeEntryPoints: Set<ClassName> = emptySet(),
        delegationMethods: Set<MethodRef> = emptySet(),
        bridgeMethods: Set<MethodRef> = emptySet(),
        declaredMethods: Map<ClassName, Set<String>> = emptyMap(),
        constValHolders: Set<ClassName> = emptySet(),
    ): List<DeadCode> {
        val projectClasses = graph.projectClasses()
        if (projectClasses.isEmpty()) return emptyList()

        val calledTypes = mutableSetOf<ClassName>()
        val calledMethods = mutableSetOf<MethodRef>()
        val projectMethods = mutableSetOf<MethodRef>()

        val intraClassEdges = mutableMapOf<MethodRef, MutableSet<MethodRef>>()

        graph.forEachEdge { caller, callee ->
            if (caller.className in projectClasses) {
                projectMethods.add(caller)
            }
            if (callee.className in projectClasses) {
                projectMethods.add(callee)
            }
            if (caller.className != callee.className && callee.className in projectClasses) {
                calledTypes.add(callee.className)
                calledMethods.add(callee)
            }
            if (caller.className == callee.className && callee.className in projectClasses) {
                intraClassEdges.getOrPut(caller) { mutableSetOf() }.add(callee)
            }
        }

        // Propagate outer class liveness: if an inner class is alive,
        // its enclosing classes should be too (e.g. TokenError$ExitException → TokenError)
        for (cls in calledTypes.toList()) {
            var outer = cls.outerClass()
            while (outer != cls && outer.value.isNotEmpty() && outer in projectClasses) {
                calledTypes.add(outer)
                val next = outer.outerClass()
                if (next == outer) break
                outer = next
            }
        }

        // Unified propagation: resolve interface dispatch AND intra-class calls
        // in a single BFS. When a method becomes alive, we:
        //   1. Dispatch it to all implementors (interface/abstract resolution)
        //   2. Follow intra-class call edges to transitively mark callees alive
        // This handles the case where an intra-class call discovers a method
        // that needs dispatch (e.g. LeafPattern.match -> this.singleMatch ->
        // Argument.singleMatch / Command.singleMatch / Option.singleMatch).
        // A static initializer runs when its class is first used, though nothing calls it.
        for (cls in calledTypes.toList()) {
            val initializer = MethodRef(cls, "<clinit>")
            if (initializer in projectMethods) calledMethods.add(initializer)
        }
        val queue = ArrayDeque(calledMethods.filter { it in projectMethods })
        while (queue.isNotEmpty()) {
            val method = queue.removeFirst()

            val implementors = interfaceImplementors[method.className]
            if (implementors != null) {
                for (implClass in implementors) {
                    if (implClass in projectClasses) {
                        calledTypes.add(implClass)
                        val dispatched = MethodRef(implClass, method.methodName)
                        if (dispatched !in calledMethods) {
                            calledMethods.add(dispatched)
                            queue.add(dispatched)
                        }
                    }
                }
            }

            val intraCallees = intraClassEdges[method] ?: continue
            for (callee in intraCallees) {
                if (callee !in calledMethods) {
                    calledMethods.add(callee)
                    queue.add(callee)
                }
            }
        }

        // Reverse interface liveness: if an implementor is alive, its interfaces are alive too.
        // This handles marker interfaces (no methods) that are only "used" via type declarations.
        for ((interfaceName, implementors) in interfaceImplementors) {
            if (interfaceName in projectClasses && implementors.any { it in calledTypes }) {
                calledTypes.add(interfaceName)
            }
        }

        val testCalledTypes = mutableSetOf<ClassName>()
        val testCalledMethods = mutableSetOf<MethodRef>()
        if (testGraph != null) {
            testGraph.forEachEdge { caller, callee ->
                if (callee.className in projectClasses && caller.className != callee.className) {
                    testCalledTypes.add(callee.className)
                    testCalledMethods.add(callee)
                }
            }
        }

        val results = mutableListOf<DeadCode>()

        for (cls in projectClasses) {
            if (cls !in calledTypes && !cls.isGenerated() && !cls.isPackageInfo() && !cls.isKtFacade()) {
                val referencedInTests = cls in testCalledTypes
                val reason = if (testGraph != null && referencedInTests) DeadCodeReason.TEST_ONLY else DeadCodeReason.NO_REFERENCES
                results.add(
                    DeadCode(
                        className = cls,
                        memberName = null,
                        kind = DeadCodeKind.CLASS,
                        sourceFile = graph.sourceFileOf(cls),
                        confidence = ConfidenceScorer.score(cls, null, testGraph, referencedInTests, classAnnotations, methodAnnotations, classExternalInterfaces, modifierAnnotated, constValHolders),
                        reason = reason,
                    )
                )
            }
        }

        if (!classesOnly) {
            for (method in projectMethods) {
                if (method.className in calledTypes &&
                    method !in calledMethods &&
                    !method.className.isGenerated() &&
                    !method.isGenerated() &&
                    !isPropertyAccessor(method, classFields) &&
                    method !in delegationMethods &&
                    method !in bridgeMethods &&
                    isDeclaredInClass(method, declaredMethods)
                ) {
                    val referencedInTests = method in testCalledMethods
                    val reason = if (testGraph != null && referencedInTests) DeadCodeReason.TEST_ONLY else DeadCodeReason.NO_REFERENCES
                    val scored = ConfidenceScorer.score(method.className, method, testGraph, referencedInTests, classAnnotations, methodAnnotations, classExternalInterfaces, modifierAnnotated, constValHolders)
                    // Calls to an inline function are found from the compiler's inlining markers, which classes built
                    // without debug info don't have: never certain enough for HIGH.
                    val conf = if (method in inlineMethods && scored == DeadCodeConfidence.HIGH) DeadCodeConfidence.MEDIUM else scored
                    results.add(
                        DeadCode(
                            className = method.className,
                            memberName = method.methodName,
                            kind = DeadCodeKind.METHOD,
                            sourceFile = graph.sourceFileOf(method.className),
                            confidence = conf,
                            reason = reason,
                        )
                    )
                }
            }
        }

        return results
            .filter { item -> filter == null || item.className.matches(filter) }
            .filter { item -> exclude == null || !item.className.matches(exclude) }
            .filter { item -> !isExcludedByAnnotation(item, excludeAnnotated, classAnnotations, methodAnnotations) }
            .filter { item -> !(ignoreSuppress && isSuppressedUnused(item, classAnnotationParameters, methodAnnotationParameters)) }
            .filter { item -> !isExcludedBySupertype(item, classExternalInterfaces, supertypeEntryPoints) }
            .filter { item -> !isExcludedByReceiverType(item, classReceiverTypes, receiverTypeEntryPoints) }
            .filter { item -> scope != Scope.PROD || (item.reason == DeadCodeReason.NO_REFERENCES && item.className !in testClasses) }
            .filter { item -> scope != Scope.TEST || item.reason == DeadCodeReason.TEST_ONLY }
            .sortedWith(compareBy({ it.kind }, { it.className }, { it.memberName ?: "" }))
    }

    private fun isPropertyAccessor(
        method: MethodRef,
        classFields: Map<ClassName, Set<String>>,
    ): Boolean {
        val fields = classFields[method.className] ?: return false
        return KotlinMethodFilter.isAccessorForField(method.methodName, fields)
    }

    private fun isDeclaredInClass(
        method: MethodRef,
        declaredMethods: Map<ClassName, Set<String>>,
    ): Boolean {
        val declared = declaredMethods[method.className] ?: return true
        return method.methodName in declared
    }

    /**
     * Returns true if the item is annotated with @Suppress("unused") at class or method level.
     * Checks both `kotlin.Suppress` (FQCN) and `Suppress` (simple name).
     */
    private fun isSuppressedUnused(
        item: DeadCode,
        classAnnotationParameters: Map<ClassName, Map<AnnotationName, Map<String, String>>>,
        methodAnnotationParameters: Map<MethodRef, Map<AnnotationName, Map<String, String>>>,
    ): Boolean {
        fun hasSuppressUnused(params: Map<AnnotationName, Map<String, String>>): Boolean =
            params.entries.any { (ann, values) ->
                (ann.simpleName() == "Suppress" || ann.value == "kotlin.Suppress") &&
                    values.values.any { it.contains("unused", ignoreCase = true) }
            }

        if (hasSuppressUnused(classAnnotationParameters[item.className] ?: emptyMap())) return true
        if (item.kind == DeadCodeKind.METHOD && item.memberName != null) {
            val methodRef = MethodRef(item.className, item.memberName)
            if (hasSuppressUnused(methodAnnotationParameters[methodRef] ?: emptyMap())) return true
        }
        return false
    }

    private fun isExcludedByAnnotation(
        item: DeadCode,
        excludeAnnotated: Set<String>,
        classAnnotations: Map<ClassName, Set<AnnotationName>>,
        methodAnnotations: Map<MethodRef, Set<AnnotationName>>,
    ): Boolean {
        if (excludeAnnotated.isEmpty()) return false
        val classAnns = classAnnotations[item.className] ?: emptySet()
        if (classAnns.any { it.value in excludeAnnotated || it.simpleName() in excludeAnnotated }) return true
        if (item.kind == DeadCodeKind.METHOD && item.memberName != null) {
            val methodRef = MethodRef(item.className, item.memberName)
            val methodAnns = methodAnnotations[methodRef] ?: emptySet()
            if (methodAnns.any { it.value in excludeAnnotated || it.simpleName() in excludeAnnotated }) return true
        }
        return false
    }

    private fun isExcludedBySupertype(
        item: DeadCode,
        classExternalInterfaces: Map<ClassName, Set<ClassName>>,
        supertypeEntryPoints: Set<ClassName>,
    ): Boolean {
        if (supertypeEntryPoints.isEmpty()) return false
        val externalInterfaces = classExternalInterfaces[item.className] ?: return false
        return externalInterfaces.any { it in supertypeEntryPoints }
    }

    private fun isExcludedByReceiverType(
        item: DeadCode,
        classReceiverTypes: Map<ClassName, Set<ClassName>>,
        receiverTypeEntryPoints: Set<ClassName>,
    ): Boolean {
        if (receiverTypeEntryPoints.isEmpty()) return false
        if (!item.className.value.endsWith("Kt")) return false
        val receiverTypes = classReceiverTypes[item.className] ?: return false
        return receiverTypes.any { it in receiverTypeEntryPoints }
    }
}
