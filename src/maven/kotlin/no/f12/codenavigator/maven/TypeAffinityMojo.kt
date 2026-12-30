package no.f12.codenavigator.maven

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.dsm.TypeAffinityConfig
import no.f12.codenavigator.navigation.dsm.TypeAffinityFormatter
import no.f12.codenavigator.navigation.dsm.TypeAffinityOrchestrator
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "type-affinity")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class TypeAffinityMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "package")
    private var pkg: String? = null

    @Parameter(property = "threshold")
    private var threshold: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)

        val config = TypeAffinityConfig.parse(TaskRegistry.TYPE_AFFINITY.enhanceProperties(project.applyConfigDefaults(TaskRegistry.TYPE_AFFINITY, buildPropertyMap())))
        val scopeVal = TaskRegistry.TYPE_AFFINITY.scope(buildPropertyMap())

        val taggedDirs = project.taggedClassDirectories()
        val reportFile = File(project.build.directory, "cnav/skipped-files.txt")
        val output = TypeAffinityOrchestrator.run(config, taggedDirs, scopeVal, reportFile)

        output.skippedFileWarning?.let { log.warn(it) }
        val result = output.result

        if (result.singleOwnerTypes.isEmpty() && result.sharedTypes.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No types found in package '${config.targetPackage}' with external consumers."))
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
            TypeAffinityFormatter.format(result, format)
        })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        pkg?.let { put("package", it) }
        threshold?.let { put("threshold", it) }
        scope?.let { put("scope", it) }
    }
}
