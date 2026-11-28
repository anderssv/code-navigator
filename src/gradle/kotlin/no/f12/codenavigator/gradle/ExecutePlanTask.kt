package no.f12.codenavigator.gradle

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.dsm.PlanMutator
import no.f12.codenavigator.navigation.dsm.PlanStep
import no.f12.codenavigator.navigation.refactor.ExecutePlanConfig
import no.f12.codenavigator.navigation.refactor.ExecutePlanFormatter
import no.f12.codenavigator.navigation.refactor.ExecutePlanResult
import no.f12.codenavigator.navigation.refactor.ExecutePlanStepResult
import no.f12.codenavigator.navigation.refactor.MoveClassResult
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry

import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor
import javax.inject.Inject

@DisableCachingByDefault(because = "Modifies source files")
abstract class ExecutePlanTask @Inject constructor(
    private val workerExecutor: WorkerExecutor,
) : CodeNavigatorTask() {

    @get:Classpath
    abstract val psiClasspath: ConfigurableFileCollection

    @Option(option = "preview", description = "Preview changes without writing to source files")
    @get:Internal
    var preview: Boolean = false

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        planFile?.let { put("plan-file", it) }
        if (preview) put("preview", "true")
    }

    @TaskAction
    fun executePlan() {
        val config = try {
            ExecutePlanConfig.parse(
                TaskRegistry.EXECUTE_PLAN_TASK.enhanceProperties(buildOptionsMap()),
            )
        } catch (e: IllegalArgumentException) {
            throw GradleException(
                "${e.message}\n${TaskRegistry.EXECUTE_PLAN_TASK.usageHint(BuildTool.GRADLE)}\n" +
                    TaskRegistry.EXECUTE_PLAN_TASK.renderExamples(BuildTool.GRADLE).joinToString("\n"),
            )
        }

        val planPath = java.io.File(config.planFile)
        val steps = PlanMutator.parseFile(planPath)

        if (steps.isEmpty()) {
            logger.quiet(OutputWrapper.emptyResult(config.format, "Plan file contains no steps.", emptyList()))
            return
        }

        val classesRoots = project.taggedClassDirectories().map { (dir, _) -> dir }
        val resolvedSteps = resolveClassNames(steps, classesRoots)

        val sourceRootPaths = project.sourceDirectories().map { it.absolutePath }
        val classpathDirs = classesRoots.map { it.absolutePath }

        // One batch, computed in memory and written only if every step succeeds: preview and apply are the same run.
        val moves = resolvedSteps.map { step ->
            when (step) {
                is PlanStep.Move -> step.classToMove.value to "${step.targetPackage.value}.${step.classToMove.simpleName()}"
            }
        }
        val resultFile = temporaryDir.resolve("execute-plan-batch.json")
        val workQueue = workerExecutor.classLoaderIsolation {
            classpath.from(psiClasspath)
        }
        workQueue.submit(MoveBatchWorkAction::class.java) {
            this.froms.set(moves.map { it.first })
            this.tos.set(moves.map { it.second })
            this.preview.set(config.preview)
            this.sourceRoots.set(sourceRootPaths)
            this.classpathDirs.set(classpathDirs)
            this.resultFile.set(resultFile)
        }
        workQueue.await()
        val stepResults = moves.zip(MoveClassResult.listFromJson(resultFile.readText())).map { (move, result) ->
            ExecutePlanStepResult(from = move.first, to = move.second, result = result)
        }

        val planResult = ExecutePlanResult(steps = stepResults, preview = config.preview)

        if (planResult.totalChanges == 0 && planResult.allErrors.isEmpty()) {
            logger.quiet(OutputWrapper.emptyResult(config.format, "No changes needed for any step.", emptyList()))
            return
        }

        logger.quiet(OutputWrapper.formatAndWrap(config.format) { format ->
            no.f12.codenavigator.registry.DocTemplate.render(ExecutePlanFormatter.format(planResult, format), no.f12.codenavigator.registry.BuildTool.GRADLE)
        })
        if (planResult.allErrors.isNotEmpty()) throw GradleException("code-navigator: ${planResult.allErrors.size} plan step(s) failed; see the output above.")
    }

    private fun resolveClassNames(steps: List<PlanStep>, classesRoots: List<java.io.File>): List<PlanStep> {
        val allClassNames = scanProjectClasses(classesRoots).map { it.value }.toSet()

        return steps.map { step ->
            when (step) {
                is PlanStep.Move -> {
                    val resolved = resolveClassName(step.classToMove, allClassNames)
                    PlanStep.Move(resolved, step.targetPackage)
                }
            }
        }
    }

    private fun resolveClassName(className: ClassName, allClassNames: Set<String>): ClassName {
        // Already fully qualified and exists
        if (className.value in allClassNames) return className

        // Try suffix match (e.g., "api.Dto" matches "com.example.api.Dto")
        val suffix = ".${className.value}"
        val matches = allClassNames.filter { it.endsWith(suffix) || it == className.value }

        return when {
            matches.size == 1 -> ClassName(matches.single())
            matches.isEmpty() -> throw GradleException(
                "Class '${className.value}' not found in project. Provide a fully qualified class name.",
            )
            else -> throw GradleException(
                "Class '${className.value}' is ambiguous, matches: ${matches.joinToString(", ")}. Provide a fully qualified class name.",
            )
        }
    }
}
