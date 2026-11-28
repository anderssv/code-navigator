package no.f12.codenavigator.formatting

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The one JSON escaper and parser: everything written must be valid JSON and read back unchanged. */
class JsonTest {

    private val awkward = "quote\" back\\ slash/ nl\n cr\r tab\t bs\b ff\u000C nul\u0000 esc\u001B æøå 🍀"

    @Test
    fun `control characters are escaped so the output is valid json`() {
        val escaped = escapeJson(awkward)

        assertTrue(escaped.none { it < ' ' }, escaped)
    }

    @Test
    fun `what is escaped reads back unchanged`() {
        assertEquals(mapOf("s" to awkward), parseJsonObject("{\"s\":\"${escapeJson(awkward)}\"}"))
    }

    @Test
    fun `the parser decodes every escape json allows`() {
        val parsed = parseJsonObject("""{"s":"\u0041\/\b\f\"\\\n\r\t\ud83c\udf40"}""")

        assertEquals("A/\b\u000C\"\\\n\r\t🍀", parsed["s"])
    }

    @Test
    fun `numbers that json can't hold are written as null`() {
        assertEquals("""{"a":null,"b":null,"c":1.5}""", jsonObject("a" to Double.NaN, "b" to Float.POSITIVE_INFINITY, "c" to 1.5))
    }
}
