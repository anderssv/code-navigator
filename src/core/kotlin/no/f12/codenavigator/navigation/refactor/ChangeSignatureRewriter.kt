package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.parseJsonObject

import no.f12.codenavigator.formatting.escapeJson

import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import java.io.File

data class ChangeSignatureResult(
    val changes: List<RenameChange> = emptyList(),
    val reason: String? = null,
) {
    fun toJson(): String {
        val reasonJson = reason?.let { ""","reason":"${escapeJson(it)}"""" } ?: ""
        return """{"changes":${changesToJson(changes)}$reasonJson}"""
    }

    companion object {
        fun fromJson(json: String): ChangeSignatureResult {
            val obj = parseJsonObject(json)
            val changes = changesFromJson(obj)
            val reason = obj["reason"] as? String
            return ChangeSignatureResult(changes = changes, reason = reason)
        }
    }
}

data class ParamSpec(
    val name: String,
    val typeAndDefault: String,
)

object ChangeSignatureRewriter {

    fun change(
        sourceRoots: List<File>,
        classDirectories: List<File>,
        className: String,
        methodName: String,
        newParams: String,
        defaults: Map<String, String> = emptyMap(),
        preview: Boolean = false,
        /** Library jars and dirs the sources compile against: calls through library types only resolve with them. */
        dependencyClasspath: List<java.nio.file.Path> = emptyList(),
    ): ChangeSignatureResult {
        // Calls are found and rebuilt by resolution: without it, a call can't be told from a same-named one, or its
        // arguments mapped to parameters, so there is no name-matching fallback.
        if (classDirectories.isEmpty()) return ChangeSignatureResult(reason = "change-signature needs the compiled classes; compile first.")
        val newParamSpecs = try { parseParamList(newParams) } catch (e: IllegalStateException) { return ChangeSignatureResult(reason = e.message) }
        val outcome = KotlinReferenceResolver.tryBuild(sourceRoots, classDirectories.map { it.toPath() } + dependencyClasspath)?.use { resolver ->
            ResolvedChangeSignature.change(resolver, className, methodName, newParamSpecs, defaults)
        } ?: return ChangeSignatureResult(reason = "Couldn't resolve the sources (the Kotlin compiler failed to start); nothing was changed.")
        return when (outcome) {
            is ResolvedChangeSignature.Refused -> ChangeSignatureResult(reason = outcome.reason)
            is ResolvedChangeSignature.Edits -> {
                val changes = sourceRoots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
                    .mapNotNull { file ->
                        val edits = outcome.byFile[file.canonicalPath] ?: return@mapNotNull null
                        val content = file.readText()
                        RenameChange(file.absolutePath, content, applyEdits(content, edits))
                    }
                if (!preview) changes.forEach { SourceWriter.write(it.filePath, it.after) }
                ChangeSignatureResult(changes = changes)
            }
        }
    }

    @Suppress("unused")
    private fun changeByName(
        sourceRoots: List<File>,
        className: String,
        methodName: String,
        newParams: String,
        defaults: Map<String, String>,
        preview: Boolean,
    ): ChangeSignatureResult {
        val location = DeclarationFinder.locate(sourceRoots, className)
        if (!location.found) return ChangeSignatureResult(reason = "Declaration not found: $className")

        val newParamSpecs = parseParamList(newParams)

        return withKotlinPsiFactory("change-signature-target") { psiFactory ->
            var currentParams: List<ParamSpec>? = null
            val changes = mutableListOf<RenameChange>()

            // First pass: find the declaration in the known declaration file only
            val declFile = location.declarationFile!!
            run {
                val content = declFile.readText()
                val ktFile = psiFactory.createFile(declFile.name, content)
                val filePackage = ktFile.packageFqName.asString()

                val classDecls = ktFile.collectDescendantsOfType<KtClassOrObject>()
                for (clazz in classDecls) {
                    if (clazz !is KtClass) continue
                    if (!matchesFqn(buildClassFqn(filePackage, clazz), className)) continue
                    val method = clazz.declarations
                        .filterIsInstance<KtNamedFunction>()
                        .firstOrNull { it.name == methodName }
                    if (method == null) {
                        // Also check companion objects
                        val companionMethod = (clazz as? KtClass)?.companionObjects
                            ?.flatMap { it.declarations.filterIsInstance<KtNamedFunction>() }
                            ?.firstOrNull { it.name == methodName }
                        if (companionMethod != null) {
                            currentParams = companionMethod.valueParameters.map { p ->
                                ParamSpec(p.name ?: "", p.text.substringAfter(p.name ?: "").trimStart().removePrefix(":").trim())
                            }
                            val paramList = companionMethod.valueParameterList ?: continue
                            val newParamText = newParamSpecs.joinToString(", ") { "${it.name}: ${it.typeAndDefault}" }
                            val edits = listOf(TextEdit(paramList.textOffset + 1, paramList.textLength - 2, newParamText))
                            val after = applyEdits(content, edits)
                            if (after != content) {
                                changes.add(RenameChange(declFile.absolutePath, content, after))
                            }
                            break
                        }
                        continue
                    }

                    currentParams = method.valueParameters.map { p ->
                        ParamSpec(p.name ?: "", p.text.substringAfter(p.name ?: "").trimStart().removePrefix(":").trim())
                    }

                    // Rewrite declaration
                    val paramList = method.valueParameterList ?: continue
                    val newParamText = newParamSpecs.joinToString(", ") { "${it.name}: ${it.typeAndDefault}" }
                    val edits = listOf(TextEdit(paramList.textOffset + 1, paramList.textLength - 2, newParamText))
                    val after = applyEdits(content, edits)
                    if (after != content) {
                        changes.add(RenameChange(declFile.absolutePath, content, after))
                    }
                    break
                }
            } // end run (first pass)

            if (currentParams == null) {
                return ChangeSignatureResult(reason = "Method not found: $className.$methodName")
            }

            // Check if new params need defaults
            val addedParams = newParamSpecs.filter { new -> currentParams!!.none { it.name == new.name } }
            for (added in addedParams) {
                if (!defaults.containsKey(added.name)) {
                    return ChangeSignatureResult(reason = "No default provided for new parameter '${added.name}'. Use defaults parameter.")
                }
            }

            // Build mapping from old positions to new positions
            val oldParamNames = currentParams!!.map { it.name }
            val newParamNames = newParamSpecs.map { it.name }

            // Second pass: rewrite call sites across all files referencing the class
            for (file in location.callSiteFiles) {
                val content = file.readText()
                val ktFile = psiFactory.createFile(file.name, content)

                // Reuse already-updated content if declaration was already changed in first pass
                val existingChangeIdx = changes.indexOfFirst { it.filePath == file.absolutePath }
                val workingContent = if (existingChangeIdx >= 0) changes[existingChangeIdx].after else content

                val ktFileForCalls = if (existingChangeIdx >= 0) {
                    psiFactory.createFile(file.name, workingContent)
                } else {
                    ktFile
                }

                val edits = mutableListOf<TextEdit>()
                val callExprs = ktFileForCalls.collectDescendantsOfType<KtCallExpression>()
                for (call in callExprs) {
                    val callee = call.calleeExpression as? KtNameReferenceExpression ?: continue
                    if (callee.getReferencedName() != methodName) continue
                    rewriteCallSite(call, oldParamNames, newParamNames, defaults, edits)
                }

                if (edits.isNotEmpty()) {
                    val after = applyEdits(workingContent, edits.distinctBy { it.offset })
                    if (after != workingContent) {
                        val original = if (existingChangeIdx >= 0) changes[existingChangeIdx].before else content
                        if (existingChangeIdx >= 0) {
                            changes[existingChangeIdx] = RenameChange(file.absolutePath, original, after)
                        } else {
                            changes.add(RenameChange(file.absolutePath, content, after))
                        }
                    }
                }
            }

            if (!preview) {
                for (change in changes) {
                    SourceWriter.write(change.filePath, change.after)
                }
            }

            ChangeSignatureResult(changes = changes)
        }
    }

    private fun rewriteCallSite(
        call: KtCallExpression,
        oldParamNames: List<String>,
        newParamNames: List<String>,
        defaults: Map<String, String>,
        edits: MutableList<TextEdit>,
    ) {
        val argList = call.valueArgumentList ?: return
        val args = call.valueArguments

        // Determine if call uses named args
        val usesNamedArgs = args.any { it.getArgumentName() != null }

        if (usesNamedArgs) {
            rewriteNamedCallSite(argList, args, oldParamNames, newParamNames, defaults, edits)
        } else {
            rewritePositionalCallSite(argList, args, oldParamNames, newParamNames, defaults, edits)
        }
    }

    private fun rewritePositionalCallSite(
        argList: KtValueArgumentList,
        args: List<KtValueArgument>,
        oldParamNames: List<String>,
        newParamNames: List<String>,
        defaults: Map<String, String>,
        edits: MutableList<TextEdit>,
    ) {
        // Map old positional args to their param names
        val argsByOldName = mutableMapOf<String, String>()
        for ((i, arg) in args.withIndex()) {
            if (i < oldParamNames.size) {
                argsByOldName[oldParamNames[i]] = arg.getArgumentExpression()?.text ?: ""
            }
        }

        // Build new arg list in new order
        val newArgs = newParamNames.map { name ->
            argsByOldName[name] ?: defaults[name] ?: "TODO()"
        }

        val newArgText = newArgs.joinToString(", ")
        edits.add(TextEdit(argList.textOffset + 1, argList.textLength - 2, newArgText))
    }

    private fun rewriteNamedCallSite(
        argList: KtValueArgumentList,
        args: List<KtValueArgument>,
        oldParamNames: List<String>,
        newParamNames: List<String>,
        defaults: Map<String, String>,
        edits: MutableList<TextEdit>,
    ) {
        // Extract existing named args
        val namedArgs = mutableMapOf<String, String>()
        for (arg in args) {
            val name = arg.getArgumentName()?.text ?: continue
            val value = arg.getArgumentExpression()?.text ?: ""
            namedArgs[name] = value
        }

        // Build new arg list: keep existing named args that are still in params, add new ones
        val newArgs = newParamNames.mapNotNull { name ->
            val value = namedArgs[name] ?: defaults[name] ?: return@mapNotNull null
            "$name = $value"
        }

        val newArgText = newArgs.joinToString(", ")
        edits.add(TextEdit(argList.textOffset + 1, argList.textLength - 2, newArgText))
    }

    internal fun parseParamList(params: String): List<ParamSpec> {
        if (params.isBlank()) return emptyList()
        return splitTopLevel(params).map { param ->
            val trimmed = param.trim()
            val colonIdx = trimmed.indexOf(':')
            if (colonIdx < 0) error("Invalid param spec: $trimmed (expected 'name: Type')")
            val name = trimmed.substring(0, colonIdx).trim()
            val typeAndDefault = trimmed.substring(colonIdx + 1).trim()
            ParamSpec(name, typeAndDefault)
        }
    }

    /** Splits on commas outside brackets and strings: `m: Map<String, Int>, n: Int` is two parameters. */
    private fun splitTopLevel(s: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var inString = false
        var start = 0
        for ((i, c) in s.withIndex()) {
            when {
                c == '"' && s.getOrNull(i - 1) != '\\' -> inString = !inString
                inString -> {}
                c in "<([{" -> depth++
                c in ">)]}" && !(c == '>' && s.getOrNull(i - 1) == '-') -> depth--
                c == ',' && depth == 0 -> { parts += s.substring(start, i); start = i + 1 }
            }
        }
        parts += s.substring(start)
        return parts.filter { it.isNotBlank() }
    }

}
