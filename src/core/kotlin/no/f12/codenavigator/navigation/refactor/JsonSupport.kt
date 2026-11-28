package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.escapeJson

fun changesToJson(changes: List<RenameChange>): String =
    if (changes.isEmpty()) "[]"
    else changes.joinToString(",", "[", "]") { change ->
        val escapedPath = escapeJson(change.filePath)
        val escapedBefore = escapeJson(change.before)
        val escapedAfter = escapeJson(change.after)
        """{"filePath":"$escapedPath","before":"$escapedBefore","after":"$escapedAfter"}"""
    }

fun changesFromJson(obj: Map<String, Any?>): List<RenameChange> {
    val changesArr = obj["changes"] as? List<*> ?: return emptyList()
    return changesArr.map { item ->
        @Suppress("UNCHECKED_CAST")
        val map = item as Map<String, Any?>
        RenameChange(
            filePath = map["filePath"] as String,
            before = map["before"] as String,
            after = map["after"] as String,
        )
    }
}
