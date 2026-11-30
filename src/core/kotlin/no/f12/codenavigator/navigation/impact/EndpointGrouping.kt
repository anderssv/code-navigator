package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.ktor.Endpoint

/**
 * Endpoints for reading: a change in shared code can reach dozens, so past a handful they are grouped by the first
 * path segments (`/api/orders/v1`) and the wrappers around them, one header per group.
 */
object EndpointGrouping {

    private const val FLAT_UP_TO = 5
    private const val PREFIX_SEGMENTS = 3

    fun render(endpoints: List<Endpoint>, indent: String): String {
        if (endpoints.size <= FLAT_UP_TO) return endpoints.joinToString("\n") { "$indent$it" }
        val groups = endpoints.groupBy { prefixOf(it.path) to it.guards }
            .toSortedMap(compareBy<Pair<String, List<String>>> { it.first }.thenBy { it.second.joinToString() })
        return groups.entries.joinToString("\n") { (key, group) ->
            val (prefix, guards) = key
            val wrappers = if (guards.isEmpty()) "" else ", inside ${guards.joinToString(" → ")}"
            "$indent$prefix$wrappers (${group.size}):\n" +
                group.sortedBy { "${it.path} ${it.verb}" }.joinToString("\n") { "$indent  ${it.verb} ${it.path.removePrefix(prefix).ifEmpty { "/" }}" }
        }
    }

    private fun prefixOf(path: String): String = "/" + path.split('/').filter { it.isNotEmpty() }.take(PREFIX_SEGMENTS).joinToString("/")
}
