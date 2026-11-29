package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.navigation.bytecode.SourceSetResolver
import no.f12.codenavigator.navigation.annotation.AnnotationQueryBuilder
import no.f12.codenavigator.navigation.annotation.AnnotationQueryConfig
import no.f12.codenavigator.navigation.annotation.AnnotationQueryFormatter
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "annotations")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class AnnotationsMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "pattern")
    private var pattern: String? = null

    @Parameter(property = "methods")
    private var methods: String? = null

    @Parameter(property = "target")
    private var target: String? = null

    @Parameter(property = "include-test")
    private var includeTest: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)

        val config = try {
            AnnotationQueryConfig.parse(TaskRegistry.ANNOTATIONS.enhanceProperties(project.applyConfigDefaults(TaskRegistry.ANNOTATIONS, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            throw MojoFailureException("${e.message}\n" + TaskRegistry.ANNOTATIONS.renderExamples(no.f12.codenavigator.registry.BuildTool.MAVEN).joinToString("\n"))
        }

        val taggedDirs = project.taggedClassDirectories()
        val resolver = SourceSetResolver.from(taggedDirs)

        if (resolver.classDirectories.isEmpty() || resolver.classDirectories.none { it.exists() }) {
            log.warn("Classes directory does not exist — run 'mvn compile' first.")
            return
        }

        println(no.f12.codenavigator.navigation.annotation.AnnotationQueryOrchestrator.output(resolver, config))
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        pattern?.let { put("pattern", it) }
        methods?.let { put("methods", it) }
        target?.let { put("target", it) }
        includeTest?.let { put("include-test", it) }
        scope?.let { put("scope", it) }
    }
}
