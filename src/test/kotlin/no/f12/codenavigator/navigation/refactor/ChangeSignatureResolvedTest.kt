package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** change-signature edits the function, its overrides and the calls that resolve to them, keeping every argument. */
class ChangeSignatureResolvedTest {

    @TempDir lateinit var dir: File

    private fun change(source: String, newParams: String, defaults: Map<String, String> = emptyMap()): ChangeSignatureResult {
        val classes = KotlinSnippet.compile(File(dir, "c"), mapOf("A.kt" to source))
        File(dir, "src").mkdirs(); File(dir, "src/A.kt").writeText(source)
        return ChangeSignatureRewriter.change(listOf(File(dir, "src")), listOf(classes), "p.Svc", "send", newParams, defaults, preview = true)
    }

    private val source = """
        package p

        open class Svc { open fun send(to: String, body: String, urgent: Boolean = false): String = to + body }
        class Loud : Svc() { override fun send(to: String, body: String, urgent: Boolean) = to }
        class Other { fun send(to: String, body: String) = to }

        fun use(s: Svc, o: Other) = listOf(
            s.send("a", "b"),
            s.send("a", body = "b", urgent = true),
            s.send(body = "b", to = "a"),
            o.send("x", "y"),
            Loud().send("q", "r", false),
        )
    """.trimIndent()

    @Test
    fun `reorder, remove and add with a default - declarations, overrides and calls by resolution`() {
        val result = change(source, "body: String, to: String, priority: Int = 0")

        assertEquals(null, result.reason)
        assertEquals(
            source
                .replace("open fun send(to: String, body: String, urgent: Boolean = false)", "open fun send(body: String, to: String, priority: Int = 0)")
                .replace("override fun send(to: String, body: String, urgent: Boolean)", "override fun send(body: String, to: String, priority: Int)")
                .replace("s.send(\"a\", \"b\")", "s.send(\"b\", \"a\")")
                .replace("s.send(\"a\", body = \"b\", urgent = true)", "s.send(body = \"b\", \"a\")")
                .replace("Loud().send(\"q\", \"r\", false)", "Loud().send(\"r\", \"q\")"),
            result.changes.single().after,
        )
    }

    @Test
    fun `an added parameter without a default takes the given value at every call`() {
        val result = change(source, "to: String, body: String, urgent: Boolean = false, cc: String", mapOf("cc" to "\"none\""))

        assertTrue("s.send(\"a\", \"b\", cc = \"none\")" in result.changes.single().after, result.changes.single().after)
    }

    @Test
    fun `refuses instead of guessing`() {
        assertTrue(change(source, "to: String, cc: String").reason!!.contains("cc"), "no value for an added parameter")
        assertTrue(change(source.replace("= to + body", "= to + body + urgent"), "to: String, body: String").reason!!.contains("urgent"), "removed but used")
        val overloaded = source.replace("class Svc {", "class Svc { fun send(n: Int) = n;")
        assertTrue(change(overloaded, "to: String").reason!!.contains("overload"), "overloads")
    }

    @Test
    fun `generic types in the parameter list are not split on their commas`() {
        assertEquals(listOf("m", "n"), ChangeSignatureRewriter.parseParamList("m: Map<String, Int>, n: Pair<A, B> = Pair(a, b)").map { it.name })
    }
}
