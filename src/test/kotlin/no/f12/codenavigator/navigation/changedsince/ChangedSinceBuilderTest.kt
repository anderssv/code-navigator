package no.f12.codenavigator.navigation.changedsince

import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.bytecode.SourceSetResolver
import no.f12.codenavigator.navigation.*

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.changedsince.ChangedSinceBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChangedSinceBuilderTest {

    @Test
    fun `single changed class with one caller shows that caller`() {
        val graph = testCallGraph(
            method("com.example.Controller", "handle") to method("com.example.Service", "process"),
            projectClasses = setOf("com.example.Controller", "com.example.Service"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Service")),
            graph = graph,
            projectOnly = false,
        )

        assertEquals(1, result.size)
        assertEquals(ClassName("com.example.Service"), result[0].className)
        assertEquals(1, result[0].callers.size)
        assertEquals(ClassName("com.example.Controller"), result[0].callers.first().className)
    }

    @Test
    fun `changed class with no callers shows empty blast radius`() {
        val graph = testCallGraph(
            method("com.example.Service", "process") to method("com.example.Repo", "save"),
            projectClasses = setOf("com.example.Service", "com.example.Repo"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Service")),
            graph = graph,
            projectOnly = false,
        )

        assertEquals(1, result.size)
        assertTrue(result[0].callers.isEmpty())
    }

    @Test
    fun `multiple changed classes each show their own callers`() {
        val graph = testCallGraph(
            method("com.example.Controller", "handle") to method("com.example.Service", "process"),
            method("com.example.Service", "process") to method("com.example.Repo", "save"),
            projectClasses = setOf("com.example.Controller", "com.example.Service", "com.example.Repo"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Service"), ClassName("com.example.Repo")),
            graph = graph,
            projectOnly = false,
        )

        assertEquals(2, result.size)
        val serviceImpact = result.first { it.className.value == "com.example.Service" }
        val repoImpact = result.first { it.className.value == "com.example.Repo" }
        assertEquals(setOf(ClassName("com.example.Controller")), serviceImpact.callers.map { it.className }.toSet())
        assertEquals(setOf(ClassName("com.example.Service")), repoImpact.callers.map { it.className }.toSet())
    }

    @Test
    fun `callers from within the same changed class are excluded`() {
        val graph = testCallGraph(
            method("com.example.Service", "handle") to method("com.example.Service", "process"),
            method("com.example.Controller", "call") to method("com.example.Service", "handle"),
            projectClasses = setOf("com.example.Controller", "com.example.Service"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Service")),
            graph = graph,
            projectOnly = false,
        )

        assertEquals(1, result.size)
        assertEquals(1, result[0].callers.size)
        assertEquals(ClassName("com.example.Controller"), result[0].callers.first().className)
    }

    @Test
    fun `respects project-only filter to exclude external callers`() {
        val graph = testCallGraph(
            method("com.example.Controller", "handle") to method("com.example.Service", "process"),
            method("org.framework.Runner", "run") to method("com.example.Service", "process"),
            projectClasses = setOf("com.example.Controller", "com.example.Service"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Service")),
            graph = graph,
            projectOnly = true,
        )

        assertEquals(1, result.size)
        assertEquals(1, result[0].callers.size)
        assertEquals(ClassName("com.example.Controller"), result[0].callers.first().className)
    }

    @Test
    fun `callers are deduplicated when multiple methods of changed class are called`() {
        val graph = testCallGraph(
            method("com.example.Controller", "handle") to method("com.example.Service", "process"),
            method("com.example.Controller", "handle") to method("com.example.Service", "validate"),
            projectClasses = setOf("com.example.Controller", "com.example.Service"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Service")),
            graph = graph,
            projectOnly = false,
        )

        assertEquals(1, result.size)
        assertEquals(1, result[0].callers.size, "Same caller method calling two methods should appear once")
    }

    @Test
    fun `result is sorted by number of callers descending`() {
        val graph = testCallGraph(
            method("com.example.A", "a1") to method("com.example.Popular", "doWork"),
            method("com.example.B", "b1") to method("com.example.Popular", "doWork"),
            method("com.example.C", "c1") to method("com.example.Popular", "doWork"),
            method("com.example.A", "a1") to method("com.example.Lonely", "doWork"),
            projectClasses = setOf("com.example.A", "com.example.B", "com.example.C", "com.example.Popular", "com.example.Lonely"),
        )

        val result = ChangedSinceBuilder.build(
            changedClasses = setOf(ClassName("com.example.Popular"), ClassName("com.example.Lonely")),
            graph = graph,
            projectOnly = false,
        )

        assertEquals(2, result.size)
        assertEquals(ClassName("com.example.Popular"), result[0].className, "Most callers first")
        assertEquals(ClassName("com.example.Lonely"), result[1].className)
        assertEquals(3, result[0].callers.size)
        assertEquals(1, result[1].callers.size)
    }

    @Test
    fun `scope leaves out changed classes and callers in the other source set`(@org.junit.jupiter.api.io.TempDir dir: java.io.File) {
        val main = java.io.File(dir, "main").apply { mkdirs() }
        val test = java.io.File(dir, "test").apply { mkdirs() }
        for (name in listOf("Service", "Repo", "Controller")) TestClassWriter.writeClassFile(main, "p/$name", "$name.kt")
        for (name in listOf("ServiceTest", "RepoTest", "RepoTest2")) TestClassWriter.writeClassFile(test, "p/$name", "$name.kt")
        val sourceSets = SourceSetResolver.from(listOf(main to SourceSet.MAIN, test to SourceSet.TEST))
        fun impact(name: String, vararg callers: String) = ChangedClassImpact(ClassName("p.$name"), "$name.kt", callers.map { MethodRef(ClassName("p.$it"), "run") }.toSet())
        val impacts = listOf(impact("Repo", "RepoTest", "RepoTest2"), impact("Service", "Controller", "ServiceTest"), impact("ServiceTest"))

        val prod = impacts.inScope(Scope.PROD, sourceSets).map { it.className.simpleName() to it.callers.map { c -> c.className.simpleName() } }

        assertEquals(listOf("Service" to listOf("Controller"), "Repo" to emptyList()), prod)
        assertEquals(listOf(ClassName("p.ServiceTest")), impacts.inScope(Scope.TEST, sourceSets).map { it.className })
    }
}
