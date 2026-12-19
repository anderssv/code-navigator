package no.f12.codenavigator.navigation.branches

import no.f12.codenavigator.navigation.branches.ConditionKind.READS_ANSWER
import no.f12.codenavigator.navigation.branches.ConditionKind.UNKNOWN
import no.f12.codenavigator.navigation.branches.ConditionKind.WORKS_OUT
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtIsExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtReturnExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtWhenConditionIsPattern
import org.jetbrains.kotlin.psi.KtWhenConditionWithExpression
import org.jetbrains.kotlin.psi.KtWhenExpression

/** Reads what the conditions in [function] do, from their shape alone. Without types, a doubtful one is [UNKNOWN]. */
internal class ConditionReader(private val function: KtNamedFunction) {

    private val locals: Map<String?, List<KtProperty>> by lazy {
        PsiTreeUtil.collectElementsOfType(function, KtProperty::class.java).groupBy { it.name }
    }

    fun read(expression: KtExpression?): Condition = read(expression, emptySet())

    fun nullCheck(value: KtExpression?): Condition {
        val traced = read(value, emptySet())
        return if (traced.kind == WORKS_OUT) traced else Condition(READS_ANSWER, traced.answeredBy)
    }

    fun whenEntries(expression: KtWhenExpression): Condition {
        val subject = expression.subjectVariable?.initializer ?: expression.subjectExpression
        val entries = expression.entries.flatMap { it.conditions.toList() }.map { condition ->
            when (condition) {
                is KtWhenConditionIsPattern -> READS
                is KtWhenConditionWithExpression ->
                    if (subject == null) read(condition.expression) else equality(subject, condition.expression, emptySet())
                else -> WORKS
            }
        }
        val strongest = strongest(entries)
        return if (subject == null) strongest else strongest.copy(answeredBy = (strongest.answeredBy + read(subject).answeredBy).distinct())
    }

    /** What a function that is a single expression answers with. */
    fun result(): Condition? {
        val body = function.bodyExpression
        val expression = if (body is KtBlockExpression) (body.statements.singleOrNull() as? KtReturnExpression)?.returnedExpression else body
        return expression?.let { read(it) }
    }

    private fun read(expression: KtExpression?, tracing: Set<KtProperty>): Condition = when (expression) {
        is KtParenthesizedExpression -> read(expression.expression, tracing)
        is KtPrefixExpression -> read(expression.baseExpression, tracing)
        is KtIsExpression -> READS
        is KtBinaryExpression -> binary(expression, tracing)
        is KtQualifiedExpression -> when (val selector = expression.selectorExpression) {
            is KtCallExpression -> call(selector, tracing).let { if (filtered(expression.receiverExpression, tracing)) WORKS else it }
            else -> READS
        }
        is KtCallExpression -> call(expression, tracing)
        is KtNameReferenceExpression -> local(expression, tracing)
        else -> DOUBTFUL
    }

    private fun binary(expression: KtBinaryExpression, tracing: Set<KtProperty>): Condition = when (expression.operationToken) {
        KtTokens.ANDAND, KtTokens.OROR -> strongest(listOf(read(expression.left, tracing), read(expression.right, tracing)))
        KtTokens.ELVIS -> read(expression.left, tracing)
        in EQUALITY -> equality(expression.left, expression.right, tracing)
        else -> WORKS
    }

    private fun equality(left: KtExpression?, right: KtExpression?, tracing: Set<KtProperty>): Condition {
        val (value, other) = if (isFixed(left) && !isFixed(right)) right to left else left to right
        return when {
            other?.node?.elementType == KtNodeTypes.NULL -> if (read(value, tracing).kind == WORKS_OUT) WORKS else READS.copy(answeredBy = read(value, tracing).answeredBy)
            other?.node?.elementType == KtNodeTypes.BOOLEAN_CONSTANT -> read(value, tracing)
            isFixed(other) -> WORKS
            else -> when (typeLikeName(other) ?: typeLikeName(value)) {
                null -> WORKS
                true -> READS
                false -> DOUBTFUL
            }
        }
    }

    private fun isFixed(expression: KtExpression?) = expression is KtConstantExpression || expression is KtStringTemplateExpression

    /** True for `Status.OPEN` and `Review`, false for a bare `LIMIT` (an enum entry or a constant?), null for anything else. */
    private fun typeLikeName(expression: KtExpression?): Boolean? = when (expression) {
        is KtQualifiedExpression -> {
            val owner = expression.receiverExpression.text.substringAfterLast('.')
            val name = (expression.selectorExpression as? KtNameReferenceExpression)?.getReferencedName()
            true.takeIf { name != null && name.first().isUpperCase() && owner.first().isUpperCase() }
        }
        is KtNameReferenceExpression -> expression.getReferencedName().let { name ->
            if (!name.first().isUpperCase()) null else name.any { it.isLowerCase() }
        }
        else -> null
    }

    private fun call(call: KtCallExpression, tracing: Set<KtProperty>): Condition {
        val name = (call.calleeExpression as? KtNameReferenceExpression)?.getReferencedName() ?: return DOUBTFUL
        return if (name in RAW_TESTS || hasRule(call, tracing)) WORKS else Condition(READS_ANSWER, listOf(name))
    }

    private fun hasRule(call: KtCallExpression, tracing: Set<KtProperty>): Boolean =
        call.valueArguments.mapNotNull { it.getArgumentExpression() as? KtLambdaExpression }
            .any { read(it.bodyExpression?.statements?.lastOrNull(), tracing).kind == WORKS_OUT }

    private fun filtered(receiver: KtExpression, tracing: Set<KtProperty>): Boolean = when (receiver) {
        is KtQualifiedExpression -> (receiver.selectorExpression as? KtCallExpression)?.let { hasRule(it, tracing) } == true || filtered(receiver.receiverExpression, tracing)
        is KtCallExpression -> hasRule(receiver, tracing)
        else -> false
    }

    private fun local(name: KtNameReferenceExpression, tracing: Set<KtProperty>): Condition {
        val property = locals[name.getReferencedName()]?.singleOrNull()
        return if (property == null || property.isVar || property in tracing) DOUBTFUL else read(property.initializer, tracing + property)
    }

    private companion object {
        val READS = Condition(READS_ANSWER)
        val WORKS = Condition(WORKS_OUT)
        val DOUBTFUL = Condition(UNKNOWN)
        val EQUALITY = setOf(KtTokens.EQEQ, KtTokens.EXCLEQ, KtTokens.EQEQEQ, KtTokens.EXCLEQEQEQ)

        /** Library tests on a raw value: the caller gives the value its meaning. */
        val RAW_TESTS = setOf("startsWith", "endsWith", "contains", "containsKey", "matches", "equals", "compareTo", "isBefore", "isAfter")

        fun strongest(conditions: List<Condition>): Condition =
            if (conditions.isEmpty()) DOUBTFUL else Condition(conditions.maxOf { it.kind }, conditions.flatMap { it.answeredBy }.distinct())
    }
}
