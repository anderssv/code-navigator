package no.f12.codenavigator.navigation.branches

/** What kind of choice a [Branch] is. */
enum class BranchKind {
    /** `if (c)` and `else if (c)` arms. */
    IF,
    ELSE,

    /** A `when` expression; its children are [WHEN_ENTRY] branches. */
    WHEN,
    WHEN_ENTRY,
    TRY,
    CATCH,
    FINALLY,

    /** Right side of `?:`, which runs only when the left side is null. */
    ELVIS,

    /** Selector of `x?.call()`, which runs only when `x` is not null. */
    SAFE_CALL,

    /** Body of `for`, `while` or `do … while`. */
    LOOP,

    /** The lambda of `getOrElse`, `onFailure` and the like: it runs only on one outcome of the call. */
    CONDITIONAL_LAMBDA,
}

enum class ExitKind { RETURN, THROW }

/** What a condition does, from weakest to strongest when several are combined. */
enum class ConditionKind {
    /** Looks at something already decided: `r is Approved`, `x == null`, `user.isAdmin`. */
    READS_ANSWER,

    /** A value whose origin isn't visible here, such as a parameter. */
    UNKNOWN,

    /** Decides for itself: `amount > 100_000`, `type == "PREMIUM"`. */
    WORKS_OUT,
}

/** [answeredBy]: the functions whose result is the answer, so a reader with the call targets can look further. */
data class Condition(val kind: ConditionKind, val answeredBy: List<String> = emptyList())

/** One thing inside a function body, in source order. */
sealed interface BranchItem {
    val line: Int
}

/** Code that runs only under [label] (e.g. `if (user.isAdmin)`, `else`, `catch (e: IOException)`). */
data class Branch(
    val kind: BranchKind,
    val label: String,
    override val line: Int,
    val children: List<BranchItem>,
    /** Null for `try`, loops and `else`. */
    val condition: Condition? = null,
) : BranchItem

private val MAY_LEAVE = setOf(BranchKind.IF, BranchKind.ELSE, BranchKind.WHEN_ENTRY, BranchKind.ELVIS, BranchKind.SAFE_CALL, BranchKind.CATCH)

/** Whether this arm (or an arm of this `when`) leaves the function, so that what follows runs only without it. */
fun Branch.exits(): Boolean = when (kind) {
    BranchKind.WHEN -> children.any { it is Branch && it.exits() }
    in MAY_LEAVE -> when (val last = children.lastOrNull()) {
        is Exit -> true
        is LambdaBody -> last.children.lastOrNull().let { it is Exit && it.kind == ExitKind.RETURN && !it.text.startsWith("return@") }
        else -> false
    }
    else -> false
}

/** A call or property access by simple [name] (`repo.delete(id)` → `delete`, `user.isAdmin` → `isAdmin`, `Foo()` → `Foo`). */
data class CallSite(
    val name: String,
    override val line: Int,
    /** True for a property read or write, which compiles to a getter or setter. */
    val property: Boolean = false,
) : BranchItem

/** The body of a lambda written here. `return@label` inside it leaves only the lambda, so it is a scope of its own. */
data class LambdaBody(override val line: Int, val endLine: Int, val children: List<BranchItem>) : BranchItem

/** These items with lambda bodies replaced by what is in them, for readers that don't care about lambda scopes. */
fun List<BranchItem>.throughLambdas(): List<BranchItem> =
    if (none { it is LambdaBody }) this else flatMap { if (it is LambdaBody) it.children.throughLambdas() else listOf(it) }

data class Exit(
    val kind: ExitKind,
    /** Source text, shortened (e.g. `throw ForbiddenException("…")`). */
    val text: String,
    override val line: Int,
) : BranchItem

/**
 * The branch structure of one Kotlin function, with no compiler types, so it can cross the Gradle worker
 * boundary and be tested on its own.
 */
data class FunctionBranches(
    /** JVM name of the class that holds the function (`com.example.Foo`, `com.example.Foo$Inner`, or `com.example.FileKt` for top-level functions). */
    val className: String,
    val name: String,
    val startLine: Int,
    val endLine: Int,
    val body: List<BranchItem>,
    /** What a function that is one expression does, read as a condition. Null for longer functions. */
    val result: Condition? = null,
)
