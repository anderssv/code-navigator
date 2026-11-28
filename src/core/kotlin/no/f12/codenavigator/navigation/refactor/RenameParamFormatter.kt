package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.escapeJson

import no.f12.codenavigator.config.OutputFormat

object RenameParamFormatter {

    private const val COMPILE_RECOMMENDATION = "IMPORTANT: Automated refactoring is not always fully accurate. Compile the project to verify all call sites were updated correctly."

    fun format(result: RenameResult, config: RenameParamConfig): String =
        when (config.format) {
            OutputFormat.TEXT -> formatText(result, config)
            OutputFormat.JSON -> formatJson(result, config)
            OutputFormat.LLM -> formatLlm(result, config)
            OutputFormat.DIFF -> formatDiff(result)
        }

    private fun formatDiff(result: RenameResult): String =
        formatChangesAsUnifiedDiff(result.changes).ifEmpty { "No changes needed." }

    private fun formatText(result: RenameResult, config: RenameParamConfig): String {
        if (result.changes.isEmpty()) return "No changes needed."

        val mode = if (config.preview) "Preview" else "Applied"
        val header = "$mode: rename ${config.className}.${config.methodName} param '${config.paramName}' -> '${config.newName}' (${result.changes.size} file${if (result.changes.size != 1) "s" else ""})"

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
            for (warning in result.warnings) {
                appendLine(warning)
            }
            if (!config.preview) {
                appendLine(COMPILE_RECOMMENDATION)
            }
            for (candidate in result.cascadeCandidates) {
                appendLine("Consider cascading rename: ${candidate.className}.${candidate.methodName} param '${candidate.paramName}'")
            }
        }.trimEnd()
    }

    private fun formatJson(result: RenameResult, config: RenameParamConfig): String {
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
        val cascadeJson = if (result.cascadeCandidates.isNotEmpty()) {
            val candidates = result.cascadeCandidates.joinToString(",", "[", "]") { c ->
                """{"className":"${escapeJson(c.className)}","methodName":"${escapeJson(c.methodName)}","paramName":"${escapeJson(c.paramName)}"}"""
            }
            ""","cascadeCandidates":$candidates"""
        } else {
            ""
        }
        val warningsJson = if (result.warnings.isNotEmpty()) {
            val items = result.warnings.joinToString(",", "[", "]") { "\"${escapeJson(it)}\"" }
            ""","warnings":$items"""
        } else {
            ""
        }
        return """{"preview":${config.preview},"param":"${escapeJson(config.paramName)}","newName":"${escapeJson(config.newName)}","changes":$changesJson$recommendationJson$cascadeJson$warningsJson}"""
    }

    private fun formatLlm(result: RenameResult, config: RenameParamConfig): String {
        if (result.changes.isEmpty()) return "No changes needed."

        val mode = if (config.preview) "preview" else "applied"
        val header = "rename-param ${config.paramName} -> ${config.newName} in ${config.className}.${config.methodName} ($mode, ${result.changes.size} file${if (result.changes.size != 1) "s" else ""})"

        return buildString {
            appendLine(header)
            appendLine()
            for (change in result.changes) {
                val diff = computeUnifiedDiff(change.filePath, change.before, change.after)
                if (diff.isNotEmpty()) {
                    appendLine(diff)
                }
            }
            for (warning in result.warnings) {
                appendLine(warning)
            }
            if (!config.preview) {
                appendLine(COMPILE_RECOMMENDATION)
            }
            for (candidate in result.cascadeCandidates) {
                appendLine("Consider cascading rename: ${candidate.className}.${candidate.methodName} param '${candidate.paramName}'")
            }
        }.trimEnd()
    }
}
