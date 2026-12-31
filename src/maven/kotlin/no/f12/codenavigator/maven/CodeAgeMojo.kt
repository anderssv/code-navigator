package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.analysis.CodeAgeBuilder
import no.f12.codenavigator.analysis.CodeAgeConfig
import no.f12.codenavigator.analysis.CodeAgeFormatter
import no.f12.codenavigator.analysis.GitLogRunner
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.time.LocalDate

@Mojo(name = "code-age")
class CodeAgeMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "after")
    private var after: String? = null

    @Parameter(property = "top")
    private var top: String? = null

    @Parameter(property = "no-follow")
    private var noFollow: Boolean = false

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        val config = CodeAgeConfig.parse(TaskRegistry.CODE_AGE.enhanceProperties(project.applyConfigDefaults(TaskRegistry.CODE_AGE, buildPropertyMap())))

        val commits = GitLogRunner.run(project.basedir, config.after, followRenames = config.followRenames, scope = config.scope, sourceRoots = project.historySourceRoots())
        val ages = CodeAgeBuilder.build(commits, LocalDate.now(), config.top)

        if (ages.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No files found."))
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> CodeAgeFormatter.format(ages)
        OutputFormat.JSON -> CodeAgeFormatter.formatJson(ages)
        OutputFormat.LLM -> CodeAgeFormatter.formatLlm(ages)
    }
})
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        scope?.let { put("scope", it) }
        format?.let { put("format", it) }
        after?.let { put("after", it) }
        top?.let { put("top", it) }
        if (noFollow) put("no-follow", null)
    }
}
