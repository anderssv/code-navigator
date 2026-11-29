package no.f12.codenavigator.navigation.refactor

import org.jetbrains.kotlin.descriptors.CallableMemberDescriptor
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
        val targets = declarations.mapNotNull { resolver.descriptorOf(it) as? CallableMemberDescriptor }
            .filter { it.containingDeclaration.fqNameSafe.asString() == ownerFqn }
        if (targets.isEmpty()) return null
        val family = targets.flatMapTo(mutableSetOf()) { roots(it) }
        fun inFamily(d: DeclarationDescriptor?) = d is CallableMemberDescriptor && roots(d).any { it in family }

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

    /** The declarations a member ultimately overrides (itself when it overrides nothing), as stable keys. */
    private fun roots(d: CallableMemberDescriptor): Set<String> {
        val all = DescriptorUtils.getAllOverriddenDescriptors(d.original) + d.original
        return all.filter { it.overriddenDescriptors.isEmpty() }.mapTo(mutableSetOf()) { key(it) }
    }

    private fun key(d: CallableMemberDescriptor): String =
        d.fqNameSafe.asString() + d.valueParameters.joinToString(",", "(", ")") { it.type.toString() } +
            (d.extensionReceiverParameter?.type?.toString() ?: "")
}
