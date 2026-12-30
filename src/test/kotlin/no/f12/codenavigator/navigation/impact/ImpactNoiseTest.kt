package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ImpactNoiseTest {

    @TempDir lateinit var dir: File

    private fun run(source: String, pattern: String, scope: String = "all", test: String? = null): ChangeImpact {
        val main = KotlinSnippet.compile(File(dir, "main"), mapOf("A.kt" to source))
        val dirs = buildList {
            add(main to SourceSet.MAIN)
            if (test != null) add(KotlinSnippet.compile(File(dir, "test"), mapOf("T.kt" to test), classpath = listOf(main)) to SourceSet.TEST)
        }
        return ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf("pattern" to pattern, "scope" to scope)), dirs, File(dir, "cache"), ProjectConfig.load(dir), dir).impact!!
    }

    @Test
    fun `with scope prod the changed list leaves out test methods`() {
        val impact = run("package p\nclass Orders { fun approve() = 1 }\n", "Orders.approve,OrdersTest.seed", "prod",
            test = "package p\nclass OrdersTest { fun seed() = 2 }\n")

        assertEquals(listOf("p.Orders.approve"), impact.changed.map { it.qualifiedName })
    }

    @Test
    fun `a changed lambda or anonymous body is listed as the function it is written in`() {
        val impact = run("package p\nclass Jobs {\n    fun all() { Thread(object : Runnable { override fun run() { println() } }).start() }\n}\n", "Jobs.all,Jobs\$all\$1.run")

        assertEquals(listOf("p.Jobs.all"), impact.changed.map { it.qualifiedName })
    }

    @Test
    fun `changing a constructor does not impact other classes' constructors`() {
        val impact = run("package p\nclass Req(val a: String)\nclass Other(val b: String)\nfun make() = Req(\"x\")\n", "Req.<init>")

        assertEquals(listOf("p.AKt.make"), impact.impacted.map { it.method.qualifiedName })
    }

    @Test
    fun `changing toString does not impact everything that stringifies something`() {
        val impact = run("package p\nclass Req { override fun toString() = \"x\" }\nclass Other { fun d(o: Any) = o.toString() }\n", "Req.toString")

        assertFalse(impact.impacted.any { it.method.className.value == "p.Other" }, impact.impacted.toString())
    }
}

class ImpactEntryPointsTest {

    @TempDir lateinit var dir: File

    @Test
    fun `a changed main is still an entry point of the change`() {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to "package p\nfun helper() = 1\nfun main() { helper() }\n"))
        val impact = ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf("pattern" to "AKt.main")), listOf(classes to SourceSet.MAIN), File(dir, "c"), ProjectConfig.load(dir), dir).impact!!

        assertEquals(listOf("p.AKt.main"), impact.entryPoints.map { it.method.qualifiedName })
    }
}

class ImpactEffectOrderTest {

    @TempDir lateinit var dir: File

    @Test
    fun `effect counts are in the same kind order on every line`() {
        val src = "package p\nclass A(private val c: java.sql.Connection) {\n    fun one() { c.commit(); c.prepareStatement(\"x\").executeUpdate() }\n    fun two() { c.prepareStatement(\"x\").executeUpdate(); c.commit() }\n}\n"
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to src))
        val impact = ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf("pattern" to "A.one,A.two")), listOf(classes to SourceSet.MAIN), File(dir, "c"), ProjectConfig.load(dir), dir).impact!!

        val kinds = impact.effects.values.map { it.keys.toList() }.distinct()
        assertEquals(1, kinds.size, kinds.toString())
    }
}
