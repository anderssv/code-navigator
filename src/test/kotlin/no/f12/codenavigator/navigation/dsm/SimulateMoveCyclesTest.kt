package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a move does to package cycles, counting the edges a class has inside its own package. */
class SimulateMoveCyclesTest {

    private fun dep(from: String, to: String) =
        PackageDependency(PackageName(from.substringBeforeLast('.')), PackageName(to.substringBeforeLast('.')), ClassName(from), ClassName(to))

    private fun cycles(details: List<CycleDetail>) = details.map { it.packages.map { p -> p.value }.toSet() }

    @Test
    fun `a move that turns an edge inside a package into a cycle is reported`() {
        // A -> B inside p; B -> C in q. Moving A to q gives q -> p -> q.
        val deps = listOf(dep("p.A", "p.B"), dep("p.B", "q.C"))

        val result = SimulateMoveAnalyzer.analyze(deps, ClassName("p.A"), PackageName("q"))

        assertEquals(listOf(setOf("p", "q")), cycles(result.addedCycles))
    }

    @Test
    fun `a cycle the move doesn't break is neither removed nor added`() {
        val deps = listOf(dep("p.A", "r.R"), dep("r.R", "p.B"), dep("p.X", "s.S"))

        val result = SimulateMoveAnalyzer.analyze(deps, ClassName("p.X"), PackageName("s"))

        assertEquals(emptyList(), result.removedCycles)
        assertEquals(emptyList(), result.addedCycles)
        assertEquals(1, result.cyclesAfter)
    }

    @Test
    fun `cycles are counted at the requested depth below the root`() {
        // a.one <-> b.two at full depth; at depth 1 they are a <-> b, the same cycle.
        val deps = listOf(dep("com.x.a.one.A", "com.x.b.two.B"), dep("com.x.b.two.B", "com.x.a.one.C"))

        val result = SimulateMoveAnalyzer.analyze(deps, ClassName("com.x.a.one.C"), PackageName("com.x.a.three"), PackageName("com.x"), depth = 1)

        assertEquals(1, result.cyclesBefore)
        assertEquals(1, result.cyclesAfter)
    }
}
