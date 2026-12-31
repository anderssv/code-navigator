package no.f12.codenavigator.analysis

import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** Shared by PackageVolatilityTask (Gradle) and PackageVolatilityMojo (Maven) so both build tools run the exact same pipeline. */
object VolatilityOrchestrator {

    fun run(config: VolatilityConfig, projectDir: File, sourceRoots: List<Pair<File, SourceSet>>): PackageVolatilityResult {
        val commits = GitLogRunner.run(projectDir, config.after, followRenames = config.followRenames, scope = config.scope, sourceRoots = sourceRoots)
        val hotspots = HotspotBuilder.build(commits, config.minRevs, top = Int.MAX_VALUE)
        return PackageVolatilityBuilder.build(hotspots, config.top, projectDir)
    }
}
