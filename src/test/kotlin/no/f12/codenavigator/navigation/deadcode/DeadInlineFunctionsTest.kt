package no.f12.codenavigator.navigation.deadcode

import no.f12.codenavigator.navigation.bytecode.InlineMethodDetector
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Inline functions used to be skipped by dead-code entirely; their call sites are now found from the inlining markers. */
class DeadInlineFunctionsTest {

    private val classes = listOf(File("test-project/build/classes/kotlin/main"))
    private val dead = DeadCodeFinder.find(
        DeadCodeQuery(
            graph = CallGraphBuilder.build(classes).data,
            inlineMethods = InlineMethodDetector.scanAll(classes),
            filter = Regex("inlinecallers"),
        ),
    )

    private fun named(name: String) = dead.filter { it.memberName == name }

    @Test
    fun `an inline function that is called is not dead`() {
        assertTrue(named("withPoll").isEmpty(), "$dead")
    }

    @Test
    fun `an inline function nothing calls is reported, at no more than medium confidence`() {
        val unused = named("unusedInline").single()

        assertEquals(DeadCodeConfidence.MEDIUM, unused.confidence)
    }
}
