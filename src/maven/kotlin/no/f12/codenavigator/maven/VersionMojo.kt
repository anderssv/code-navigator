package no.f12.codenavigator.maven

import no.f12.codenavigator.VersionText
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.ParamDef
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter

@Mojo(name = "version", requiresProject = false)
class VersionMojo : AbstractMojo() {

    @Parameter(property = "format")
    private var format: String? = null

    override fun execute() {
        val outputFormat = ParamDef.parseFormat(buildMap { format?.let { put("format", it) } })
        println(OutputWrapper.formatAndWrap(outputFormat) { VersionText.generate(BuildTool.MAVEN, it) })
    }
}
