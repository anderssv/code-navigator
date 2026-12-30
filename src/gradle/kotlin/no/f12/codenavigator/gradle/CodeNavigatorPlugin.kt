package no.f12.codenavigator.gradle

import no.f12.codenavigator.registry.ClassFileStaleness
import no.f12.codenavigator.registry.StalenessDecision
import no.f12.codenavigator.registry.StalenessPolicy
import no.f12.codenavigator.registry.TaskDef
import no.f12.codenavigator.registry.TaskRegistry
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration

class CodeNavigatorPlugin : Plugin<Project> {

    override fun apply(project: Project) {

        project.extensions.create("codeNavigator", CodeNavigatorExtension::class.java)

        // The PSI-based refactor rewriters (move, rename, safe-delete, change-signature) run in an
        // isolated worker classloader that needs the Kotlin compiler frontend on its classpath.
        // Resolved when a task runs, through a project that has repositories: an aggregator root usually has none,
        // and subprojects declare theirs after this plugin is applied to the root.
        val compiler by lazy {
            val withRepositories = (listOf(project) + project.rootProject.allprojects).firstOrNull { it.repositories.isNotEmpty() } ?: project
            withRepositories.configurations.detachedConfiguration(
                withRepositories.dependencies.create("org.jetbrains.kotlin:kotlin-compiler-embeddable:$KOTLIN_COMPILER_VERSION"),
            )
        }
        val psiConfig = project.files(java.util.concurrent.Callable { compiler })

        for (taskDef in TaskRegistry.ALL_TASKS) {
            val taskClass = TASK_CLASSES[taskDef.goal]
                ?: error("No Gradle task class registered for goal '${taskDef.goal}'")
            registerTask(project, taskDef.gradleTaskName, taskClass, taskDef, psiConfig)
            for (aliasGradleName in taskDef.aliasGradleTaskNames) {
                registerTask(project, aliasGradleName, taskClass, taskDef, psiConfig)
            }
        }

        // --- Deprecated legacy aliases ---

        for (taskDef in TaskRegistry.ALL_TASKS) {
            val legacy = taskDef.legacyGradleTaskName ?: continue
            project.tasks.register(legacy) {
                notCompatibleWithConfigurationCache("code-navigator reads the project at execution time")
                dependsOn(taskDef.gradleTaskName)
                group = "code-navigator (deprecated)"
                description = "DEPRECATED: Use ${taskDef.gradleTaskName} instead"
                doFirst {
                    logger.warn("WARNING: '$legacy' is deprecated. Use '${taskDef.gradleTaskName}' instead.")
                }
            }
        }

        // --- Startup indicator for all cnav tasks ---

        project.tasks.matching { it.group?.startsWith("code-navigator") == true }.configureEach {
            doFirst { logger.quiet("\uD83E\uDDED code-navigator: $name") }
        }
    }

    companion object {
        private const val KOTLIN_COMPILER_VERSION = "2.2.0"

        private fun registerTask(
            project: Project,
            taskName: String,
            taskClass: Class<out DefaultTask>,
            taskDef: TaskDef,
            psiConfig: org.gradle.api.file.FileCollection,
        ) {
            project.tasks.register(taskName, taskClass) {
                description = taskDef.description
                group = "code-navigator"
                if (taskDef.kind == no.f12.codenavigator.registry.TaskKind.MUTATION) {
                    // `gradle cnavRenameMethod` at a root runs the task in every project, but a refactoring already
                    // edits the whole build: only the topmost one requested runs.
                    onlyIf("not also requested for a parent project") { task ->
                        val ancestors = generateSequence(task.project.parent) { it.parent }.toSet()
                        task.project.gradle.taskGraph.allTasks.none { it.name == task.name && it.project in ancestors }
                    }
                }
                // The tasks read the project while they run (source sets, git root, other modules). With the
                // configuration cache on, Gradle then runs them without it instead of failing the build.
                notCompatibleWithConfigurationCache("code-navigator reads the project at execution time")
                if (taskDef.requiresCompilation || taskDef.requiresTestCompilation) {
                    val compileFirst = project.findProperty("cnav.compile")?.toString() != "false"
                    val allowStale = project.findProperty("cnav.allowStale")?.toString() == "true"
                    if (compileFirst) {
                        // Test classes too: most bytecode tasks read them when present (scope=all), and
                        // compiling only main left test callers silently missing from the answer. Refactorings
                        // read and edit the whole build, so every module is compiled for them.
                        dependsOn(project.provider {
                            val modules = if (taskDef.kind == no.f12.codenavigator.registry.TaskKind.MUTATION) project.buildProjects()
                            else MultiModuleResolver.classify(project).filterValues { it != ModuleRelationship.HIERARCHY }.keys
                            modules.mapNotNull { it.tasks.findByName("testClasses") ?: it.tasks.findByName("classes") }
                        })
                    }
                    doFirst {
                        val workspace = AnalysisWorkspaceResolver.resolve(project)
                        val stalenessScope = if (taskDef.requiresTestCompilation) no.f12.codenavigator.navigation.types.Scope.ALL else no.f12.codenavigator.navigation.types.Scope.PROD
                        checkStaleness(workspace.sourceDirectories(stalenessScope), workspace.classDirectories(stalenessScope), compileFirst, allowStale)
                    }
                }
                if (this is RenameParamTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is DecisionsTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is EntryPointsTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is EffectsTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is RenameMethodTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is MoveClassTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is MovePackageTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is MoveFileTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is ExecutePlanTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is RenamePropertyTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is SafeDeleteTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is ChangeSignatureTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is FindDeclarationTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is FindCalleesTask) {
                    psiClasspath.from(psiConfig)
                }
                if (this is CallPathsTask) {
                    psiClasspath.from(psiConfig)
                }
            }
        }

        internal val TASK_CLASSES: Map<String, Class<out DefaultTask>> = mapOf(
            "list-classes" to ListClassesTask::class.java,
            "version" to VersionTask::class.java,
            "effects" to EffectsTask::class.java,
            "effects-observed" to EffectsObservedTask::class.java,
            "decisions" to DecisionsTask::class.java,
            "entry-points" to EntryPointsTask::class.java,
            "impact" to ImpactTask::class.java,
            "find-class" to FindClassTask::class.java,
            "find-symbol" to FindSymbolTask::class.java,
            "find-declaration" to FindDeclarationTask::class.java,
            "class-detail" to FindClassDetailTask::class.java,
            "find-callers" to FindCallersTask::class.java,
            "find-callees" to FindCalleesTask::class.java,
            "call-paths" to CallPathsTask::class.java,
            "find-interfaces" to FindInterfaceImplsTask::class.java,
            "type-hierarchy" to TypeHierarchyTask::class.java,
            "package-deps" to PackageDepsTask::class.java,
            "why-depends" to WhyDependsTask::class.java,
            "dsm" to DsmTask::class.java,
            "cycles" to CyclesTask::class.java,
            "simulate-move" to SimulateMoveTask::class.java,
            "find-usages" to FindUsagesTask::class.java,
            "rank" to RankTask::class.java,
            "dead" to DeadCodeTask::class.java,
            "find-string-constant" to StringConstantTask::class.java,
            "annotations" to AnnotationsTask::class.java,
            "complexity" to ComplexityTask::class.java,
            "class-metrics" to ClassMetricsTask::class.java,
            "metrics" to MetricsTask::class.java,
            "hotspots" to HotspotTask::class.java,
            "churn" to ChurnTask::class.java,
            "code-age" to CodeAgeTask::class.java,
            "authors" to AuthorAnalysisTask::class.java,
            "coupling" to ChangeCouplingTask::class.java,
            "changed-since" to ChangedSinceTask::class.java,
            "context" to ContextTask::class.java,
            "distance" to PackageDistanceTask::class.java,
            "strength" to IntegrationStrengthTask::class.java,
            "cohesion" to CohesionTask::class.java,
            "move-suggest" to MoveSuggestTask::class.java,
            "suggest-structure" to SuggestStructureTask::class.java,
            "move-file" to MoveFileTask::class.java,
            "volatility" to PackageVolatilityTask::class.java,
            "balance" to BalanceTask::class.java,
            "rings" to RingsTask::class.java,
            "type-affinity" to TypeAffinityTask::class.java,
            "report" to ReportTask::class.java,
            "converge" to ConvergeTask::class.java,
            "size" to SizeTask::class.java,
            "duplicates" to DuplicatesTask::class.java,
            "test-coupling" to TestCouplingTask::class.java,
            "test-alignment" to TestAlignmentTask::class.java,
            "ambient" to AmbientTask::class.java,
            "rename-param" to RenameParamTask::class.java,
            "rename-method" to RenameMethodTask::class.java,
            "move-class" to MoveClassTask::class.java,
            "move-package" to MovePackageTask::class.java,
            "rename-property" to RenamePropertyTask::class.java,
            "safe-delete" to SafeDeleteTask::class.java,
            "change-signature" to ChangeSignatureTask::class.java,
            "execute-plan" to ExecutePlanTask::class.java,
            "help" to CodeNavigatorHelpTask::class.java,
            "agent-help" to AgentHelpTask::class.java,
            "config-help" to ConfigHelpTask::class.java,
        )
    }
}

private fun DefaultTask.checkStaleness(
    sourceDirectories: List<java.io.File>,
    classDirectories: List<java.io.File>,
    compiledFirst: Boolean,
    allowStale: Boolean,
) {
    when (val decision = StalenessPolicy.decide(ClassFileStaleness.check(sourceDirectories, classDirectories), compiledFirst, allowStale)) {
        is StalenessDecision.Proceed -> {}
        is StalenessDecision.Warn -> logger.quiet("⚠ ${decision.message}")
        is StalenessDecision.Fail -> throw org.gradle.api.GradleException(decision.message)
    }
}
