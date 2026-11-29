package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.parseJsonObject

import no.f12.codenavigator.formatting.escapeJson

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.relations.callgraph.UsageKind
import no.f12.codenavigator.navigation.relations.callgraph.UsageScanner
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.relations.callgraph.UsageSite
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import java.io.File

data class SafeDeleteResult(
    val deleted: Boolean,
    val changes: List<RenameChange> = emptyList(),
    val usages: List<UsageSite> = emptyList(),
    val reason: String? = null,
) {
    fun toJson(): String {
        val deletedJson = "\"deleted\":$deleted"
        val changesJson = "\"changes\":${changesToJson(changes)}"
        val reasonJson = reason?.let { ""","reason":"${escapeJson(it)}"""" } ?: ""
        val usagesJson = if (usages.isNotEmpty()) {
            val items = usages.joinToString(",", "[", "]") { u ->
                """{"callerClass":"${escapeJson(u.callerClass.toString())}","callerMethod":"${escapeJson(u.callerMethod)}","sourceFile":"${escapeJson(u.sourceFile)}"}"""
            }
            ""","usages":$items"""
        } else ""
        return """{$deletedJson,$changesJson$reasonJson$usagesJson}"""
    }

    companion object {
        fun fromJson(json: String): SafeDeleteResult {
            val obj = parseJsonObject(json)
            val deleted = obj["deleted"] as Boolean
            val changes = changesFromJson(obj)
            val reason = obj["reason"] as? String
            @Suppress("UNCHECKED_CAST")
            val usages = (obj["usages"] as? List<Map<String, Any?>>).orEmpty().map { u ->
                UsageSite(
                    callerClass = ClassName(u["callerClass"] as String),
                    callerMethod = u["callerMethod"] as String,
                    sourceFile = u["sourceFile"] as String,
                    targetOwner = ClassName(""),
                    targetName = "",
                    targetDescriptor = "",
                    kind = UsageKind.METHOD_CALL,
                    sourceSet = null,
                )
            }
            return SafeDeleteResult(deleted = deleted, changes = changes, reason = reason, usages = usages)
        }
    }
}

object SafeDeleteRewriter {

    fun delete(
        sourceRoots: List<File>,
        classDirectories: List<File>,
        className: String,
        methodName: String? = null,
        preview: Boolean = false,
    ): SafeDeleteResult {
        val location = DeclarationFinder.locate(sourceRoots, className)
        if (!location.found) return SafeDeleteResult(deleted = false, reason = "Declaration not found: $className")

        // Usages come from compiled classes: without them every method looks unused.
        if (classDirectories.none { dir -> dir.exists() && dir.walkTopDown().any { it.isFile && it.extension == "class" } }) {
            return SafeDeleteResult(
                deleted = false,
                reason = "Cannot delete: no compiled classes to check usages against (${classDirectories.joinToString()}). Compile first.",
            )
        }
        if (methodName != null) {
            methodRefusal(classDirectories, className, methodName)?.let { return it }
        }

        // Check for usages via bytecode scanning
        val scanResult = if (methodName != null) {
            UsageScanner.scan(classDirectories, ownerClass = className, method = methodName)
        } else {
            UsageScanner.scan(classDirectories, type = className)
        }
        val usages = scanResult.data

        // Filter out self-references (usages from within the target class itself)
        val externalUsages = usages.filter { it.callerClass.toString() != className }

        if (externalUsages.isNotEmpty()) {
            return SafeDeleteResult(
                deleted = false,
                usages = externalUsages,
                reason = "Cannot delete: ${externalUsages.size} usage(s) found",
            )
        }

        // Find and delete the declaration via PSI
        return deleteDeclaration(location.declarationFile!!, className, methodName, preview)
    }

    /**
     * Why deleting [methodName] isn't safe, or null when nothing found speaks against it. Callers come from the call
     * graph, which resolves calls made through subclasses and supertypes and includes inline calls; another method of
     * the same class calling it counts too. An override, or a method a subclass overrides, is refused outright.
     */
    private fun methodRefusal(classDirectories: List<File>, className: String, methodName: String): SafeDeleteResult? {
        val graph = CallGraphBuilder.build(classDirectories).data
        val cls = ClassName(className)
        graph.allSupertypesOf(cls).firstOrNull { methodName in graph.declaredMethodsOf(it) }?.let { overridden ->
            return SafeDeleteResult(deleted = false, reason = "Cannot delete: $className.$methodName overrides $overridden.$methodName")
        }
        graph.projectClasses().filter { cls in graph.allSupertypesOf(it) && methodName in graph.declaredMethodsOf(it) }.sortedBy { it.toString() }
            .firstOrNull()?.let { sub ->
                return SafeDeleteResult(deleted = false, reason = "Cannot delete: $sub overrides $className.$methodName")
            }
        val target = MethodRef(cls, methodName)
        val callers = graph.callersOf(cls, methodName).filter { it != target }
        if (callers.isEmpty()) return null
        val usages = callers.sortedBy { it.qualifiedName }.map { caller ->
            UsageSite(caller.className, caller.methodName, graph.sourceFileOf(caller.className), cls, methodName, "", UsageKind.METHOD_CALL, graph.sourceSetOf(caller.className))
        }
        return SafeDeleteResult(deleted = false, usages = usages, reason = "Cannot delete: ${usages.size} usage(s) found")
    }

    private fun deleteDeclaration(
        declarationFile: File,
        className: String,
        methodName: String?,
        preview: Boolean,
    ): SafeDeleteResult {
        return withKotlinPsiFactory("safe-delete-target") { psiFactory ->
            val content = declarationFile.readText()
            val ktFile = psiFactory.createFile(declarationFile.name, content)
            val filePackage = ktFile.packageFqName.asString()

            if (methodName != null) {
                deleteMethod(ktFile, content, declarationFile, filePackage, className, methodName, preview)
                    ?: SafeDeleteResult(deleted = false, reason = "Method not found: $className.$methodName")
            } else {
                deleteClass(ktFile, content, declarationFile, filePackage, className, preview)
                    ?: SafeDeleteResult(deleted = false, reason = "Class not found in declaration file: $className")
            }
        }
    }

    private fun deleteClass(
        ktFile: KtFile,
        content: String,
        file: File,
        filePackage: String,
        className: String,
        preview: Boolean,
    ): SafeDeleteResult? {
        val classDecl = ktFile.collectDescendantsOfType<KtClassOrObject>()
            .firstOrNull { matchesFqn(buildClassFqn(filePackage, it), className) } ?: return null

        val startOffset = classDecl.textRange.startOffset
        val endOffset = classDecl.textRange.endOffset

        // Remove the class declaration and any trailing whitespace/newlines
        val before = content.substring(0, startOffset)
        val after = content.substring(endOffset)
        val result = (before.trimEnd('\n', ' ') + "\n" + after.trimStart('\n')).trim() + "\n"

        if (!preview) {
            SourceWriter.write(file.path, result)
        }

        return SafeDeleteResult(
            deleted = true,
            changes = listOf(RenameChange(file.absolutePath, content, result)),
        )
    }

    private fun deleteMethod(
        ktFile: KtFile,
        content: String,
        file: File,
        filePackage: String,
        className: String,
        methodName: String,
        preview: Boolean,
    ): SafeDeleteResult? {
        val classDecl = ktFile.collectDescendantsOfType<KtClassOrObject>()
            .firstOrNull { matchesFqn(buildClassFqn(filePackage, it), className) } ?: return null

        val named = classDecl.declarations.filterIsInstance<KtNamedFunction>().filter { it.name == methodName }
        if (named.size > 1) {
            return SafeDeleteResult(deleted = false, reason = "Cannot delete: $className has ${named.size} overloads named $methodName; delete the one you mean by hand")
        }
        val method = named.firstOrNull() ?: return null

        val startOffset = method.textRange.startOffset
        val endOffset = method.textRange.endOffset

        // Remove the method and surrounding whitespace
        val before = content.substring(0, startOffset)
        val after = content.substring(endOffset)
        val result = before.trimEnd(' ') + after.trimStart('\n')

        if (!preview) {
            SourceWriter.write(file.path, result)
        }

        return SafeDeleteResult(
            deleted = true,
            changes = listOf(RenameChange(file.absolutePath, content, result)),
        )
    }
}
