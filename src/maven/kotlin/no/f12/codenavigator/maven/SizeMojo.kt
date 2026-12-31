package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.analysis.FileSizeConfig
import no.f12.codenavigator.analysis.FileSizeFormatter
import no.f12.codenavigator.analysis.FileSizeScanner
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "size")
class SizeMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "top")
    private var top: String? = null

    @Parameter(property = "over")
    private var over: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        val config = FileSizeConfig.parse(TaskRegistry.SIZE.enhanceProperties(project.applyConfigDefaults(TaskRegistry.SIZE, buildPropertyMap())))

        val sourceRoots = project.taggedSourceRoots()

        val entries = FileSizeScanner.scan(sourceRoots, config.over, config.top, config.scope)

        if (entries.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No source files found."))
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> FileSizeFormatter.format(entries)
        OutputFormat.JSON -> FileSizeFormatter.formatJson(entries)
        OutputFormat.LLM -> FileSizeFormatter.formatLlm(entries)
    }
})
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        scope?.let { put("scope", it) }
        format?.let { put("format", it) }
        top?.let { put("top", it) }
        over?.let { put("over", it) }
    }
}
