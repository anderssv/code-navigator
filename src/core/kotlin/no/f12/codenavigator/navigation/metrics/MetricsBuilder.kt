package no.f12.codenavigator.navigation.metrics

import no.f12.codenavigator.analysis.Hotspot
import no.f12.codenavigator.navigation.types.PackageName
import no.f12.codenavigator.navigation.classinfo.ClassInfo
import no.f12.codenavigator.navigation.deadcode.DeadCode
import no.f12.codenavigator.navigation.deadcode.DeadCodeKind
import no.f12.codenavigator.navigation.rank.RankedType

data class MetricsResult(
    val totalClasses: Int,
    val packageCount: Int,
    /** Dependencies per type; the same as the average fan-in, since each dependency counts once on each side. */
    val averageFanOut: Double,
    /** The most other types depending on one type, and the most types one type depends on. */
    val maxFanIn: Int,
    val maxFanOut: Int,
    val cycleCount: Int,
    val deadClassCount: Int,
    val deadMethodCount: Int,
    val topHotspots: List<Hotspot>,
)

object MetricsBuilder {

    fun build(
        classes: List<ClassInfo>,
        rankedTypes: List<RankedType>,
        cyclicPairCount: Int,
        deadCode: List<DeadCode>,
        hotspots: List<Hotspot>,
    ): MetricsResult = MetricsResult(
        totalClasses = classes.size,
        // The project's own packages: not the ones it calls into (java.lang, ...).
        packageCount = classes.map { it.className.packageName() }.distinct().size,
        averageFanOut = rankedTypes.averageOrZero { it.outDegree },
        maxFanIn = rankedTypes.maxOfOrNull { it.inDegree } ?: 0,
        maxFanOut = rankedTypes.maxOfOrNull { it.outDegree } ?: 0,
        cycleCount = cyclicPairCount,
        deadClassCount = deadCode.count { it.kind == DeadCodeKind.CLASS },
        deadMethodCount = deadCode.count { it.kind == DeadCodeKind.METHOD },
        topHotspots = hotspots,
    )

    private fun <T> List<T>.averageOrZero(selector: (T) -> Int): Double =
        if (isEmpty()) 0.0 else map(selector).average()
}
