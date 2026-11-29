package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** rename-param edits the parameter, its uses and named arguments of calls to the function or its overrides; nothing else. */
class RenameParamResolvedTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p

        open class Svc { open fun send(to: String, body: String): String { val x = to; return x + to + body } }
        class Loud : Svc() { override fun send(to: String, body: String) = to.uppercase() }
        class Other { fun send(to: String) = to }
        class Holder(val to: String)
        class Box(size: Int) {
            val area = size * size
            init { require(size > 0) }
        }

        fun use(s: Svc, o: Other, h: Holder): String {
            val to = "local"
            return s.send(to = to, body = "b") + o.send(to = "x") + h.to + Loud().send(to = "y", body = "z") + Box(size = 2).area
        }
    """.trimIndent()

    private fun rename(cls: String, method: String, param: String, newName: String): String {
        val classes = KotlinSnippet.compile(File(dir, "c"), mapOf("A.kt" to source))
        File(dir, "src").mkdirs(); File(dir, "src/A.kt").writeText(source)
        return RenameParamRewriter.rename(listOf(File(dir, "src")), cls, method, param, newName, preview = true, classesRoots = listOf(classes))
            .changes.single().after
    }

    @Test
    fun `a method parameter, its overrides and named arguments are renamed, look-alikes are not`() {
        assertEquals(
            source
                .replace("open fun send(to: String, body: String): String { val x = to; return x + to + body }",
                    "open fun send(recipient: String, body: String): String { val x = recipient; return x + recipient + body }")
                .replace("override fun send(to: String, body: String) = to.uppercase()", "override fun send(recipient: String, body: String) = recipient.uppercase()")
                .replace("s.send(to = to,", "s.send(recipient = to,")
                .replace("Loud().send(to = \"y\"", "Loud().send(recipient = \"y\""),
            rename("p.Svc", "send", "to", "recipient"),
        )
    }

    @Test
    fun `a constructor parameter is renamed in initializers, init blocks and named arguments`() {
        assertEquals(
            source
                .replace("class Box(size: Int)", "class Box(side: Int)")
                .replace("val area = size * size", "val area = side * side")
                .replace("require(size > 0)", "require(side > 0)")
                .replace("Box(size = 2)", "Box(side = 2)"),
            rename("p.Box", "<init>", "size", "side"),
        )
    }
}
