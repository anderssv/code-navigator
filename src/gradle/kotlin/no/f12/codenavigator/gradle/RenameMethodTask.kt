package no.f12.codenavigator.gradle

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.navigation.refactor.RenameLocationFinder
import no.f12.codenavigator.navigation.refactor.RenameMethodConfig
import no.f12.codenavigator.navigation.refactor.RenameMethodFormatter
import no.f12.codenavigator.navigation.refactor.RenameMethodResult
import no.f12.codenavigator.navigation.refactor.RenameMethodRewriter
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry

import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor
import javax.inject.Inject

@DisableCachingByDefault(because = "Modifies source files")
abstract class RenameMethodTask @Inject constructor(
    private val workerExecutor: WorkerExecutor,
) : CodeNavigatorTask() {

    @get:Classpath
    abstract val psiClasspath: ConfigurableFileCollection

    @Option(option = "pattern", description = "Class.method, as for find-callers (simple class names are resolved from the sources). Alternative to target-class + method")
    @get:Internal
    var pattern: String? = null

    @Option(option = "target-class", description = "Fully qualified class name")
    @get:Internal
    var targetClass: String? = null

    @Option(option = "method", description = "Method name")
    @get:Internal
    var method: String? = null

    @Option(option = "new-name", description = "New name")
    @get:Internal
    var newName: String? = null

    @Option(option = "preview", description = "Preview changes without writing to source files")
    @get:Internal
    var preview: Boolean = false

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        pattern?.let { put("pattern", it) }
        targetClass?.let { put("target-class", it) }
        method?.let { put("method", it) }
        newName?.let { put("new-name", it) }
        if (preview) put("preview", "true")
    }

    @TaskAction
    fun renameMethod() {
        val config = try {
            RenameMethodConfig.parse(
                TaskRegistry.RENAME_METHOD_TASK.enhanceProperties(buildOptionsMap()), project.sourceDirectories(),
            )
        } catch (e: IllegalArgumentException) {
            throw GradleException(
                "${e.message}\n${TaskRegistry.RENAME_METHOD_TASK.usageHint(BuildTool.GRADLE)}\n" +
                    TaskRegistry.RENAME_METHOD_TASK.renderExamples(BuildTool.GRADLE).joinToString("\n"),
            )
        }

        val sourceRootPaths = project.sourceDirectories().map { it.absolutePath }
        val classesRoots = project.extensions.getByType(SourceSetContainer::class.java)
            .flatMap { it.output.classesDirs.files }
            .filter { it.exists() }

        // Phase 1: Bytecode analysis (runs in main classpath where ASM is available)
        val callSiteFiles = RenameLocationFinder.findCallSiteFiles(classesRoots, config.className, config.methodName)
        // The whole override family must rename together: implementors of the target, plus — when the
        // target is itself an override (e.g. an Impl) — the interface it overrides and that interface's
        // sibling implementors, else the impl ends up overriding nothing.
        val implementorFqns = RenameLocationFinder.findImplementors(classesRoots, config.className) +
            RenameLocationFinder.findOverrideFamily(classesRoots, config.className, config.methodName)

        val resultFileLocation = temporaryDir.resolve("rename-result.json")

        // Phase 2: PSI rewriting (runs in isolated classpath with kotlin-compiler-embeddable)
        val workQueue = workerExecutor.classLoaderIsolation {
            classpath.from(psiClasspath)
        }

        workQueue.submit(RenameMethodWorkAction::class.java) {
            className.set(config.className)
            methodName.set(config.methodName)
            this.newName.set(config.newName)
            this.preview.set(config.preview)
            sourceRoots.set(sourceRootPaths)
            this.callSiteFiles.set(callSiteFiles.toList())
            this.implementorFqns.set(implementorFqns.toList())
            // The compile classpath too: calls through library types only resolve with it.
            val sourceSets = project.extensions.getByType(SourceSetContainer::class.java)
            val dependencies = sourceSets.flatMap { it.compileClasspath.files }.filter { it.exists() }
            this.classpath.set(if (classesRoots.isEmpty()) emptyList() else (classesRoots + dependencies).map { it.absolutePath }.distinct())
            resultFile.set(resultFileLocation)
        }

        workQueue.await()

        val result = RenameMethodResult.fromJson(resultFileLocation.readText())

        if (result.changes.isEmpty()) {
            val diagnosis = RenameMethodRewriter.diagnoseNoChanges(classesRoots, config.className, config.methodName)
            logger.quiet(OutputWrapper.emptyResult(config.format, diagnosis.message, diagnosis.hints))
            throw GradleException("code-navigator: the task failed; see the output above.")
        }

        logger.quiet(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> RenameMethodFormatter.format(result, config)
        OutputFormat.JSON -> RenameMethodFormatter.format(result, config.copy(format = no.f12.codenavigator.config.OutputFormat.JSON))
        OutputFormat.LLM -> RenameMethodFormatter.format(result, config.copy(format = no.f12.codenavigator.config.OutputFormat.LLM))
    }
})
    }

}
