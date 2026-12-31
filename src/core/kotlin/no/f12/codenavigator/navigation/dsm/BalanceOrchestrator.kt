package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.analysis.GitLogRunner
import no.f12.codenavigator.analysis.HotspotBuilder
import no.f12.codenavigator.analysis.PackageVolatilityBuilder
import no.f12.codenavigator.navigation.types.FrameworkPresets
import no.f12.codenavigator.navigation.types.PackageName
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import java.io.File

data class BalanceOutput(
    val result: BalanceResult?,
    val noResultsHints: List<String>,
    val skippedFileWarning: String?,
)

object BalanceOrchestrator {

    /** Packages holding a class the `rings` config names as a composition root (and doesn't exclude). */
    fun configuredCompositionRoots(projectClasses: Collection<no.f12.codenavigator.navigation.types.ClassName>, config: RingsConfig): Set<PackageName> {
        return projectClasses.filter { cls ->
            config.compositionRoots.any { RingsConfig.matchesGlob(cls.value, it) } && config.notCompositionRoots.none { RingsConfig.matchesGlob(cls.value, it) }
        }.mapTo(mutableSetOf()) { it.packageName() }
    }

    fun run(config: BalanceConfig, classDirectories: List<File>, reportFile: File, projectDir: File, projectConfig: ProjectConfig, sourceRoots: List<Pair<File, SourceSet>>): BalanceOutput {
        val projectClasses = scanProjectClasses(classDirectories)

        val classTypeRegistry = ClassTypeCollector.collect(classDirectories, FrameworkPresets.resolveAllModelAnnotations())

        val packageFilter = config.packageFilter?.let { PackageName(it) }

        val extractResult = DsmDependencyExtractor.extract(
            classDirectories, projectClasses,
            packageFilter = packageFilter,
            includeExternal = config.includeExternal,
            filterTargets = false,
        )
        val skippedWarning = SkippedFileReporter.report(extractResult.skippedFiles, reportFile)

        val root = no.f12.codenavigator.navigation.bytecode.RootPackageDetector.detectFromClassNames(projectClasses.toList())
        val grouped = PackageGrouping.atDepth(extractResult.data, root, config.depth)

        // Strength
        val strengthResult = StrengthClassifier.classify(grouped, classTypeRegistry, Int.MAX_VALUE, packageFilter)

        // Distance: how many dependency levels apart two packages are (RingDetector's topological rings). Not the
        // inversion rings of the rings task, which finds a single ring in projects without ports, so every edge
        // would be distance 0 there.
        val dependencies = grouped.filterByPackage(packageFilter)
        val ringAssignment = RingDetector.detect(dependencies)

        // Volatility (git history)
        val commits = GitLogRunner.run(projectDir, config.after, followRenames = config.followRenames, scope = config.scope, sourceRoots = sourceRoots)
        val hotspots = HotspotBuilder.build(commits, config.minRevs, top = Int.MAX_VALUE)
        val volatilityResult = PackageVolatilityBuilder.build(hotspots, Int.MAX_VALUE, projectDir).let { v ->
            if (config.depth <= 0) v else no.f12.codenavigator.analysis.PackageVolatilityResult(
                v.entries.groupBy { PackageGrouping.group(PackageName(it.packageName), root, config.depth).value }.map { (pkg, group) ->
                    no.f12.codenavigator.analysis.PackageVolatility(pkg, group.sumOf { it.revisions }, group.sumOf { it.totalChurn }, group.sumOf { it.fileCount },
                        group.sumOf { it.revisions }.toDouble() / group.sumOf { it.fileCount })
                },
            )
        }

        // Combine
        val result = BalanceBuilder.build(
            strengthResult,
            ringAssignment.rings,
            ringAssignment.compositionRoots + configuredCompositionRoots(projectClasses, projectConfig.rings)
                .map { PackageGrouping.group(it, root, config.depth) },
            volatilityResult,
            config.top,
        )

        if (result.entries.isEmpty()) {
            val packageCount = projectClasses.map { it.packageName() }.distinct().size
            return BalanceOutput(
                result = null,
                noResultsHints = BalanceFormatter.noResultsHints(packageCount),
                skippedFileWarning = skippedWarning,
            )
        }

        return BalanceOutput(
            result = result,
            noResultsHints = emptyList(),
            skippedFileWarning = skippedWarning,
        )
    }
}
