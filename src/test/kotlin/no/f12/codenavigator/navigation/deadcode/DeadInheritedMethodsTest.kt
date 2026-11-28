package no.f12.codenavigator.navigation.deadcode

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Methods used only through a subclass or an interface reached through an abstract base (fixtures: variants/inherited). */
class DeadInheritedMethodsTest {

    private val classes = listOf(File("test-project/build/classes/kotlin/main"))
    private val dead = DeadCodeFinder.find(DeadCodeQuery(graph = CallGraphBuilder.build(classes).data, filter = Regex("variants\\.inherited")))
    private fun isDead(cls: String, method: String) = dead.any { it.className.value.endsWith(".$cls") && it.memberName == method }

    @Test
    fun `a base-class method called only through a subclass is not dead`() {
        assertTrue(!isDead("BaseTask", "buildOptions"), "$dead")
    }

    @Test
    fun `an implementation reached through an interface its abstract base implements is not dead`() {
        assertTrue(!isDead("Impl", "op"), "$dead")
    }

    @Test
    fun `methods nothing calls are still reported, so the checks above mean something`() {
        assertTrue(isDead("TaskRunner", "start") || dead.any { it.className.value.endsWith(".TaskRunner") }, "$dead")
    }
}
