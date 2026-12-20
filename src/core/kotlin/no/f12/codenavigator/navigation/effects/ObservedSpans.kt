package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.formatting.parseJsonObject
import java.io.File

/** One span of an OpenTelemetry trace, as much of it as the effects join needs. */
data class ObservedSpan(
    val id: String,
    val parentId: String?,
    val scope: String,
    val name: String,
    /** The OTLP span kind: 1 internal, 2 server, 3 client. */
    val kind: Int,
    val attributes: Map<String, String>,
)

/**
 * Spans from OTLP JSON (`resourceSpans`, or the `scopeSpans` lines of the agent's logging-otlp exporter), found in a
 * file or in every file under a directory. Log prefixes and the XML escaping of a Gradle test report are tolerated:
 * a line is read from its first `{`.
 */
object ObservedSpans {

    private val READABLE = setOf("json", "jsonl", "log", "txt", "xml", "out")

    fun read(path: File): List<ObservedSpan> {
        val files = if (path.isDirectory) path.walkTopDown().filter { it.isFile && it.extension in READABLE }.toList() else listOf(path)
        return files.flatMap { file -> file.useLines { lines -> lines.flatMap { parseLine(it).asSequence() }.toList() } }
    }

    fun parseLine(line: String): List<ObservedSpan> {
        if ("\"spanId\"" !in line && "&quot;spanId&quot;" !in line) return emptyList()
        val start = line.indexOf('{').takeIf { it >= 0 } ?: return emptyList()
        val json = line.substring(start).let { if (it.contains("&quot;")) unescapeXml(it) else it }
        val root = runCatching { parseJsonObject(json) }.getOrNull() ?: return emptyList()
        val scopeSpans = (root["resourceSpans"] as? List<*>)?.flatMap { (it as? Map<*, *>)?.get("scopeSpans") as? List<*> ?: emptyList<Any?>() }
            ?: (root["scopeSpans"] as? List<*>) ?: return emptyList()
        return scopeSpans.filterIsInstance<Map<*, *>>().flatMap { scopeSpan ->
            val scope = ((scopeSpan["scope"] as? Map<*, *>)?.get("name") as? String).orEmpty()
            (scopeSpan["spans"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().map { span -> toSpan(scope, span) }
        }
    }

    private fun toSpan(scope: String, span: Map<*, *>): ObservedSpan {
        val attributes = (span["attributes"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().mapNotNull { a ->
            val key = a["key"] as? String ?: return@mapNotNull null
            val value = (a["value"] as? Map<*, *>)?.values?.firstOrNull()?.toString() ?: return@mapNotNull null
            key to value
        }.toMap()
        val kind = when (val k = span["kind"]) {
            is Number -> k.toInt()
            is String -> when {
                k.endsWith("CLIENT") -> 3
                k.endsWith("SERVER") -> 2
                k.endsWith("INTERNAL") -> 1
                else -> k.toIntOrNull() ?: 0
            }
            else -> 0
        }
        return ObservedSpan(span["spanId"] as String, (span["parentSpanId"] as? String)?.takeIf { it.isNotEmpty() }, scope, span["name"] as? String ?: "", kind, attributes)
    }

    private fun unescapeXml(s: String) = s.replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&apos;", "'").replace("&amp;", "&")
}
