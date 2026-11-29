package no.f12.codenavigator.navigation.refactor

import org.jetbrains.kotlin.descriptors.CallableMemberDescriptor
import org.jetbrains.kotlin.descriptors.ClassDescriptor
import org.jetbrains.kotlin.descriptors.ConstructorDescriptor
import org.jetbrains.kotlin.descriptors.FunctionDescriptor
import org.jetbrains.kotlin.descriptors.ValueParameterDescriptor
import org.jetbrains.kotlin.incremental.components.NoLookupLocation
import org.jetbrains.kotlin.descriptors.DeclarationDescriptor
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.resolve.DescriptorUtils
import org.jetbrains.kotlin.resolve.descriptorUtil.fqNameSafe
import java.io.File

/**
 * Renames by what names resolve to, not by how they're spelled: every declaration and every reference (calls with or
 * without a receiver, infix calls, callable references, named arguments) whose target belongs to the member's override
 * family. Same-named members of unrelated classes are left alone.
 */
/** [edits] resolve to the member; [unresolved] are same-named references nothing resolved (e.g. a type missing from the classpath). */
data class MemberEdits(val edits: Map<String, List<TextEdit>>, val unresolved: Map<String, List<TextEdit>>)

internal object ResolvedRename {

    /** Edits per file (canonical path) renaming member [name] of [ownerFqn], or null when the member isn't found. */
    fun memberEdits(resolver: KotlinReferenceResolver, ownerFqn: String, name: String, newName: String): MemberEdits? {
        val declarations = resolver.ktFilesByPath.values.flatMap { it.collectDescendantsOfType<KtCallableDeclaration>() }
            .filter { it.name == name }
        val targets = declarations.mapNotNull { asMember(resolver.descriptorOf(it)) }
            .filter { it.containingDeclaration.fqNameSafe.asString() == ownerFqn }
        if (targets.isEmpty()) return null
        val family = targets.flatMapTo(mutableSetOf()) { roots(it) }
        fun inFamily(d: DeclarationDescriptor?) = asMember(d)?.let { m -> roots(m).any { it in family } } == true

        val edits = mutableMapOf<String, MutableList<TextEdit>>()
        val unresolved = mutableMapOf<String, MutableList<TextEdit>>()
        for ((path, file) in resolver.ktFilesByPath) {
            val key = File(path).canonicalPath
            val out = edits.getOrPut(key) { mutableListOf() }
            for (decl in file.collectDescendantsOfType<KtCallableDeclaration>()) {
                val id = decl.nameIdentifier ?: continue
                if (decl.name == name && inFamily(resolver.descriptorOf(decl))) out += TextEdit(id.textRange.startOffset, id.textLength, newName)
            }
            for (ref in file.collectDescendantsOfType<KtSimpleNameExpression>()) {
                if (ref.getReferencedName() != name) continue
                val id = ref.getReferencedNameElement()
                val edit = TextEdit(id.textRange.startOffset, id.textLength, newName)
                val target = resolver.targetOf(ref)
                when {
                    target == null -> unresolved.getOrPut(key) { mutableListOf() } += edit
                    inFamily(target) -> out += edit
                }
            }
        }
        return MemberEdits(edits.filterValues { it.isNotEmpty() }, unresolved)
    }

    /**
     * The member [d] stands for: itself, or for a parameter of a constructor or a data class's `copy` the property of
     * that name (so `Person(name = …)`, `copy(name = …)` and `class Person(val name: …)` follow the property).
     */
    private fun asMember(d: DeclarationDescriptor?): CallableMemberDescriptor? = when (d) {
        is ValueParameterDescriptor -> {
            val owner = d.containingDeclaration
            val cls = when {
                owner is ConstructorDescriptor -> owner.constructedClass
                owner is FunctionDescriptor && owner.name.asString() == "copy" -> owner.containingDeclaration as? ClassDescriptor
                else -> null
            }
            cls?.unsubstitutedMemberScope?.getContributedVariables(d.name, NoLookupLocation.FROM_IDE)?.firstOrNull()
        }
        is CallableMemberDescriptor -> d
        else -> null
    }

    /**
     * Turns [resolved] into file changes under [sourceRoots]: the resolved edits everywhere, and the unresolved
     * same-named references only in files the bytecode says use the member ([callSiteFiles], relative paths), each
     * such file named in a warning. Writes unless [preview].
     */
    fun apply(sourceRoots: List<File>, resolved: MemberEdits, callSiteFiles: Set<String>, preview: Boolean): Pair<List<RenameChange>, List<String>> {
        val changes = mutableListOf<RenameChange>()
        val byNameOnly = mutableListOf<String>()
        for (root in sourceRoots) {
            for (file in root.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
                val key = file.canonicalPath
                val relative = file.toRelativeString(root)
                val isCallSite = callSiteFiles.any { relative.endsWith(it) || it.endsWith(relative) }
                val guessed = if (isCallSite) resolved.unresolved[key].orEmpty() else emptyList()
                val edits = resolved.edits[key].orEmpty() + guessed
                if (edits.isEmpty()) continue
                if (guessed.isNotEmpty()) byNameOnly += "${file.name} (${guessed.size})"
                val content = file.readText()
                changes += RenameChange(file.absolutePath, content, applyEdits(content, edits))
            }
        }
        if (!preview) changes.forEach { SourceWriter.write(it.filePath, it.after) }
        return changes to byNameOnlyWarning(byNameOnly)
    }

    fun byNameOnlyWarning(files: List<String>): List<String> = if (files.isEmpty()) emptyList() else listOf(
        "Renamed by name only, the type couldn't be resolved: ${files.joinToString(", ")}. The compiled code uses the " +
            "member there; check those lines.",
    )

    /** The declarations a member ultimately overrides (itself when it overrides nothing), as stable keys. */
    private fun roots(d: CallableMemberDescriptor): Set<String> {
        val all = DescriptorUtils.getAllOverriddenDescriptors(d.original) + d.original
        return all.filter { it.overriddenDescriptors.isEmpty() }.mapTo(mutableSetOf()) { key(it) }
    }

    private fun key(d: CallableMemberDescriptor): String =
        d.fqNameSafe.asString() + d.valueParameters.joinToString(",", "(", ")") { it.type.toString() } +
            (d.extensionReceiverParameter?.type?.toString() ?: "")
}
