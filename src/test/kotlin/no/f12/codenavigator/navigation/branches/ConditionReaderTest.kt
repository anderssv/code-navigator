package no.f12.codenavigator.navigation.branches

import no.f12.codenavigator.navigation.branches.ConditionKind.READS_ANSWER
import no.f12.codenavigator.navigation.branches.ConditionKind.UNKNOWN
import no.f12.codenavigator.navigation.branches.ConditionKind.WORKS_OUT
import kotlin.test.Test
import kotlin.test.assertEquals

/** Whether a condition reads an answer somebody else gave, or works something out itself. Syntax only. */
class ConditionReaderTest {

    private fun kindsOf(body: String): List<ConditionKind?> {
        val function = BranchScanner.scanSource("A.kt", "fun f(p: Boolean) {\n$body\n}").single()
        return function.body.throughLambdas().filterIsInstance<Branch>().map { it.condition?.kind }
    }

    private fun assertIf(expected: ConditionKind, vararg conditions: String) =
        assertEquals(conditions.associateWith { expected }, conditions.associateWith { kindsOf("if ($it) a()").single() })

    @Test
    fun `type, null, enum and boolean answers are read`() = assertIf(
        READS_ANSWER,
        "r is Approved", "r !is Approved", "r == null", "null != r", "r == Status.OPEN", "r == Review", "r === Result.Review",
        "r.ok == true", "service.isLatest(x)", "!service.isLatest(x)", "user.isAdmin", "(r is A)", "r != null && r.ok", "list.isEmpty()",
    )

    @Test
    fun `comparisons, ranges, raw values and arithmetic are worked out`() = assertIf(
        WORKS_OUT,
        "amount > 100_000", "a.total <= b.limit", "age in 13..17", "x !in blocked", "count == 0", "type == \"PREMIUM\"", "a.id == b.ownerId",
        "r != null && r.amount > 5", "!(amount > 5)", "name.startsWith(\"X\")", "lines.any { it.amount > 5 }",
    )

    @Test
    fun `a plain name that can't be traced, or a bare constant, is unknown`() = assertIf(UNKNOWN, "p", "!p", "code == LIMIT", "p && r is A")

    @Test
    fun `a local value is traced to what it was set to`() {
        assertEquals(listOf<ConditionKind?>(WORKS_OUT), kindsOf("val big = amount > 5\n if (big) a()"))
        assertEquals(listOf<ConditionKind?>(READS_ANSWER), kindsOf("val ok = service.check()\n if (!ok) a()"))
        assertEquals(listOf<ConditionKind?>(UNKNOWN), kindsOf("var big = amount > 5\n if (big) a()"))
        assertEquals(listOf<ConditionKind?>(UNKNOWN), kindsOf("val a = a\n if (a) a()"))
    }

    @Test
    fun `when takes the strongest of its entries`() {
        assertEquals(listOf<ConditionKind?>(READS_ANSWER), kindsOf("when (r) { is A -> a()\n Status.OPEN, null -> b()\n else -> c() }"))
        assertEquals(listOf<ConditionKind?>(WORKS_OUT), kindsOf("when (r) { in 1..5 -> a()\n else -> c() }"))
        assertEquals(listOf<ConditionKind?>(WORKS_OUT), kindsOf("when (type) { \"A\" -> a()\n else -> c() }"))
        assertEquals(listOf<ConditionKind?>(WORKS_OUT), kindsOf("when { r is A -> a()\n amount > 5 -> b() }"))
    }

    @Test
    fun `null handling reads an answer unless the value was filtered by a rule`() {
        assertEquals(listOf<ConditionKind?>(READS_ANSWER), kindsOf("val x = load() ?: return"))
        assertEquals(listOf<ConditionKind?>(WORKS_OUT), kindsOf("val x = amount.takeIf { it > 5 } ?: return"))
        assertEquals(listOf<ConditionKind?>(READS_ANSWER), kindsOf("x?.save()"))
    }

    @Test
    fun `loops and try have no condition of their own`() = assertEquals(listOf(null, null), kindsOf("for (x in xs) a()\n try { a() } finally { }").take(2))

    @Test
    fun `the functions that gave the answer are named, and a function's own result is classified`() {
        val functions = BranchScanner.scanSource(
            "A.kt",
            "fun f(a: Int) { if (isBig(a)) go() }\nfun isBig(a: Int) = a > 5\nfun asks(a: Int): Boolean { return svc.ok(a) }\nfun long(a: Int): Int { go(); if (a > 1) return 1; return 2 }",
        ).associateBy { it.name }

        assertEquals(Condition(READS_ANSWER, listOf("isBig")), functions.getValue("f").body.filterIsInstance<Branch>().single().condition)
        assertEquals(WORKS_OUT, functions.getValue("isBig").result?.kind)
        assertEquals(READS_ANSWER, functions.getValue("asks").result?.kind)
        assertEquals(null, functions.getValue("long").result)
    }

    @Test
    fun `conditions and results survive the trip out of the worker`() {
        val functions = BranchScanner.scanSource("A.kt", "fun f(a: Int) { if (isBig(a) && b(a)) go() else stop() }\nfun isBig(a: Int) = a > 5")

        assertEquals(functions, BranchCodec.decode(BranchCodec.encode(functions)))
    }
}
