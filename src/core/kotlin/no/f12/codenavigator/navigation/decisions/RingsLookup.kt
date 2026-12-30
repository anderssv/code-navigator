package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.dsm.RingDiagnosis
import no.f12.codenavigator.navigation.dsm.RingsConfig
import no.f12.codenavigator.navigation.dsm.RingsOrchestrator
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** The rings the rings task finds in production code. Empty when the code has no ring boundary. */
object RingsLookup {

    fun of(taggedDirs: List<Pair<File, SourceSet>>, projectConfig: ProjectConfig, cacheDir: File): Rings {
        val prod = taggedDirs.filter { it.second != SourceSet.TEST }
        val dirs = prod.map { it.first }
        val output = RingsOrchestrator.analyse(
            dirs, scanProjectClasses(dirs), prod, Scope.PROD, emptyList(), projectConfig.rings, File(cacheDir, "skipped-files.txt"), emptyMap(),
        )
        if (output.layering.diagnosis != RingDiagnosis.LAYERED) return Rings(emptyMap(), emptySet())
        val graph = output.graph.withoutCompositionRoots()
        val ports = graph.interfaces.filter { port -> port !in graph.ioClasses && graph.implementedBy[port].orEmpty().any { it in graph.ioClasses } }
        return Rings(output.layering.rings, ports.toSet())
    }
}
