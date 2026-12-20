package no.f12.codenavigator.navigation.effects

/** Which project method each outgoing call of a run was made under, and what the call was. */
data class Observation(
    val spanCount: Int,
    /** Per project method (`p.Class.method`): effect kind to how many times it was seen under that method, callers' counts included. */
    val perMethod: Map<String, Map<String, Int>>,
    /** What was seen with no instrumented project method above it (test code, methods not instrumented). */
    val unattributed: Map<String, Int>,
    /** A short description of each distinct effect per kind (`INSERT public.orders`), for the reader. */
    val details: Map<String, Set<String>>,
)

object ObservedEffects {

    private val WRITE_OPERATIONS = setOf("INSERT", "UPDATE", "DELETE", "MERGE", "CREATE", "ALTER", "DROP", "TRUNCATE") + LibraryEffectRules.NON_SQL_WRITES

    /** The effect a span stands for, as a kind of [EffectKinds] and a description; null for spans that are not outgoing calls. */
    fun classify(span: ObservedSpan): Pair<String, String>? {
        val a = span.attributes
        if (span.scope.contains("jdbc") || a.containsKey("db.system") || a.containsKey("db.system.name")) {
            val statement = (a["db.query.text"] ?: a["db.statement"] ?: span.name).trim()
            val operation = (a["db.operation.name"] ?: a["db.operation"] ?: statement.substringBefore(' ')).uppercase()
            val kind = if (operation in WRITE_OPERATIONS) "DB write" else "DB read"
            return kind to span.name
        }
        if (span.kind != 3) return null
        val method = a["http.request.method"] ?: a["http.method"]
        if (method != null || a.containsKey("url.full") || a.containsKey("http.url")) {
            val target = a["server.address"] ?: a["net.peer.name"] ?: a["url.full"] ?: a["http.url"].orEmpty()
            return "HTTP" to "${method ?: ""} $target".trim()
        }
        return "Remote call" to "${span.scope.substringAfterLast('.')} ${span.name}".trim()
    }

    /** The project method a method span stands for: `code.function.name`, or `code.namespace` + `code.function`. */
    fun projectMethod(span: ObservedSpan): String? {
        val a = span.attributes
        a["code.function.name"]?.let { return it }
        val namespace = a["code.namespace"] ?: return null
        val function = a["code.function"] ?: return null
        return "$namespace.$function"
    }

    /** A method without Kotlin's name mangling for value classes (`changeStatus-V0zP6H0`), which is how a span and a stack name it. */
    fun demangle(method: String): String = method.replace(Regex("-[A-Za-z0-9_]{7}$"), "")

    fun observe(spans: List<ObservedSpan>): Observation {
        val byId = spans.associateBy { it.id }
        val perMethod = linkedMapOf<String, MutableMap<String, Int>>()
        val unattributed = linkedMapOf<String, Int>()
        val details = linkedMapOf<String, MutableSet<String>>()
        for (span in spans) {
            val (kind, description) = classify(span) ?: continue
            details.getOrPut(kind) { linkedSetOf() } += description
            val methods = linkedSetOf<String>()
            var parent = span.parentId?.let(byId::get)
            var steps = 0
            while (parent != null && steps++ < 1000) {
                projectMethod(parent)?.let { methods += it }
                parent = parent.parentId?.let(byId::get)
            }
            if (methods.isEmpty()) unattributed.merge(kind, 1, Int::plus)
            else methods.map(::demangle).distinct().forEach { m -> perMethod.getOrPut(m) { linkedMapOf() }.merge(kind, 1, Int::plus) }
        }
        return Observation(spans.size, perMethod, unattributed, details)
    }
}
