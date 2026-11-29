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
     * Edits renaming parameter [paramName] of [functionName] (`<init>` for constructors) in [ownerFqn]: the parameter in
     * the function and every override, its uses in their bodies (and initializers and `init` blocks for a constructor),
     * and named arguments in calls to any of them. Null when the parameter isn't found, or when it's a constructor
     * `val`/`var` (a property: rename-property's job).
     */
    fun parameterEdits(resolver: KotlinReferenceResolver, ownerFqn: String, functionName: String, paramName: String, newName: String): MemberEdits? {
        val isConstructor = functionName == "<init>" || functionName == "<constructor>"
        val params = resolver.ktFilesByPath.values.flatMap { it.collectDescendantsOfType<org.jetbrains.kotlin.psi.KtParameter>() }
            .filter { it.name == paramName }
        val targets = params.mapNotNull { p ->
            val vp = resolver.descriptorOf(p) as? ValueParameterDescriptor ?: return@mapNotNull null
            val fn = vp.containingDeclaration as? CallableMemberDescriptor ?: return@mapNotNull null
            val owner = fn.containingDeclaration.fqNameSafe.asString()
            val matches = if (isConstructor) fn is ConstructorDescriptor && owner == ownerFqn else fn !is ConstructorDescriptor && fn.name.asString() == functionName && owner == ownerFqn
            if (matches) p to vp else null
        }
        if (targets.isEmpty()) return null
        if (isConstructor && targets.any { it.first.hasValOrVar() }) return null
        val index = targets.first().second.index
        val family = targets.flatMapTo(mutableSetOf()) { (_, vp) -> functionKeys(vp.containingDeclaration as CallableMemberDescriptor) }
        fun matches(d: DeclarationDescriptor?): Boolean {
            val vp = d as? ValueParameterDescriptor ?: return false
            val fn = vp.containingDeclaration as? CallableMemberDescriptor ?: return false
            return vp.index == index && vp.name.asString() == paramName && functionKeys(fn).any { it in family }
        }

        val edits = mutableMapOf<String, MutableList<TextEdit>>()
        val unresolved = mutableMapOf<String, MutableList<TextEdit>>()
        for ((path, file) in resolver.ktFilesByPath) {
            val key = File(path).canonicalPath
            val out = edits.getOrPut(key) { mutableListOf() }
            for (p in file.collectDescendantsOfType<org.jetbrains.kotlin.psi.KtParameter>()) {
                val id = p.nameIdentifier ?: continue
                if (p.name == paramName && matches(resolver.descriptorOf(p))) out += TextEdit(id.textRange.startOffset, id.textLength, newName)
            }
            for (ref in file.collectDescendantsOfType<KtSimpleNameExpression>()) {
                if (ref.getReferencedName() != paramName) continue
                val id = ref.getReferencedNameElement()
                val edit = TextEdit(id.textRange.startOffset, id.textLength, newName)
                val target = resolver.targetOf(ref)
                when {
                    target == null && ref.parent is org.jetbrains.kotlin.psi.KtValueArgumentName -> unresolved.getOrPut(key) { mutableListOf() } += edit
                    matches(target) -> out += edit
                }
            }
        }
        return MemberEdits(edits.filterValues { it.isNotEmpty() }, unresolved)
    }

    /** A member's override family: the declarations it ultimately overrides, as keys comparable across members. */
    fun familyOf(d: CallableMemberDescriptor): Set<String> = roots(d)

    /** A function's override family (its roots), or for a constructor the constructor itself. */
    private fun functionKeys(fn: CallableMemberDescriptor): Set<String> =
        if (fn is ConstructorDescriptor) setOf("<init>:" + key(fn.original)) else roots(fn)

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
