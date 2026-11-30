package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.*

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.CallDirection
import no.f12.codenavigator.navigation.relations.callgraph.CallTreeFormatter
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.SourceSet
import org.objectweb.asm.Opcodes
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CallGraphBuilderTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var classesDir: File

    @BeforeEach
    fun setUp() {
        classesDir = tempDir.resolve("classes").toFile()
        classesDir.mkdirs()
    }

    @Test
    fun `detects a method call from caller to callee`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/Caller", "Caller.kt",
            "doWork", listOf(Call("com/example/Target", "process", "()V")),
        )
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/Target", "Target.kt", "process", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.Target"), "process")
        assertEquals(1, callers.size)
        assertEquals("com.example.Caller", callers.first().className.value)
        assertEquals("doWork", callers.first().methodName)
    }

    @Test
    fun `detects caller of a top-level function invoked via INVOKESTATIC on a Kt facade class`() {
        // Mirrors a Kotlin top-level function call across files: `fun Route.requireCorrelationId(...)`
        // in CorrelationIdInterceptorKt, called from `SetupKt.registerV1Routes` — compiles to
        // INVOKESTATIC on the callee's file-facade class, exactly like writeClassWithStaticCall produces.
        TestClassWriter.writeClassWithStaticCall(
            classesDir, "com/example/SetupKt", "Setup.kt",
            "registerV1Routes", Call("com/example/CorrelationIdInterceptorKt", "requireCorrelationId", "()V"),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/CorrelationIdInterceptorKt", "CorrelationIdInterceptor.kt",
            "requireCorrelationId", emptyList(),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.CorrelationIdInterceptorKt"), "requireCorrelationId")
        assertEquals(1, callers.size, "expected SetupKt.registerV1Routes to be recorded as a caller, got: $callers")
        assertEquals("com.example.SetupKt", callers.first().className.value)
        assertEquals("registerV1Routes", callers.first().methodName)
    }

    @Test
    fun `detects caller when BOTH caller and callee are static top-level functions on Kt facade classes`() {
        // Real top-level Kotlin functions compile to ACC_PUBLIC|ACC_STATIC methods on the file
        // facade class — writeClassWithStaticCall's caller method is only ACC_PUBLIC (instance).
        // This reproduces the exact static-caller-calls-static-callee shape from the field report.
        TestClassWriter.writeClassWithStaticCallerAndCall(
            classesDir, "com/example/SetupKt", "Setup.kt",
            "registerV1Routes", Call("com/example/CorrelationIdInterceptorKt", "requireCorrelationId", "()V"),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/CorrelationIdInterceptorKt", "CorrelationIdInterceptor.kt",
            "requireCorrelationId", emptyList(),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.CorrelationIdInterceptorKt"), "requireCorrelationId")
        assertEquals(1, callers.size, "expected SetupKt.registerV1Routes to be recorded as a caller, got: $callers")
        assertEquals("com.example.SetupKt", callers.first().className.value)
        assertEquals("registerV1Routes", callers.first().methodName)
    }

    @Test
    fun `returns empty set for method with no callers`() {
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/Lonely", "Lonely.kt", "alone", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.Lonely"), "alone")
        assertTrue(callers.isEmpty())
    }

    @Test
    fun `detects multiple callers of the same method`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/CallerA", "CallerA.kt",
            "fromA", listOf(Call("com/example/Target", "shared", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/CallerB", "CallerB.kt",
            "fromB", listOf(Call("com/example/Target", "shared", "()V")),
        )
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/Target", "Target.kt", "shared", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.Target"), "shared")
        assertEquals(2, callers.size)
        val callerNames = callers.map { it.methodName }.toSet()
        assertTrue("fromA" in callerNames)
        assertTrue("fromB" in callerNames)
    }

    @Test
    fun `detects transitive callers through the graph`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/A", "A.kt",
            "start", listOf(Call("com/example/B", "middle", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/B", "B.kt",
            "middle", listOf(Call("com/example/C", "end", "()V")),
        )
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/C", "C.kt", "end", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val directCallers = graph.callersOf(ClassName("com.example.C"), "end")
        assertEquals(1, directCallers.size)
        assertEquals("middle", directCallers.first().methodName)

        val transitiveCallers = graph.callersOf(ClassName("com.example.B"), "middle")
        assertEquals(1, transitiveCallers.size)
        assertEquals("start", transitiveCallers.first().methodName)
    }

    @Test
    fun `detects method calling multiple other methods`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/Orchestrator", "Orchestrator.kt",
            "orchestrate", listOf(
                Call("com/example/StepA", "execute", "()V"),
                Call("com/example/StepB", "execute", "()V"),
            ),
        )
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/StepA", "StepA.kt", "execute", emptyList())
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/StepB", "StepB.kt", "execute", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callersOfA = graph.callersOf(ClassName("com.example.StepA"), "execute")
        val callersOfB = graph.callersOf(ClassName("com.example.StepB"), "execute")
        assertEquals(1, callersOfA.size)
        assertEquals(1, callersOfB.size)
        assertEquals("orchestrate", callersOfA.first().methodName)
        assertEquals("orchestrate", callersOfB.first().methodName)
    }

    @Test
    fun `matches callers by pattern`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/ServiceA", "ServiceA.kt",
            "handle", listOf(Call("com/example/Repo", "save", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/ServiceB", "ServiceB.kt",
            "process", listOf(Call("com/example/Repo", "save", "()V")),
        )
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/Repo", "Repo.kt", "save", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val matches = graph.findMethods("Repo\\.save")
        assertEquals(1, matches.size)
        assertEquals("com.example.Repo", matches.first().className.value)
        assertEquals("save", matches.first().methodName)
    }

    @Test
    fun `handles empty class directories`() {
        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.Any"), "method")
        assertTrue(callers.isEmpty())
    }

    @Test
    fun `tracks source file for classes`() {
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/MyService", "MyService.kt", "execute", emptyList())
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/OtherService", "OtherService.kt", "run", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        assertEquals("MyService.kt", graph.sourceFileOf(ClassName("com.example.MyService")))
        assertEquals("OtherService.kt", graph.sourceFileOf(ClassName("com.example.OtherService")))
        assertEquals("<unknown>", graph.sourceFileOf(ClassName("com.example.Missing")))
    }

    @Test
    fun `calleesOf returns methods called by a given method`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/Orchestrator", "Orchestrator.kt",
            "orchestrate", listOf(
                Call("com/example/StepA", "execute", "()V"),
                Call("com/example/StepB", "run", "()V"),
            ),
        )
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/StepA", "StepA.kt", "execute", emptyList())
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/StepB", "StepB.kt", "run", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callees = graph.calleesOf(ClassName("com.example.Orchestrator"), "orchestrate")
        assertEquals(2, callees.size)
        val calleeNames = callees.map { "${it.className.value}.${it.methodName}" }.toSet()
        assertTrue("com.example.StepA.execute" in calleeNames)
        assertTrue("com.example.StepB.run" in calleeNames)
    }

    @Test
    fun `calleesOf returns empty set for method with no calls`() {
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/Leaf", "Leaf.kt", "doNothing", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callees = graph.calleesOf(ClassName("com.example.Leaf"), "doNothing")
        assertTrue(callees.isEmpty())
    }

    @Test
    fun `handles constructor calls`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/Factory", "Factory.kt",
            "create", listOf(Call("com/example/Product", "<init>", "()V")),
        )
        TestClassWriter.writeClassFile(classesDir, "com/example/Product", "Product.kt")

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOf(ClassName("com.example.Product"), "<init>")
        assertEquals(1, callers.size)
        assertEquals("create", callers.first().methodName)
    }

    @Test
    fun `projectClasses returns classes with known source files`() {
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/MyService", "MyService.kt", "execute", emptyList())
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/OtherService", "OtherService.kt", "run", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val projectClasses = graph.projectClasses()
        assertTrue(ClassName("com.example.MyService") in projectClasses)
        assertTrue(ClassName("com.example.OtherService") in projectClasses)
        assertTrue(ClassName("java.lang.Object") !in projectClasses)
    }

    @Test
    fun `sourceFileOf falls back to outer class when inner class not found`() {
        val graph = CallGraph(
            emptyMap(),
            sourceFiles = mapOf(ClassName("com.example.MyService") to "MyService.kt"),
        )

        assertEquals("MyService.kt", graph.sourceFileOf(ClassName("com.example.MyService\$InnerClass")))
    }

    @Test
    fun `sourceFileOf falls back through multiple inner class levels`() {
        val graph = CallGraph(
            emptyMap(),
            sourceFiles = mapOf(ClassName("com.example.MyService") to "MyService.kt"),
        )

        assertEquals("MyService.kt", graph.sourceFileOf(ClassName("com.example.MyService\$Lambda\$1")))
    }

    @Test
    fun `sourceFileOf returns unknown when no outer class matches either`() {
        val graph = CallGraph(
            emptyMap(),
            sourceFiles = mapOf(ClassName("com.example.Other") to "Other.kt"),
        )

        assertEquals("<unknown>", graph.sourceFileOf(ClassName("com.example.Missing\$Inner")))
    }

    @Test
    fun `findMethods expands qualified property name to getter when no direct match`() {
        val getter = MethodRef(ClassName("com.example.Account"), "getAccountNumber")
        val graph = CallGraph(
            mapOf(getter to emptySet()),
        )

        val result = graph.findMethods("Account\\.accountNumber")

        assertEquals(1, result.size)
        assertEquals("getAccountNumber", result[0].methodName)
    }

    @Test
    fun `findMethods expands to setter when no direct match`() {
        val setter = MethodRef(ClassName("com.example.Account"), "setAccountNumber")
        val graph = CallGraph(
            mapOf(setter to emptySet()),
        )

        val result = graph.findMethods("Account\\.accountNumber")

        assertEquals(1, result.size)
        assertEquals("setAccountNumber", result[0].methodName)
    }

    @Test
    fun `findMethods expands to is-getter for boolean properties`() {
        val isGetter = MethodRef(ClassName("com.example.Account"), "isActive")
        val graph = CallGraph(
            mapOf(isGetter to emptySet()),
        )

        val result = graph.findMethods("Account\\.active")

        assertEquals(1, result.size)
        assertEquals("isActive", result[0].methodName)
    }

    @Test
    fun `findMethods does not expand when direct match exists`() {
        val direct = MethodRef(ClassName("com.example.Service"), "accountNumber")
        val getter = MethodRef(ClassName("com.example.Service"), "getAccountNumber")
        val graph = CallGraph(
            mapOf(direct to emptySet(), getter to emptySet()),
        )

        val result = graph.findMethods("Service\\.accountNumber")

        assertEquals(1, result.size)
        assertEquals("accountNumber", result[0].methodName)
    }

    @Test
    fun `findMethods expansion finds both getter and setter`() {
        val getter = MethodRef(ClassName("com.example.Account"), "getAccountNumber")
        val setter = MethodRef(ClassName("com.example.Account"), "setAccountNumber")
        val graph = CallGraph(
            mapOf(getter to emptySet(), setter to emptySet()),
        )

        val result = graph.findMethods("Account\\.accountNumber")

        assertEquals(2, result.size)
        val methodNames = result.map { it.methodName }.toSet()
        assertTrue("getAccountNumber" in methodNames)
        assertTrue("setAccountNumber" in methodNames)
    }

    @Test
    fun `findMethods expands with unescaped dot`() {
        val getter = MethodRef(ClassName("com.example.Account"), "getAccountNumber")
        val graph = CallGraph(
            mapOf(getter to emptySet()),
        )

        val result = graph.findMethods("Account.accountNumber")

        assertEquals(1, result.size)
        assertEquals("getAccountNumber", result[0].methodName)
    }

    @Test
    fun `findMethods expands property with fully qualified class name`() {
        val getter = MethodRef(ClassName("com.example.fieldtest.AppDependencies"), "getParticipantService")
        val graph = CallGraph(
            mapOf(getter to emptySet()),
        )

        val result = graph.findMethods("AppDependencies.participantService")

        assertEquals(1, result.size)
        assertEquals("getParticipantService", result[0].methodName)
    }

    @Test
    fun `findMethods expands property across inner class boundary`() {
        val getter = MethodRef(ClassName("com.example.fieldtest.AppDependencies\$Services"), "getParticipantService")
        val graph = CallGraph(
            mapOf(getter to emptySet()),
        )

        val result = graph.findMethods("AppDependencies.participantService")

        assertEquals(1, result.size)
        assertEquals("getParticipantService", result[0].methodName)
    }

    @Test
    fun `findMethods matches companion object method with enclosing class pattern`() {
        val companionMethod = MethodRef(ClassName("com.example.EventSender\$Companion"), "load")
        val graph = CallGraph(
            mapOf(companionMethod to emptySet()),
        )

        val result = graph.findMethods("EventSender.load")

        assertEquals(1, result.size)
        assertEquals("load", result[0].methodName)
        assertEquals(ClassName("com.example.EventSender\$Companion"), result[0].className)
    }

    @Test
    fun `findMethods still matches direct inner class pattern`() {
        val companionMethod = MethodRef(ClassName("com.example.EventSender\$Companion"), "load")
        val graph = CallGraph(
            mapOf(companionMethod to emptySet()),
        )

        val result = graph.findMethods("EventSender\\\$Companion.load")

        assertEquals(1, result.size)
        assertEquals("load", result[0].methodName)
    }

    @Test
    fun `findMethods prefers direct match over inner class expansion`() {
        val directMethod = MethodRef(ClassName("com.example.EventSender"), "load")
        val companionMethod = MethodRef(ClassName("com.example.EventSender\$Companion"), "load")
        val graph = CallGraph(
            mapOf(directMethod to emptySet(), companionMethod to emptySet()),
        )

        val result = graph.findMethods("EventSender.load")

        assertEquals(1, result.size)
        assertEquals(ClassName("com.example.EventSender"), result[0].className)
    }

    @Test
    fun `multiple methods on same class each have independent caller chains`() {
        TestClassWriter.writeClassWithMultipleMethods(
            classesDir, "com/example/UserService", "UserService.kt",
            listOf(
                MethodDef("buildNotificationMessage", emptyList()),
                MethodDef("sendResetNotification", listOf(Call("com/example/UserService", "buildNotificationMessage", "()V"))),
                MethodDef("sendDeactivationNotification", listOf(Call("com/example/UserService", "buildNotificationMessage", "()V"))),
                MethodDef("resetPassword", listOf(Call("com/example/UserService", "sendResetNotification", "()V"))),
                MethodDef("deactivateUser", listOf(Call("com/example/UserService", "sendDeactivationNotification", "()V"))),
            ),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/UserRoute", "UserRoute.kt",
            "handleReset", listOf(Call("com/example/UserService", "resetPassword", "()V")),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        // Direct callers of buildNotificationMessage
        val directCallers = graph.callersOf(ClassName("com.example.UserService"), "buildNotificationMessage")
        assertEquals(2, directCallers.size, "Expected 2 direct callers of buildNotificationMessage")
        val directCallerNames = directCallers.map { it.methodName }.toSet()
        assertTrue("sendResetNotification" in directCallerNames)
        assertTrue("sendDeactivationNotification" in directCallerNames)

        // Transitive: callers of sendResetNotification
        val resetCallers = graph.callersOf(ClassName("com.example.UserService"), "sendResetNotification")
        assertEquals(1, resetCallers.size)
        assertEquals("resetPassword", resetCallers.first().methodName)

        // Transitive: callers of resetPassword
        val passwordCallers = graph.callersOf(ClassName("com.example.UserService"), "resetPassword")
        assertEquals(1, passwordCallers.size)
        assertEquals("handleReset", passwordCallers.first().methodName)

        // Full tree via formatter should show 3 levels deep
        val result = CallTreeFormatter.format(graph, listOf(MethodRef(ClassName("com.example.UserService"), "buildNotificationMessage")), maxDepth = 5, direction = CallDirection.CALLERS)
        assertTrue(result.contains("sendResetNotification"), "Should contain sendResetNotification")
        assertTrue(result.contains("resetPassword"), "Should contain resetPassword at depth 2")
        assertTrue(result.contains("handleReset"), "Should contain handleReset at depth 3")
    }

    @Test
    fun `extracts first line number for a method with line number table`() {
        TestClassWriter.writeClassWithLineNumbers(
            classesDir, "com/example/Service", "Service.kt",
            listOf(MethodWithLines("doWork", 42, emptyList())),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        assertEquals(42, graph.lineNumberOf(MethodRef(ClassName("com.example.Service"), "doWork")))
    }

    @Test
    fun `returns null line number for method without line number table`() {
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/Stripped", "Stripped.kt", "execute", emptyList())

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        assertEquals(null, graph.lineNumberOf(MethodRef(ClassName("com.example.Stripped"), "execute")))
    }

    @Test
    fun `extracts independent line numbers for multiple methods in same class`() {
        TestClassWriter.writeClassWithLineNumbers(
            classesDir, "com/example/Service", "Service.kt",
            listOf(
                MethodWithLines("doWork", 10, emptyList()),
                MethodWithLines("doOtherWork", 25, emptyList()),
            ),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        assertEquals(10, graph.lineNumberOf(MethodRef(ClassName("com.example.Service"), "doWork")))
        assertEquals(25, graph.lineNumberOf(MethodRef(ClassName("com.example.Service"), "doOtherWork")))
    }

    @Test
    fun `sourceSetOf returns the source set assigned to a class`() {
        val graph = CallGraph(
            callerToCallees = emptyMap(),
            sourceFiles = mapOf(
                ClassName("com.example.Service") to "Service.kt",
                ClassName("com.example.ServiceTest") to "ServiceTest.kt",
            ),
            sourceSets = mapOf(
                ClassName("com.example.Service") to SourceSet.MAIN,
                ClassName("com.example.ServiceTest") to SourceSet.TEST,
            ),
        )

        assertEquals(SourceSet.MAIN, graph.sourceSetOf(ClassName("com.example.Service")))
        assertEquals(SourceSet.TEST, graph.sourceSetOf(ClassName("com.example.ServiceTest")))
    }

    @Test
    fun `sourceSetOf returns null for unknown class`() {
        val graph = CallGraph(
            callerToCallees = emptyMap(),
            sourceFiles = mapOf(ClassName("com.example.Service") to "Service.kt"),
            sourceSets = mapOf(ClassName("com.example.Service") to SourceSet.MAIN),
        )

        assertEquals(null, graph.sourceSetOf(ClassName("com.example.Missing")))
    }

    @Test
    fun `sourceSetOf defaults to null when no source sets provided`() {
        val graph = CallGraph(
            callerToCallees = emptyMap(),
            sourceFiles = mapOf(ClassName("com.example.Service") to "Service.kt"),
        )

        assertEquals(null, graph.sourceSetOf(ClassName("com.example.Service")))
    }

    @Test
    fun `build with tagged directories assigns source sets`() {
        val mainDir = tempDir.resolve("main-classes").toFile()
        mainDir.mkdirs()
        val testDir = tempDir.resolve("test-classes").toFile()
        testDir.mkdirs()

        TestClassWriter.writeClassWithCalls(mainDir, "com/example/Service", "Service.kt", "handle", emptyList())
        TestClassWriter.writeClassWithCalls(testDir, "com/example/ServiceTest", "ServiceTest.kt", "testHandle", emptyList())

        val graph = CallGraphBuilder.buildTagged(
            listOf(mainDir to SourceSet.MAIN, testDir to SourceSet.TEST),
        ).data

        assertEquals(SourceSet.MAIN, graph.sourceSetOf(ClassName("com.example.Service")))
        assertEquals(SourceSet.TEST, graph.sourceSetOf(ClassName("com.example.ServiceTest")))
    }

    @Test
    fun `detects call target from INVOKEDYNAMIC lambda bootstrap args`() {
        TestClassWriter.writeClassWithLambdaCall(
            classesDir, "com/example/Service", "Service.kt",
            callerMethod = "getPoll",
            lambdaMethodName = "getPoll\$lambda\$0",
            lambdaTargetCalls = listOf(Call("com/example/Service", "rowToPoll", "()V")),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callees = graph.calleesOf(ClassName("com.example.Service"), "getPoll")
        val calleeNames = callees.map { it.methodName }.toSet()
        assertTrue(
            "getPoll\$lambda\$0" in calleeNames,
            "getPoll should have an edge to getPoll\$lambda\$0 via INVOKEDYNAMIC, but callees were: $calleeNames",
        )
    }

    @Test
    fun `declaredMethodsOf returns methods defined in a class`() {
        TestClassWriter.writeClassWithMultipleMethods(
            classesDir, "com/example/Service", "Service.kt",
            listOf(
                MethodDef("process", emptyList()),
                MethodDef("validate", emptyList()),
            ),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val declared = graph.declaredMethodsOf(ClassName("com.example.Service"))
        assertTrue("process" in declared, "process should be in declared methods")
        assertTrue("validate" in declared, "validate should be in declared methods")
    }

    @Test
    fun `declaredMethodsOf returns empty set for unknown class`() {
        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val declared = graph.declaredMethodsOf(ClassName("com.example.Missing"))
        assertTrue(declared.isEmpty(), "Unknown class should have no declared methods")
    }

    @Test
    fun `GETFIELD on another class creates a type reference edge`() {
        TestClassWriter.writeClassWithFieldAccessAndCalls(
            classesDir, "com/example/Caller", "Caller.kt",
            "readField", FieldAccess("com/example/Target", "someField", "Ljava/lang/String;", Opcodes.GETFIELD),
        )
        TestClassWriter.writeClassFile(classesDir, "com/example/Target", "Target.kt")

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOfClass(ClassName("com.example.Target"))
        assertTrue(callers.isNotEmpty(), "GETFIELD should create a type reference edge")
        assertEquals("com.example.Caller", callers.first().className.value)
    }

    @Test
    fun `GETSTATIC on same class does not create cross-class edge`() {
        TestClassWriter.writeClassWithFieldAccessAndCalls(
            classesDir, "com/example/SelfRef", "SelfRef.kt",
            "readOwn", FieldAccess("com/example/SelfRef", "MY_CONST", "I", Opcodes.GETSTATIC),
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOfClass(ClassName("com.example.SelfRef"))
        assertTrue(callers.isEmpty(), "Same-class GETSTATIC should not create cross-class edge")
    }

    @Test
    fun `LDC Type on same class does not create cross-class edge`() {
        TestClassWriter.writeClassWithLdcType(
            classesDir, "com/example/SelfLdc", "SelfLdc.kt",
            "loadSelf", "com/example/SelfLdc",
        )

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOfClass(ClassName("com.example.SelfLdc"))
        assertTrue(callers.isEmpty(), "Same-class LDC Type should not create cross-class edge")
    }

    @Test
    fun `GETSTATIC on another class creates a type reference edge`() {
        TestClassWriter.writeClassWithFieldAccessAndCalls(
            classesDir, "com/example/Caller", "Caller.kt",
            "doWork", FieldAccess("com/example/EnumType", "SOME_VALUE", "Lcom/example/EnumType;", Opcodes.GETSTATIC),
        )
        TestClassWriter.writeClassFile(classesDir, "com/example/EnumType", "EnumType.kt")

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOfClass(ClassName("com.example.EnumType"))
        assertTrue(callers.isNotEmpty(), "GETSTATIC should create a type reference edge")
        assertEquals("com.example.Caller", callers.first().className.value)
    }

    @Test
    fun `LDC Type on another class creates a type reference edge`() {
        TestClassWriter.writeClassWithLdcType(
            classesDir, "com/example/Caller", "Caller.kt",
            "loadClass", "com/example/Anchor",
        )
        TestClassWriter.writeClassFile(classesDir, "com/example/Anchor", "Anchor.kt")

        val graph = CallGraphBuilder.build(listOf(classesDir)).data

        val callers = graph.callersOfClass(ClassName("com.example.Anchor"))
        assertTrue(callers.isNotEmpty(), "LDC Type should create a type reference edge")
        assertEquals("com.example.Caller", callers.first().className.value)
    }

    // --- Real compiled Kotlin bytecode (test-project) ---

    @Test
    fun `findMethods matches companion object method in real compiled Kotlin class`() {
        val testProjectClasses = File("test-project/build/classes/kotlin/main")
        if (!testProjectClasses.exists()) buildTestProject()

        val graph = CallGraphBuilder.build(listOf(testProjectClasses)).data

        val result = graph.findMethods("EventSender.load")

        assertTrue(result.isNotEmpty(), "Expected EventSender.load to match EventSender\$Companion.load")
        assertTrue(
            result.any { it.className.value.contains("EventSender") && it.methodName == "load" },
            "Expected a match on EventSender\$Companion.load, got: $result",
        )
    }

    @Test
    fun `find-callers of companion method includes default bridge caller`() {
        val testProjectClasses = File("test-project/build/classes/kotlin/main")
        if (!testProjectClasses.exists()) buildTestProject()

        val graph = CallGraphBuilder.build(listOf(testProjectClasses)).data
        val methods = graph.findMethods("EventSender.load")

        assertTrue(methods.isNotEmpty(), "Expected EventSender.load to resolve to methods")

        val allCallers = methods.flatMap { graph.callersOf(it.className, it.methodName) }
        assertTrue(allCallers.isNotEmpty(), "Expected at least one caller of EventSender\$Companion.load")

        val callerNames = allCallers.map { it.methodName }.toSet()
        assertTrue("load\$default" in callerNames, "Expected load\$default as caller of load (default param bridge), got: $callerNames")
    }

    private fun buildTestProject() {
        val testProjectDir = File("test-project")
        val gradlew = File(testProjectDir.parentFile, "gradlew").absolutePath
        val process = ProcessBuilder(gradlew, "classes")
            .directory(testProjectDir)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "Failed to build test-project (exit $exitCode): $output" }
    }
}
