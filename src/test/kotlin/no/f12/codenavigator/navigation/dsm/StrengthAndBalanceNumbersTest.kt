package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Strength and balance: unknown targets stay unknown, and `dsm-depth` groups packages for both. */
class StrengthAndBalanceNumbersTest {

    private fun dep(from: String, to: String) =
        PackageDependency(PackageName(from.substringBeforeLast('.')), PackageName(to.substringBeforeLast('.')), ClassName(from), ClassName(to))

    @Test
    fun `an edge whose targets are all unclassified is UNKNOWN, not CONTRACT`() {
        val result = StrengthClassifier.classify(listOf(dep("com.x.a.A", "com.x.b.B")), emptyMap())

        assertEquals(IntegrationStrength.UNKNOWN, result.entries.single().strength)
    }

    @Test
    fun `depth groups packages under the root and drops edges inside a group`() {
        val deps = listOf(dep("com.x.a.one.A", "com.x.b.two.B"), dep("com.x.a.one.A", "com.x.a.two.C"))

        assertEquals(deps, PackageGrouping.atDepth(deps, PackageName("com.x"), 0))
        assertEquals(
            listOf(PackageName("com.x.a") to PackageName("com.x.b")),
            PackageGrouping.atDepth(deps, PackageName("com.x"), 1).map { it.sourcePackage to it.targetPackage },
        )
    }

    @Test
    fun `the depth option's default is the task's own`() {
        assertEquals(0, BalanceConfig.parse(emptyMap()).depth)
        assertEquals(0, StrengthConfig.parse(emptyMap()).depth)
        assertEquals(2, BalanceConfig.parse(mapOf("dsm-depth" to "2")).depth)
    }

    @Test
    fun `no verdict is offered that can never be given`() {
        assertFalse(BalanceVerdict.entries.any { it.name == "OVER_ENGINEERED" })
    }
}

class BalanceCompositionRootConfigTest {
    @org.junit.jupiter.api.io.TempDir lateinit var dir: java.io.File

    @kotlin.test.Test
    fun `packages holding configured composition roots count as composition roots`() {
        java.io.File(dir, "cnav-config.json").writeText("""{"rings":{"compositionRoots":["com.x.wiring.*"],"notCompositionRoots":["com.x.wiring.Fake*"]}}""")
        val classes = listOf("com.x.wiring.AppContext", "com.x.wiring.FakeThing", "com.x.domain.Order").map { no.f12.codenavigator.navigation.types.ClassName(it) }

        kotlin.test.assertEquals(
            setOf(no.f12.codenavigator.navigation.types.PackageName("com.x.wiring")),
            BalanceOrchestrator.configuredCompositionRoots(classes, ProjectConfig.load(dir).rings),
        )
    }
}

class BalanceVolatilityContextTest {
    @kotlin.test.Test
    fun `volatility numbers say what they are and what counts as high`() {
        val entry = BalanceEntry(PackageName("a"), PackageName("b"), IntegrationStrength.FUNCTIONAL, 2, 30, 4, BalanceVerdict.DANGER, "", volatile = true)
        val result = BalanceResult(listOf(entry), volatilityMedian = 12)

        kotlin.test.assertTrue("median" in BalanceFormatter.format(result) && "12" in BalanceFormatter.format(result), BalanceFormatter.format(result))
        kotlin.test.assertTrue("median" in BalanceFormatter.formatLlm(result), BalanceFormatter.formatLlm(result))
        kotlin.test.assertTrue("\"volatile\":true" in BalanceFormatter.formatJson(result), BalanceFormatter.formatJson(result))
    }
}
