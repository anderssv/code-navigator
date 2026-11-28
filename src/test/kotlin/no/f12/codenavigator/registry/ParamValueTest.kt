package no.f12.codenavigator.registry

import no.f12.codenavigator.navigation.dsm.TypeAffinityConfig
import no.f12.codenavigator.navigation.report.ReportConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A value that doesn't parse is an error naming the option, never a silent fall back to the default. */
class ParamValueTest {

    private fun rejects(param: ParamDef<*>, value: String) {
        val e = assertFailsWith<IllegalArgumentException> { param.parseFrom(mapOf(param.name to value)) }
        assertTrue(param.name in e.message!! && value in e.message!!, e.message)
    }

    @Test
    fun `numbers, booleans and dates that don't parse are rejected`() {
        rejects(TaskRegistry.TOP, "abc")
        rejects(TaskRegistry.TOP, "5x")
        rejects(TaskRegistry.ALL_TASKS.flatMap { it.params }.first { it.type == ParamType.DOUBLE }, "high")
        rejects(TaskRegistry.ALL_TASKS.flatMap { it.params }.first { it.type == ParamType.BOOLEAN }, "yes")
        rejects(TaskRegistry.ALL_TASKS.flatMap { it.params }.first { it.type == ParamType.DATE }, "last week")
    }

    @Test
    fun `values that parse, and absent ones, still work`() {
        assertEquals(7, TaskRegistry.TOP.parseFrom(mapOf("top" to " 7 ")))
        assertEquals(50, TaskRegistry.TOP.parseFrom(emptyMap()))
    }

    @Test
    fun `options parsed outside the registry reject bad numbers too`() {
        assertEquals(20, ReportConfig.parse(emptyMap()).top)
        assertTrue("top" in assertFailsWith<IllegalArgumentException> { ReportConfig.parse(mapOf("top" to "abc")) }.message!!)
        assertEquals(1, TypeAffinityConfig.parse(mapOf("package" to "a")).threshold)
        assertTrue("threshold" in assertFailsWith<IllegalArgumentException> { TypeAffinityConfig.parse(mapOf("package" to "a", "threshold" to "abc")) }.message!!)
    }
}
