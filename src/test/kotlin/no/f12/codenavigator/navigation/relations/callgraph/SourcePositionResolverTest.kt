package no.f12.codenavigator.navigation.relations.callgraph

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SourcePositionResolverTest {

    private val classes = listOf(File("test-project/build/classes/kotlin/main"))
    private val file = "src/main/kotlin/com/example/variants/position/Person.kt"
    private val person = "com.example.variants.position.Person"

    private fun at(line: Int) = SourcePositionResolver.resolve(classes, file, line, File("test-project"))

    @Test
    fun `a line inside a method body resolves to that method`() {
        assertEquals(SourcePositionResolver.Target.Method(person, "actionsOn"), at(6))
    }

    @Test
    fun `the declaration line of a block-bodied function resolves to it`() {
        assertEquals(SourcePositionResolver.Target.Method(person, "actionsOn"), at(5))
    }

    @Test
    fun `an expression-bodied function resolves on its own line`() {
        assertEquals(SourcePositionResolver.Target.Method(person, "greet"), at(10))
    }

    @Test
    fun `the class line resolves to the class`() {
        assertEquals(SourcePositionResolver.Target.Type(person), at(3))
    }

    @Test
    fun `a file that has no compiled classes is an error naming it`() {
        val e = assertFailsWith<IllegalArgumentException> { SourcePositionResolver.resolve(classes, "src/main/kotlin/x/Nope.kt", 3) }
        assertTrue(e.message!!.contains("Nope.kt"), e.message)
    }

    @Test
    fun `file and line become the find-usages properties`() {
        val props = SourcePositionResolver.toUsageProperties(classes, mapOf("file" to file, "line" to "6", "format" to "llm"))

        assertEquals(mapOf("owner-class" to person, "method" to "actionsOn", "format" to "llm"), props)
    }

    @Test
    fun `a line outside any declaration says so instead of falling back to the whole class`() {
        assertEquals(SourcePositionResolver.Target.None("not inside a declaration (package, imports or between declarations)"), at(1))
        assertEquals(SourcePositionResolver.Target.None("not inside a declaration (package, imports or between declarations)"), at(9))
    }

    @Test
    fun `find-usages on a line outside any declaration is an error naming the line`() {
        val e = assertFailsWith<IllegalArgumentException> { SourcePositionResolver.toUsageProperties(classes, mapOf("file" to file, "line" to "1"), File("test-project")) }
        assertTrue(e.message!!.contains("Person.kt:1") && e.message!!.contains("not inside a declaration"), e.message)
    }
}

class SourcePositionInlinedLinesTest {

    @org.junit.jupiter.api.io.TempDir lateinit var dir: File

    @Test
    fun `lines of inlined library code do not stretch a method past the file`() {
        val source = listOf(
            "package p",
            "class Svc {",
            "    fun outer(): Runnable {",
            "        val r = object : Runnable {",
            "            override fun run() {",
            "                repeat(3) { println(it) }",
            "                println(\"x\")",
            "            }",
            "        }",
            "        println(\"after\")",
            "        return r",
            "    }",
            "}",
        ).joinToString("\n") + "\n"
        val classes = no.f12.codenavigator.testsupport.KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        File(dir, "x/p").mkdirs()
        File(dir, "x/p/A.kt").writeText(source)

        assertEquals(SourcePositionResolver.Target.Method("p.Svc\$outer\$r\$1", "run"), SourcePositionResolver.resolve(listOf(classes), "x/p/A.kt", 7, dir))
    }
}
