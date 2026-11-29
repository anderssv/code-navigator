package no.f12.codenavigator.navigation.refactor

object RefactoringHints {

    fun moveClassFollowUp(from: String): String = buildString {
        appendLine()
        appendLine("### Follow-up")
        appendLine("Verify the structural impact of the move:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:package-deps} {p:scope=prod}"))
        appendLine(no.f12.codenavigator.registry.toolText("  {t:rings} {p:mode=emergent} {p:scope=prod}"))
        appendLine(no.f12.codenavigator.registry.toolText("  {t:cycles} {p:scope=prod}"))
        appendLine()
        appendLine("Check for stale references to the old location:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:find-usages} {p:type=\"${from.substringAfterLast('.')}\"} {p:scope=prod}"))
    }

    fun renameMethodFollowUp(methodName: String, newName: String): String = buildString {
        appendLine()
        appendLine("### Follow-up")
        appendLine("Verify no stale references remain:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:find-usages} {p:type=\"$methodName\"} {p:scope=prod}"))
    }

    fun renamePropertyFollowUp(propertyName: String): String = buildString {
        appendLine()
        appendLine("### Follow-up")
        appendLine("Verify no stale references remain:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:find-usages} {p:type=\"$propertyName\"} {p:scope=prod}"))
    }

    fun safeDeleteFollowUp(): String = buildString {
        appendLine()
        appendLine("### Follow-up")
        appendLine("Check for newly dead code exposed by this deletion:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:dead} {p:scope=prod}"))
        appendLine(no.f12.codenavigator.registry.toolText("  {t:find-usages} {p:scope=prod} # verify no broken references"))
    }

    fun changeSignatureFollowUp(methodName: String): String = buildString {
        appendLine()
        appendLine("### Follow-up")
        appendLine("Verify all callers were updated:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:find-usages} {p:type=\"$methodName\"} {p:scope=prod}"))
    }

    fun executePlanFollowUp(): String = buildString {
        appendLine()
        appendLine("### Follow-up")
        appendLine("Recompile and verify the structural improvement:")
        appendLine(no.f12.codenavigator.registry.toolText("  {t:package-deps} {p:scope=prod}"))
        appendLine(no.f12.codenavigator.registry.toolText("  {t:rings} {p:mode=emergent} {p:scope=prod}"))
        appendLine(no.f12.codenavigator.registry.toolText("  {t:cycles} {p:scope=prod}"))
    }
}
