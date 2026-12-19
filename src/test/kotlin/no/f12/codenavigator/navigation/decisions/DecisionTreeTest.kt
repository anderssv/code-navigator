package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.effects.OrderedCalls
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** One entry point's branches and ring crossings. Rings are given by hand: Controller/Web* outside, Service/Orders/Repo inside. */
class DecisionTreeTest {

    @TempDir lateinit var dir: File

    private val shared = """
        package p
        sealed interface Result { data class Approved(val id: Int) : Result; data object Review : Result }
        interface Repo { fun save(amount: Int) }
        class JdbcRepo : Repo { override fun save(amount: Int) { if (amount > 1) println(amount) } }
        class Service(private val repo: Repo) {
            fun approve(amount: Int) { repo.save(amount) }
            fun review(amount: Int) {}
            fun submit(amount: Int): Result {
                if (amount > 100_000) return Result.Review
                repo.save(amount)
                return Result.Approved(amount)
            }
            fun again(n: Int) { if (n > 0) again(n - 1) }
        }
        fun interface Handler { fun handle(amount: Int) }
        class WebHelper(private val service: Service) {
            fun parse(s: String): Int = if (s.isEmpty()) 0 else s.length
            fun viaHelper(amount: Int) { service.approve(amount) }
        }
        fun <T> post(block: () -> T) { block() }
    """.trimIndent()

    private val rings = Rings(
        ringOf = listOf("Controller", "WebHelper", "WebHelper2", "JdbcThing", "Transport", "JdbcRepo", "AKt", "Circle").associate { ClassName("p.$it") to 2 } +
            listOf("Repo", "Service", "Handler", "Other", "Core", "Waiter").associate { ClassName("p.$it") to 1 } +
            listOf("Result", "Result\$Approved", "Result\$Review").associate { ClassName("p.$it") to 0 },
        ports = setOf(ClassName("p.Repo")),
    )

    private fun nodes(body: String, root: String = "Controller.handle", maxDepth: Int = 10, extra: String = ""): List<DecisionNode> {
        val controller = "class Controller(private val service: Service, private val helper: WebHelper, private val handler: Handler) {\n$body\n}"
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to shared + "\n" + controller + "\n" + extra))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val builder = DecisionTreeBuilder(
            graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), BranchScanner.scan(listOf(File(dir, "src/A.kt"))), rings, maxDepth,
        )
        return builder.tree(MethodRef(ClassName("p." + root.substringBefore('.')), root.substringAfter('.')))
    }

    private fun tree(body: String, root: String = "Controller.handle", maxDepth: Int = 10, extra: String = ""): String =
        DecisionsFormatter.lines(nodes(body, root, maxDepth, extra)).joinToString("\n") { it.replace(Regex("""  ← .*$"""), "").replace(Regex("""  :\d+$"""), "") }

    private fun candidates(body: String, root: String = "Controller.handle", extra: String = ""): List<Pair<Candidate, String>> =
        nodes(body, root, extra = extra).candidates().map { it.candidate!! to it.label }

    private fun assertTree(expected: String, actual: String) = assertEquals(expected.trimIndent(), actual)

    @Test
    fun `nothing to show for a method without branches or crossings`() =
        assertTree("", tree("fun handle(s: String) { println(helper.parse(s)) }"))

    @Test
    fun `a call towards the core is IN, and a port stops at its implementation`() = assertTree(
        """
        IN    Service.approve  [ring 1]
          PORT  Repo.save → JdbcRepo
        """,
        tree("fun handle(amount: Int) { service.approve(amount) }"),
    )

    @Test
    fun `a call outwards that is not through a port is OUT`() = assertTree(
        "OUT   WebHelper.parse  [ring 2]",
        tree("", root = "Core.run", extra = "class Core(private val helper: WebHelper) { fun run() { helper.parse(\"\") } }"),
    )

    @Test
    fun `each arm holds its own calls, also when the arms are on one line`() = assertTree(
        """
        if (amount > 100_000)
          IN    Service.review  [ring 1]
        else
          IN    Service.approve  [ring 1]
            PORT  Repo.save → JdbcRepo
        """,
        tree("fun handle(amount: Int) { if (amount > 100_000) service.review(amount) else service.approve(amount) }"),
    )

    @Test
    fun `calls of the same name in two arms keep their own targets`() = assertTree(
        """
        if (a)
          IN    Service.review  [ring 1]
        else
          IN    Other.review  [ring 1]
        """,
        tree(
            "fun handle(a: Boolean, other: Other) {\n if (a) {\n service.review(1)\n } else {\n other.review(1)\n }\n }",
            extra = "class Other { fun review(n: Int) {} }",
        ),
    )

    @Test
    fun `code after a branch that returns is the other arm`() = assertTree(
        """
        if (amount > 100_000)
          IN    Service.review  [ring 1]
          return service.review(amount)
        otherwise
          IN    Service.approve  [ring 1]
            PORT  Repo.save → JdbcRepo
        """,
        tree("fun handle(amount: Int) {\n if (amount > 100_000) return service.review(amount)\n service.approve(amount)\n }"),
    )

    @Test
    fun `an elvis return splits the code after it too`() = assertTree(
        """
        if (s == null)
          return
        otherwise
          IN    Service.review  [ring 1]
        """,
        tree("fun handle(s: String?) {\n val x = s ?: return\n service.review(x.length)\n }"),
    )

    @Test
    fun `a labelled return leaves only its lambda`() = assertTree(
        """
        if (a)
          return@post
        otherwise
          IN    Service.review  [ring 1]
        IN    Service.approve  [ring 1]
          PORT  Repo.save → JdbcRepo
        """,
        tree("fun handle(a: Boolean) {\n post {\n if (a) return@post\n service.review(1)\n }\n service.approve(2)\n }"),
    )

    @Test
    fun `a choice on an answer is shown with its arms, calls in the subject first`() = assertTree(
        """
        IN    Service.submit  [ring 1]
          if (amount > 100_000)
            return Result.Review
          otherwise
            PORT  Repo.save → JdbcRepo
        when (val r = service.submit(amount))
          is Result.Approved ->
          Result.Review ->
        """,
        tree("fun handle(amount: Int) {\n when (val r = service.submit(amount)) {\n is Result.Approved -> println(r.id)\n Result.Review -> println(\"review\")\n }\n }"),
    )

    @Test
    fun `getters and constructors of inner types are not crossings`() =
        assertTree("", tree("fun handle(r: Result.Approved) { println(r.id); println(Result.Approved(1)) }"))

    @Test
    fun `an outer helper is shown only for what it reaches`() = assertTree(
        """
        WebHelper.viaHelper
          IN    Service.approve  [ring 1]
            PORT  Repo.save → JdbcRepo
        """,
        tree("fun handle(s: String) { helper.parse(s); helper.viaHelper(1) }"),
    )

    @Test
    fun `recursion, repeats and the depth limit say so`() {
        assertTree(
            """
            IN    Service.again  [ring 1]
              if (n > 0)
                Service.again  (recursive)
            IN    Service.again  [ring 1]  (shown above)
            """,
            tree("fun handle() {\n service.again(1)\n service.again(2)\n }"),
        )
        assertTree(
            "IN    Service.approve  [ring 1]  (not followed: depth limit)",
            tree("fun handle() { service.approve(1) }", maxDepth = 0),
        )
    }

    @Test
    fun `an interface nobody implements is unknown from here`() = assertTree(
        "IN    Handler.handle  [ring 1]  (unknown from here: no implementation found)",
        tree("fun handle() { handler.handle(1) }"),
    )

    @Test
    fun `a crossing no source call matches is listed as branch not known`() = assertTree(
        """
        (branch not known)
          IN    Service.review  [ring 1]
        """,
        tree("fun handle() {\n val h = object : Handler { override fun handle(amount: Int) { service.review(amount) } }\n listOf(h)\n }"),
    )

    @Test
    fun `a function reference is a call at an unknown place`() = assertTree(
        """
        (branch not known)
          IN    Service.review  [ring 1]
        """,
        tree("fun handle(xs: List<Int>) { xs.forEach(service::review) }"),
    )

    @Test
    fun `an outer helper reached again in another arm is still mentioned`() = assertTree(
        """
        if (a)
          WebHelper.viaHelper
            IN    Service.approve  [ring 1]
              PORT  Repo.save → JdbcRepo
        else
          WebHelper.viaHelper  (shown above)
        """,
        tree("fun handle(a: Boolean) { if (a) helper.viaHelper(1) else helper.viaHelper(2) }"),
    )

    @Test
    fun `outer helpers calling each other in circles finish quickly`() {
        val names = (0..11).map { "h$it" }
        val circle = names.joinToString("\n", "class Circle {\n", "\n}") { n -> "fun $n(x: Int) {\n" + names.joinToString("\n") { "$it(x)" } + "\n}" }

        val started = System.nanoTime()
        tree("", root = "Circle.h0", extra = circle)

        assertTrue((System.nanoTime() - started) / 1_000_000_000 < 30)
    }

    @Test
    fun `a plain return inside let on a nullable splits the code after it`() = assertTree(
        """
        if (s != null)
          IN    Service.review  [ring 1]
          return
        otherwise
          IN    Service.approve  [ring 1]
            PORT  Repo.save → JdbcRepo
        """,
        tree("fun handle(s: String?) {\n s?.let { service.review(it.length); return }\n service.approve(1)\n }"),
    )

    @Test
    fun `a suspend function resuming itself is not recursion`() = assertTree(
        """
        IN    Waiter.twice  [ring 1]
          if (n > 1)
        """,
        tree(
            "suspend fun handle(w: Waiter) { w.twice(1) }",
            extra = "class Waiter { suspend fun pause(): Int = kotlin.coroutines.suspendCoroutine { }\n suspend fun twice(n: Int): Int { val a = pause()\n if (n > 1) println(a)\n return a + pause() } }",
        ),
    )

    private val leaked = listOf(Candidate.LEAKED_DECISION to "if (amount > 100_000)")

    @Test
    fun `working something out to choose an inward call is a leaked decision`() {
        assertEquals(leaked, candidates("fun handle(amount: Int) { if (amount > 100_000) service.review(amount) else service.approve(amount) }"))
        assertEquals(leaked, candidates("fun handle(amount: Int) {\n if (amount > 100_000) return\n service.approve(amount)\n }"))
        assertEquals(leaked, candidates("fun handle(amount: Int) { if (amount > 100_000) helper.viaHelper(amount) }"))
    }

    @Test
    fun `working something out without calling inwards may be a hidden rule`() =
        assertEquals(listOf(Candidate.HIDDEN_RULE to "if (amount > 100_000)"), candidates("fun handle(amount: Int) { if (amount > 100_000) println(1) else println(2) }"))

    @Test
    fun `branching on an answer between two inward calls is a sandwich`() {
        assertEquals(
            listOf(Candidate.SANDWICH to "if (service.submit(amount) is Result.Review)"),
            candidates("fun handle(amount: Int) { if (service.submit(amount) is Result.Review) service.review(amount) }"),
        )
        assertEquals(
            listOf(Candidate.SANDWICH to "if (r == Result.Review)"),
            candidates("fun handle(amount: Int) {\n val r = service.submit(amount)\n if (r == Result.Review) return service.review(1)\n service.review(amount)\n }"),
        )
    }

    @Test
    fun `reading an answer to pick a response, or a request to pick a call, is nothing`() {
        assertEquals(emptyList(), candidates("fun handle(amount: Int) { when (service.submit(amount)) { is Result.Approved -> println(1)\n else -> println(2) } }"))
        assertEquals(emptyList(), candidates("fun handle(s: String?) { if (s == null) return\n service.approve(1) }"))
    }

    @Test
    fun `a condition that can't be traced is not called anything, but says so when its arms call inwards`() {
        assertEquals(listOf(Candidate.UNTRACED to "if (big)"), candidates("fun handle(big: Boolean) { if (big) service.review(1) }"))
        assertEquals(emptyList(), candidates("fun handle(big: Boolean) { if (big) println(1) }"))
        assertEquals(emptyList(), candidates("fun handle(big: Boolean) {\n if (big) return\n service.review(1)\n }"))
    }

    @Test
    fun `an outer helper's answer is judged by what the helper does`() {
        val helper = "class WebHelper2 { fun isBig(a: Int) = a > 100_000\n fun odd(a: Int): Boolean { println(a)\n return a % 2 == 1 } }"

        assertEquals(listOf(Candidate.LEAKED_DECISION to "if (h.isBig(a))"), candidates("fun handle(h: WebHelper2, a: Int) { if (h.isBig(a)) service.review(a) }", extra = helper))
        assertEquals(listOf(Candidate.UNTRACED to "if (h.odd(a))"), candidates("fun handle(h: WebHelper2, a: Int) { if (h.odd(a)) service.review(a) }", extra = helper))
    }

    @Test
    fun `the core decides, so its branches are never candidates`() =
        assertEquals(emptyList(), candidates("", root = "Service.submit"))

    @Test
    fun `an else-if chain is one candidate, by its strongest condition`() = assertEquals(
        leaked,
        candidates("fun handle(s: String?, amount: Int) { if (s == null) println(1) else if (amount > 100_000) service.review(1) else service.approve(1) }").map { it.first to "if (amount > 100_000)" },
    )

    @Test
    fun `a gate that stops on an answer and otherwise carries on is not a sandwich`() =
        assertEquals(emptyList(), candidates("fun handle(amount: Int) {\n val r = service.submit(amount)\n if (r == Result.Review) return\n service.review(amount)\n }"))

    @Test
    fun `an outer class the core calls is not judged, only the way in`() = assertEquals(
        emptyList(),
        candidates(
            "", root = "JdbcThing.start",
            extra = "class JdbcThing(val core: Core) { fun start() { core.go(1) } }\n" +
                "class Core(val out: Transport) { fun go(n: Int) { out.send(n) }\n fun ping() {} }\n" +
                "class Transport(val core: Core) { fun send(n: Int) { if (n > 5) core.ping() } }",
        ),
    )
}
