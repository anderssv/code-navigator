package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ObservedEffectsTest {

    @TempDir lateinit var dir: File

    private fun span(id: String, parent: String?, scope: String, name: String, kind: Int, vararg attributes: Pair<String, String>): String {
        val attrs = attributes.joinToString(",") { """{"key":"${it.first}","value":{"stringValue":"${it.second}"}}""" }
        val parentField = parent?.let { ""","parentSpanId":"$it"""" } ?: ""
        return """{"resource":{"attributes":[]},"scopeSpans":[{"scope":{"name":"$scope"},"spans":[{"traceId":"t","spanId":"$id"$parentField,"name":"$name","kind":$kind,"attributes":[$attrs]}]}]}"""
    }

    private fun method(id: String, parent: String?, cls: String, fn: String) =
        span(id, parent, "io.opentelemetry.methods", "${cls.substringAfterLast('.')}.$fn", 1, "code.namespace" to cls, "code.function" to fn)

    private fun jdbc(id: String, parent: String?, statement: String) = span(id, parent, "io.opentelemetry.jdbc", statement, 3, "db.system" to "postgresql")

    @Test
    fun `the scope is production code unless said otherwise`() {
        assertEquals(no.f12.codenavigator.navigation.types.Scope.PROD, ObservedEffectsConfig.parse(mapOf("spans" to "s")).scope)
    }

    @Test
    fun `a value class's mangled method name is matched by its plain name`() {
        assertEquals("p.Orders.approve", ObservedEffects.demangle("p.Orders.approve-V0zP6H0"))
        assertEquals("p.Orders.approve-all", ObservedEffects.demangle("p.Orders.approve-all"))
    }

    @Test
    fun `a line of the agent's log output is read from its first brace`() {
        val line = "[otel.javaagent 2026-12-20] [worker] INFO io.opentelemetry.exporter.logging.otlp.OtlpJsonLoggingSpanExporter - " + jdbc("2", "1", "INSERT test.orders")

        assertEquals(listOf("INSERT test.orders"), ObservedSpans.parseLine(line).map { it.name })
    }

    @Test
    fun `a Gradle test report's escaped line is read`() {
        val line = jdbc("2", "1", "INSERT test.orders").replace("\"", "&quot;")

        assertEquals(listOf("INSERT test.orders"), ObservedSpans.parseLine(line).map { it.name })
    }

    @Test
    fun `a database statement is a write or a read, a client call an http call`() {
        val insert = ObservedSpans.parseLine(jdbc("2", null, "INSERT test.orders")).single()
        val select = ObservedSpans.parseLine(jdbc("3", null, "SELECT test.orders")).single()
        val http = ObservedSpans.parseLine(span("4", null, "io.opentelemetry.apache-httpclient", "POST", 3, "http.request.method" to "POST", "server.address" to "api.example.com")).single()
        val internal = ObservedSpans.parseLine(method("5", null, "p.Orders", "approve")).single()

        assertEquals("DB write" to "INSERT test.orders", ObservedEffects.classify(insert))
        assertEquals("DB read", ObservedEffects.classify(select)?.first)
        assertEquals("HTTP" to "POST api.example.com", ObservedEffects.classify(http))
        assertNull(ObservedEffects.classify(internal))
    }

    @Test
    fun `an effect counts for every project method above it`() {
        val spans = listOf(
            method("1", null, "p.Api", "post"), method("2", "1", "p.Orders", "approve"), jdbc("3", "2", "INSERT test.orders"), jdbc("4", null, "INSERT test.seed"),
        ).flatMap { ObservedSpans.parseLine(it) }

        val observation = ObservedEffects.observe(spans)

        assertEquals(mapOf("DB write" to 1), observation.perMethod["p.Orders.approve"])
        assertEquals(mapOf("DB write" to 1), observation.perMethod["p.Api.post"])
        assertEquals(mapOf("DB write" to 1), observation.unattributed)
    }

    @Test
    fun `coverage says which methods ran, lambdas included`() {
        val xml = File(dir, "jacoco.xml")
        xml.writeText(
            """<?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">
            <report name="x"><package name="p">
              <class name="p/Orders"><method name="approve" desc="()V"><counter type="INSTRUCTION" missed="0" covered="5"/></method><method name="cancel" desc="()V"><counter type="INSTRUCTION" missed="4" covered="0"/></method></class>
              <class name="p/Jobs${'$'}run${'$'}1"><method name="invoke" desc="()V"><counter type="INSTRUCTION" missed="0" covered="2"/></method></class>
            </package></report>""".trimIndent(),
        )
        val coverage = JacocoCoverage.read(xml)

        assertTrue(coverage.covers("p.Orders", "approve"))
        assertEquals(false, coverage.covers("p.Orders", "cancel"))
        assertTrue(coverage.covers("p.Jobs", "run"))
        assertEquals(false, coverage.knows("p.Other"))
    }

    @Test
    fun `static effects, coverage and observed spans are joined per method`() {
        val source = """
            package p
            class Orders(private val c: java.sql.Connection) {
                fun approve() { c.prepareStatement("update").executeUpdate(); c.commit() }
                fun cancel() { c.prepareStatement("update").executeUpdate() }
                fun ping() { java.net.URL("http://x").openConnection().connect() }
            }
        """.trimIndent()
        val classes = KotlinSnippet.compile(File(dir, "src"), mapOf("A.kt" to source))
        File(dir, "spans.jsonl").writeText(
            listOf(method("1", null, "p.Orders", "approve"), jdbc("2", "1", "UPDATE test.orders"), jdbc("3", null, "INSERT test.seed")).joinToString("\n"),
        )
        File(dir, "jacoco.xml").writeText(
            """<report name="x"><package name="p"><class name="p/Orders">
               <method name="approve" desc="()V"><counter type="INSTRUCTION" missed="0" covered="5"/></method>
               <method name="cancel" desc="()V"><counter type="INSTRUCTION" missed="4" covered="0"/></method>
               </class></package></report>""",
        )
        val config = ObservedEffectsConfig.parse(mapOf("spans" to "spans.jsonl", "coverage" to "jacoco.xml", "scope" to "all"))

        val output = ObservedEffectsOrchestrator.run(config, listOf(classes to SourceSet.MAIN), File(dir, "cache"), dir, ProjectConfig.load(dir))
        val text = ObservedEffectsFormatter.format(output, OutputFormat.TEXT)

        assertEquals(
            listOf(
                "  p.Orders.approve  can: 1 DB write, 1 DB commit  ran: yes  saw: 1 DB write",
                "  p.Orders.cancel  can: 1 DB write  ran: no  saw: none",
            ),
            text.lines().filter { it.startsWith("  p.Orders") },
        )
        assertTrue("2 methods with effects: 1 seen in the run, 0 run but not seen, 1 not run by any test." in text, text)
        assertTrue("with no instrumented project method above it" in text && "1 DB write" in text.lines().last(), text)
    }

    @Test
    fun `writes outside SQL are writes`() {
        fun kind(system: String, operation: String) = ObservedEffects.classify(ObservedSpan("1", null, "x", "x", 3, mapOf("db.system.name" to system, "db.operation.name" to operation)))?.first
        assertEquals(listOf("DB write", "DB write", "DB read", "DB write", "DB read"), listOf(kind("redis", "SET"), kind("redis", "EVAL"), kind("redis", "GET"), kind("mongodb", "insert"), kind("mongodb", "find")))
    }
}
