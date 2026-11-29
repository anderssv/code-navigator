package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.escapeJson

import no.f12.codenavigator.config.OutputFormat

object RenamePropertyFormatter {

    private const val COMPILE_RECOMMENDATION = "IMPORTANT: Automated refactoring is not always fully accurate. Compile the project to verify all access sites were updated correctly."

    fun format(result: RenamePropertyResult, config: RenamePropertyConfig): String =
        when (config.format) {
            OutputFormat.TEXT -> formatText(result, config)
            OutputFormat.JSON -> formatJson(result, config)
            OutputFormat.LLM -> formatLlm(result, config)
            OutputFormat.DIFF -> formatDiff(result)
        }

    private fun formatDiff(result: RenamePropertyResult): String =
        formatChangesAsUnifiedDiff(result.changes).ifEmpty { "No changes needed." }

    private fun formatText(result: RenamePropertyResult, config: RenamePropertyConfig): String {
        if (result.changes.isEmpty()) return "No changes needed."

        val mode = if (config.preview) "Preview" else "Applied"
        val header = "$mode: rename ${config.className}.${config.propertyName} -> ${config.newName} (${result.changes.size} file${if (result.changes.size != 1) "s" else ""})"

        return buildString {
            appendLine(header)
            appendLine()
            for (change in result.changes) {
                appendLine("--- ${change.filePath}")
                val diffLines = computeDiff(change.before, change.after)
                for (line in diffLines) {
                    appendLine(line)
                }
                appendLine()
            }
            result.warnings.forEach { appendLine("WARNING: $it") }
            if (!config.preview) {
                appendLine(COMPILE_RECOMMENDATION)
            }
        }.trimEnd()
    }

    private fun formatJson(result: RenamePropertyResult, config: RenamePropertyConfig): String {
        val changesJson = if (result.changes.isEmpty()) {
            "[]"
        } else {
            result.changes.joinToString(",", "[", "]") { change ->
                val escapedPath = escapeJson(change.filePath)
                val diffLines = computeDiff(change.before, change.after)
                val diffJson = diffLines.joinToString(",", "[", "]") { "\"${escapeJson(it)}\"" }
                """{"filePath":"$escapedPath","diff":$diffJson}"""
            }
        }
        val recommendationJson = if (!config.preview) ""","recommendation":"${escapeJson(COMPILE_RECOMMENDATION)}"""" else ""
        return """{"preview":${config.preview},"property":"${escapeJson(config.propertyName)}","newName":"${escapeJson(config.newName)}","changes":$changesJson,"warnings":${result.warnings.joinToString(",", "[", "]") { "\"${escapeJson(it)}\"" }}$recommendationJson}"""
    }

    private fun formatLlm(result: RenamePropertyResult, config: RenamePropertyConfig): String {
        if (result.changes.isEmpty()) return "No changes needed."

        val mode = if (config.preview) "preview" else "applied"
        val header = "rename-property ${config.propertyName} -> ${config.newName} in ${config.className} ($mode, ${result.changes.size} file${if (result.changes.size != 1) "s" else ""})"

        return buildString {
            appendLine(header)
            appendLine()
            for (change in result.changes) {
                val diff = computeUnifiedDiff(change.filePath, change.before, change.after)
                if (diff.isNotEmpty()) {
                    appendLine(diff)
                }
            }
            result.warnings.forEach { appendLine("WARNING: $it") }
            if (!config.preview) {
                appendLine(COMPILE_RECOMMENDATION)
                append(RefactoringHints.renamePropertyFollowUp(config.propertyName))
            }
        }.trimEnd()
    }
}
