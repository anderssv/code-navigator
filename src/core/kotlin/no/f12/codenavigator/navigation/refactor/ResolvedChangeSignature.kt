package no.f12.codenavigator.navigation.refactor

import org.jetbrains.kotlin.descriptors.CallableMemberDescriptor
import org.jetbrains.kotlin.descriptors.FunctionDescriptor
import org.jetbrains.kotlin.descriptors.ValueParameterDescriptor
import org.jetbrains.kotlin.psi.KtCallElement
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtLambdaArgument
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.resolve.calls.model.ExpressionValueArgument
import org.jetbrains.kotlin.resolve.calls.model.VarargValueArgument
import org.jetbrains.kotlin.resolve.descriptorUtil.fqNameSafe
import java.io.File

/**
 * change-signature by resolution: the function and every override get the new parameter list (overrides without
 * default values), and every call that resolves to one of them is rebuilt from how its arguments were bound to
 * parameters, so positional, named, mixed and trailing-lambda calls keep their arguments. Refuses what it can't do
 * safely instead of guessing.
 */
internal object ResolvedChangeSignature {

    sealed interface Outcome
    data class Edits(val byFile: Map<String, List<TextEdit>>) : Outcome
    data class Refused(val reason: String) : Outcome

    fun change(resolver: KotlinReferenceResolver, ownerFqn: String, name: String, newParams: List<ParamSpec>, defaults: Map<String, String>): Outcome {
        val functions = resolver.ktFilesByPath.values.flatMap { it.collectDescendantsOfType<KtNamedFunction>() }
            .filter { it.name == name }
            .mapNotNull { fn -> (resolver.descriptorOf(fn) as? FunctionDescriptor)?.let { fn to it } }
        val own = functions.filter { (_, d) -> d.containingDeclaration.fqNameSafe.asString() == ownerFqn }
        if (own.isEmpty()) return Refused("Method not found: $ownerFqn.$name")
        if (own.size > 1) {
            return Refused("$ownerFqn has ${own.size} overloads named $name; change-signature can't tell which one is meant. Change it by hand.")
        }
        val target = own.single().second
        val oldNames = target.valueParameters.map { it.name.asString() }
        val newNames = newParams.map { it.name }
        for (added in newParams.filter { it.name !in oldNames }) {
            if (!added.hasDefault() && added.name !in defaults) {
                return Refused("No default for the new parameter '${added.name}': declare a default in the parameter list (${added.name}: ${added.typeAndDefault} = …) or give the value calls should pass with defaults (${added.name}=…).")
            }
        }

        val family = ResolvedRename.familyOf(target)
        val familyDecls = functions.filter { (_, d) -> ResolvedRename.familyOf(d).any { it in family } }
        val removed = oldNames - newNames.toSet()
        for ((fn, d) in familyDecls) {
            val used = fn.collectDescendantsOfType<KtSimpleNameExpression>().mapNotNull { resolver.targetOf(it) as? ValueParameterDescriptor }
                .filter { it.containingDeclaration == d && it.name.asString() in removed }
            if (used.isNotEmpty()) {
                return Refused("'${used.first().name}' is removed but still used in ${d.containingDeclaration.fqNameSafe}.$name; change the body first.")
            }
        }

        val edits = mutableMapOf<String, MutableList<TextEdit>>()
        fun out(path: String) = edits.getOrPut(File(path).canonicalPath) { mutableListOf() }
        val pathOf = resolver.ktFilesByPath.entries.associate { (path, file) -> file to path }
        for ((fn, d) in familyDecls) {
            val list = fn.valueParameterList ?: continue
            val keepDefaults = d.overriddenDescriptors.isEmpty()
            val text = newParams.joinToString(", ") { "${it.name}: ${if (keepDefaults) it.typeAndDefault else it.typeOnly()}" }
            out(pathOf.getValue(fn.containingKtFile)) += TextEdit(list.textRange.startOffset + 1, list.textLength - 2, text)
        }

        for ((file, path) in pathOf) {
            for (ref in file.collectDescendantsOfType<KtCallableReferenceExpression>()) {
                val d = resolver.targetOf(ref.callableReference) as? CallableMemberDescriptor ?: continue
                if (ResolvedRename.familyOf(d).any { it in family }) {
                    return Refused("$ownerFqn.$name is used as a function reference in ${File(path).name} (${ref.text}); change-signature can't rewrite that. Change it by hand.")
                }
            }
            val calls = file.collectDescendantsOfType<KtCallExpression>().filter { call ->
                val d = resolver.resolvedCall(call)?.resultingDescriptor?.original as? CallableMemberDescriptor
                d != null && ResolvedRename.familyOf(d).any { it in family }
            }
            if (calls.any { outer -> calls.any { it !== outer && outer.textRange.contains(it.textRange) } }) {
                return Refused("A call to $ownerFqn.$name is nested in another one's arguments in ${File(path).name}; change-signature can't rewrite both. Change it by hand.")
            }
            for (call in calls) out(path) += rebuild(call, resolver, newParams, oldNames, defaults) ?: continue
        }
        return Edits(edits.filterValues { it.isNotEmpty() })
    }

    /** The call's arguments in the new order: each kept argument as written, named where it was or must be. */
    private fun rebuild(call: KtCallExpression, resolver: KotlinReferenceResolver, newParams: List<ParamSpec>, oldNames: List<String>, defaults: Map<String, String>): TextEdit? {
        val resolved = resolver.resolvedCall(call) ?: return null
        data class Arg(val text: String, val named: Boolean, val lambda: Boolean)
        val bound = mutableMapOf<String, Arg>()
        for ((param, value) in resolved.valueArguments) {
            val args = when (value) {
                is ExpressionValueArgument -> listOfNotNull(value.valueArgument)
                is VarargValueArgument -> value.arguments
                else -> emptyList()
            }
            if (args.isEmpty()) continue
            val text = args.joinToString(", ") { (if (it.getSpreadElement() != null) "*" else "") + (it.getArgumentExpression()?.text ?: "") }
            bound[param.name.asString()] = Arg(text, args.any { it.getArgumentName() != null }, args.singleOrNull() is KtLambdaArgument)
        }
        val parts = mutableListOf<String>()
        var trailing: String? = null
        var positional = true
        for ((i, p) in newParams.withIndex()) {
            val arg = bound[p.name]
                ?: if (p.name !in oldNames) defaults[p.name]?.let { Arg(it, named = false, lambda = false) } else null
            if (arg == null) { positional = false; continue }
            if (arg.lambda && i == newParams.lastIndex) { trailing = arg.text; continue }
            parts += if (arg.named || !positional) "${p.name} = ${arg.text}" else arg.text
        }
        val list = call.valueArgumentList
        val lambdas = call.lambdaArguments
        val start = list?.textRange?.startOffset ?: lambdas.first().textRange.startOffset
        val end = (listOfNotNull(list?.textRange?.endOffset) + lambdas.map { it.textRange.endOffset }).max()
        val text = when {
            trailing != null && parts.isEmpty() && list == null -> trailing
            trailing != null -> "(${parts.joinToString(", ")}) $trailing"
            else -> "(${parts.joinToString(", ")})"
        }
        return TextEdit(start, end - start, text)
    }

    private fun ParamSpec.hasDefault() = topLevelEquals(typeAndDefault) >= 0
    private fun ParamSpec.typeOnly() = topLevelEquals(typeAndDefault).let { if (it < 0) typeAndDefault else typeAndDefault.substring(0, it).trim() }

    private fun topLevelEquals(s: String): Int {
        var depth = 0
        for ((i, c) in s.withIndex()) {
            when (c) {
                '<', '(', '[', '{' -> depth++
                '>', ')', ']', '}' -> depth--
                '=' -> if (depth == 0 && s.getOrNull(i + 1) != '>' && s.getOrNull(i - 1) != '-') return i
            }
        }
        return -1
    }
}
