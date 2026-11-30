package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.*

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.relations.callgraph.CallDirection
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.CallTreeFormatter
import no.f12.codenavigator.navigation.relations.callgraph.CallTreeNode
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import kotlin.test.Test
import kotlin.test.assertEquals

class CalleeTreeFormatterTest {

    @Test
    fun `method with no callees shows no callees message`() {
        val graph = CallGraph(emptyMap())
        val target = MethodRef(ClassName("com.example.Service"), "doWork")

        val result = CallTreeFormatter.format(graph, listOf(target), maxDepth = 3, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Service.doWork
              (no callees)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `method with one callee shows it indented`() {
        val caller = MethodRef(ClassName("com.example.Controller"), "handleRequest")
        val callee = MethodRef(ClassName("com.example.Service"), "doWork")
        val graph = CallGraph(
            mapOf(caller to setOf(callee)),
            sourceFiles = mapOf(ClassName("com.example.Service") to "Service.kt"),
        )

        val result = CallTreeFormatter.format(graph, listOf(caller), maxDepth = 3, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Controller.handleRequest
              → com.example.Service.doWork (Service.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `multiple callees sorted alphabetically`() {
        val caller = MethodRef(ClassName("com.example.Orchestrator"), "run")
        val graph = CallGraph(
            mapOf(
                caller to setOf(
                    MethodRef(ClassName("com.example.ZService"), "execute"),
                    MethodRef(ClassName("com.example.AService"), "execute"),
                ),
            ),
            sourceFiles = mapOf(
                ClassName("com.example.AService") to "AService.kt",
                ClassName("com.example.ZService") to "ZService.kt",
            ),
        )

        val result = CallTreeFormatter.format(graph, listOf(caller), maxDepth = 3, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Orchestrator.run
              → com.example.AService.execute (AService.kt)
              → com.example.ZService.execute (ZService.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `transitive callees render nested`() {
        val a = MethodRef(ClassName("com.example.A"), "start")
        val b = MethodRef(ClassName("com.example.B"), "middle")
        val c = MethodRef(ClassName("com.example.C"), "end")
        val graph = CallGraph(
            mapOf(
                a to setOf(b),
                b to setOf(c),
            ),
            sourceFiles = mapOf(
                ClassName("com.example.B") to "B.kt",
                ClassName("com.example.C") to "C.kt",
            ),
        )

        val result = CallTreeFormatter.format(graph, listOf(a), maxDepth = 3, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.A.start
              → com.example.B.middle (B.kt)
                → com.example.C.end (C.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `depth limit stops recursion`() {
        val a = MethodRef(ClassName("com.example.A"), "start")
        val b = MethodRef(ClassName("com.example.B"), "middle")
        val c = MethodRef(ClassName("com.example.C"), "end")
        val graph = CallGraph(
            mapOf(
                a to setOf(b),
                b to setOf(c),
            ),
            sourceFiles = mapOf(
                ClassName("com.example.B") to "B.kt",
                ClassName("com.example.C") to "C.kt",
            ),
        )

        val result = CallTreeFormatter.format(graph, listOf(a), maxDepth = 1, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.A.start
              → com.example.B.middle (B.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `cycle detection prevents infinite recursion`() {
        val a = MethodRef(ClassName("com.example.A"), "callB")
        val b = MethodRef(ClassName("com.example.B"), "callA")
        val graph = CallGraph(
            mapOf(
                a to setOf(b),
                b to setOf(a),
            ),
            sourceFiles = mapOf(
                ClassName("com.example.A") to "A.kt",
                ClassName("com.example.B") to "B.kt",
            ),
        )

        val result = CallTreeFormatter.format(graph, listOf(a), maxDepth = 10, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.A.callB
              → com.example.B.callA (B.kt)
                → com.example.A.callB (A.kt) (shown above)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `source file shown as unknown when not tracked`() {
        val caller = MethodRef(ClassName("com.example.Service"), "run")
        val callee = MethodRef(ClassName("com.example.External"), "invoke")
        val graph = CallGraph(
            mapOf(caller to setOf(callee)),
            sourceFiles = emptyMap(),
        )

        val result = CallTreeFormatter.format(graph, listOf(caller), maxDepth = 3, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Service.run
              → com.example.External.invoke (<unknown>)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `filter removes external callees from output`() {
        val caller = MethodRef(ClassName("com.example.Service"), "run")
        val projectCallee = MethodRef(ClassName("com.example.Repo"), "save")
        val jdkCallee = MethodRef(ClassName("java.lang.Object"), "toString")
        val kotlinCallee = MethodRef(ClassName("kotlin.jvm.internal.Intrinsics"), "checkNotNullParameter")
        val graph = CallGraph(
            mapOf(caller to setOf(projectCallee, jdkCallee, kotlinCallee)),
            sourceFiles = mapOf(
                ClassName("com.example.Service") to "Service.kt",
                ClassName("com.example.Repo") to "Repo.kt",
            ),
        )
        val projectClasses = setOf("com.example.Service", "com.example.Repo")

        val result = CallTreeFormatter.format(
            graph,
            listOf(caller),
            maxDepth = 3,
            direction = CallDirection.CALLEES,
            filter = { it.className.value in projectClasses },
        )

        assertEquals(
            """
            com.example.Service.run
              → com.example.Repo.save (Repo.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `filter with all callees filtered shows no callees message`() {
        val caller = MethodRef(ClassName("com.example.Service"), "run")
        val jdkCallee = MethodRef(ClassName("java.lang.Object"), "toString")
        val graph = CallGraph(
            mapOf(caller to setOf(jdkCallee)),
        )
        val projectClasses = setOf("com.example.Service")

        val result = CallTreeFormatter.format(
            graph,
            listOf(caller),
            maxDepth = 3,
            direction = CallDirection.CALLEES,
            filter = { it.className.value in projectClasses },
        )

        assertEquals(
            """
            com.example.Service.run
              (no callees)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `filter applies to transitive callees`() {
        val a = MethodRef(ClassName("com.example.A"), "start")
        val b = MethodRef(ClassName("com.example.B"), "middle")
        val jdk = MethodRef(ClassName("java.lang.String"), "valueOf")
        val c = MethodRef(ClassName("com.example.C"), "end")
        val graph = CallGraph(
            mapOf(
                a to setOf(b),
                b to setOf(jdk, c),
            ),
            sourceFiles = mapOf(
                ClassName("com.example.B") to "B.kt",
                ClassName("com.example.C") to "C.kt",
            ),
        )
        val projectClasses = setOf("com.example.A", "com.example.B", "com.example.C")

        val result = CallTreeFormatter.format(
            graph,
            listOf(a),
            maxDepth = 3,
            direction = CallDirection.CALLEES,
            filter = { it.className.value in projectClasses },
        )

        assertEquals(
            """
            com.example.A.start
              → com.example.B.middle (B.kt)
                → com.example.C.end (C.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `multiple matched methods each get their own tree`() {
        val a = MethodRef(ClassName("com.example.ServiceA"), "run")
        val b = MethodRef(ClassName("com.example.ServiceB"), "run")
        val calleeA = MethodRef(ClassName("com.example.RepoA"), "save")
        val calleeB = MethodRef(ClassName("com.example.RepoB"), "save")
        val graph = CallGraph(
            mapOf(
                a to setOf(calleeA),
                b to setOf(calleeB),
            ),
            sourceFiles = mapOf(
                ClassName("com.example.RepoA") to "RepoA.kt",
                ClassName("com.example.RepoB") to "RepoB.kt",
            ),
        )

        val result = CallTreeFormatter.format(graph, listOf(a, b), maxDepth = 3, direction = CallDirection.CALLEES)

        assertEquals(
            """
            com.example.ServiceA.run
              → com.example.RepoA.save (RepoA.kt)

            com.example.ServiceB.run
              → com.example.RepoB.save (RepoB.kt)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `collapsed implementor count renders as a suffix note`() {
        val interfaceNode = CallTreeNode(
            method = MethodRef(ClassName("com.example.Repository"), "save"),
            sourceFile = "Repository.kt",
            lineNumber = null,
            children = emptyList(),
            collapsedImplementorCount = 5,
        )
        val root = CallTreeNode(
            method = MethodRef(ClassName("com.example.Controller"), "handle"),
            sourceFile = "Controller.kt",
            lineNumber = null,
            children = listOf(interfaceNode),
        )

        val result = CallTreeFormatter.renderTrees(listOf(root), CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Controller.handle
              → com.example.Repository.save (Repository.kt) (+5 more implementors, use ${no.f12.codenavigator.registry.toolText("{pf:max-implementors}")} to see all)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `singular implementor wording when exactly one is collapsed`() {
        val interfaceNode = CallTreeNode(
            method = MethodRef(ClassName("com.example.Repository"), "save"),
            sourceFile = "Repository.kt",
            lineNumber = null,
            children = emptyList(),
            collapsedImplementorCount = 1,
        )
        val root = CallTreeNode(
            method = MethodRef(ClassName("com.example.Controller"), "handle"),
            sourceFile = "Controller.kt",
            lineNumber = null,
            children = listOf(interfaceNode),
        )

        val result = CallTreeFormatter.renderTrees(listOf(root), CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Controller.handle
              → com.example.Repository.save (Repository.kt) (+1 more implementor, use ${no.f12.codenavigator.registry.toolText("{pf:max-implementors}")} to see all)
            """.trimIndent(),
            result,
        )
    }

    @Test
    fun `no suffix when nothing was collapsed`() {
        val node = CallTreeNode(
            method = MethodRef(ClassName("com.example.Repository"), "save"),
            sourceFile = "Repository.kt",
            lineNumber = null,
            children = emptyList(),
        )
        val root = CallTreeNode(
            method = MethodRef(ClassName("com.example.Controller"), "handle"),
            sourceFile = "Controller.kt",
            lineNumber = null,
            children = listOf(node),
        )

        val result = CallTreeFormatter.renderTrees(listOf(root), CallDirection.CALLEES)

        assertEquals(
            """
            com.example.Controller.handle
              → com.example.Repository.save (Repository.kt)
            """.trimIndent(),
            result,
        )
    }
}
