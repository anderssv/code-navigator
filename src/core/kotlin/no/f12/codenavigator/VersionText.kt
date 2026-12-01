package no.f12.codenavigator

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskDef
import no.f12.codenavigator.registry.TaskRegistry

/**
 * The installed version and every task with its options, from the task registry: what an agent checks to know whether
 * a task or option exists before using it, instead of parsing `tasks --all` or the help.
 */
object VersionText {

    /** From the jar's manifest; "development" when running from compiled classes (tests, an included build). */
    val installed: String get() = VersionText::class.java.`package`?.implementationVersion ?: "development"

    fun generate(tool: BuildTool, format: OutputFormat, version: String = installed): String {
        val tasks = TaskRegistry.ALL_TASKS.sortedBy { it.goal }
        return when (format) {
            OutputFormat.JSON -> jsonObject(
                "version" to version,
                "tasks" to JsonRaw(jsonArray(tasks) { task ->
                    jsonObject(
                        "goal" to task.goal,
                        "task" to task.taskName(tool),
                        "kind" to task.kind.name,
                        "description" to task.description,
                        "options" to JsonRaw(jsonArray(options(task)) { p ->
                            jsonObject("name" to p.name, "type" to typeOf(p), "default" to task.effectiveDefault(p), "flag" to p.flag)
                        }),
                    )
                }),
            )
            OutputFormat.LLM -> "code-navigator $version\n" + tasks.joinToString("\n") { task ->
                (listOf(task.taskName(tool)) + options(task).map { it.render(tool) }).joinToString(" ")
            }
            OutputFormat.TEXT, OutputFormat.DIFF -> "code-navigator $version\n\n" + tasks.joinToString("\n") { task ->
                "${task.taskName(tool).padEnd(28)} ${task.description}" +
                    options(task).joinToString("") { "\n    ${it.render(tool)}" + (task.effectiveDefault(it)?.let { d -> " (default: $d)" } ?: "") }
            }
        }
    }

    private fun options(task: TaskDef): List<ParamDef<*>> = task.params.filter { !it.deprecated }

    private fun typeOf(param: ParamDef<*>): String = param.type::class.simpleName.orEmpty().lowercase()
}
