package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName

data class SimulateMoveResult(
    val classToMove: ClassName,
    val targetPackage: PackageName,
    val cyclesBefore: Int,
    val cyclesAfter: Int,
    val removedCycles: List<CycleDetail>,
    val addedCycles: List<CycleDetail>,
)

object SimulateMoveAnalyzer {

    /**
     * Package cycles before and after moving [classToMove] to [targetPackage]. [dependencies] must include edges
     * inside a package: moving one end of such an edge makes it cross packages, and that's how a move creates a
     * cycle. Cycles are compared by the packages in them, at [depth] below [root] (0: full names), so a cycle that
     * survives with different edge counts isn't reported as removed and added.
     */
    fun analyze(
        dependencies: List<PackageDependency>,
        classToMove: ClassName,
        targetPackage: PackageName,
        root: PackageName = PackageName(""),
        depth: Int = 0,
    ): SimulateMoveResult {
        val before = cycles(dependencies.filter { it.sourcePackage != it.targetPackage }, root, depth)
        val moved = PlanMutator.apply(dependencies, listOf(PlanStep.Move(classToMove, targetPackage)), dropSamePackageEdges = true)
        val after = cycles(moved, root, depth)

        val beforeKeys = before.map { it.key() }.toSet()
        val afterKeys = after.map { it.key() }.toSet()
        return SimulateMoveResult(
            classToMove = classToMove,
            targetPackage = targetPackage,
            cyclesBefore = before.size,
            cyclesAfter = after.size,
            removedCycles = before.filter { it.key() !in afterKeys },
            addedCycles = after.filter { it.key() !in beforeKeys },
        )
    }

    private fun CycleDetail.key(): Set<PackageName> = packages.toSet()

    private fun cycles(dependencies: List<PackageDependency>, root: PackageName, depth: Int): List<CycleDetail> {
        val matrix = DsmMatrixBuilder.build(PackageGrouping.atDepth(dependencies, root, depth), PackageName(""), depth = Int.MAX_VALUE)
        return CycleDetector.enrich(CycleDetector.findCycles(CycleDetector.adjacencyMapFrom(matrix)), matrix)
    }
}
