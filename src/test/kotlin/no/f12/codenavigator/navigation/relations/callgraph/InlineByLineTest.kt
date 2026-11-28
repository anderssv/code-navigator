package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** An inlined call belongs to the class its code came from (by the SMAP line), not every inlined class with that name. */
class InlineByLineTest {

    @TempDir lateinit var dir: File

    @Test
    fun `only the inline function actually inlined gets the caller`() {
        val classes = KotlinSnippet.compile(
            dir,
            mapOf(
                "Alpha.kt" to "package p\n\nobject Alpha {\n    inline fun wrap(f: () -> Int): Int = f() + 1\n}\n",
                "Beta.kt" to "package p\n\nobject Beta {\n    inline fun wrap(f: () -> Int): Int = f() + 2\n    inline fun other(): Int = 3\n}\n",
                "User.kt" to "package p\n\nclass User {\n    fun use(): Int = Alpha.wrap { 1 } + Beta.other()\n}\n",
            ),
        )
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val use = MethodRef(ClassName("p.User"), "use")

        assertEquals(setOf(use), graph.callersOf(ClassName("p.Alpha"), "wrap"))
        assertEquals(setOf(use), graph.callersOf(ClassName("p.Beta"), "other"))
        assertEquals(emptySet(), graph.callersOf(ClassName("p.Beta"), "wrap"))
    }
}
