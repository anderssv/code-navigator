package no.f12.codenavigator.registry

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.PatternEnhancer
import no.f12.codenavigator.navigation.types.FrameworkPresets
import java.time.LocalDate

enum class TaskCategory {
    NAVIGATION,
    GIT_HISTORY,
    HYBRID,
    COMPOSITE,
    SOURCE,
    HELP,
}

sealed class ParamType<T>(val parse: (value: String?, defaultValue: String?) -> T) {
    data object STRING : ParamType<String?>(
        parse = { value, _ -> value },
    )

    data object LIST_STRING : ParamType<List<String>>(
        parse = { value, _ ->
            value
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
        },
    )

    data object BOOLEAN : ParamType<Boolean>(
        parse = { value, defaultValue ->
            (value ?: defaultValue)?.let { v -> v.toBooleanStrictOrNull() ?: throw IllegalArgumentException("expected true or false, got '$v'") } ?: false
        },
    )

    data object INT : ParamType<Int>(
        parse = { value, defaultValue ->
            (value ?: defaultValue)?.let { v -> v.toIntOrNull() ?: throw IllegalArgumentException("expected a whole number, got '$v'") } ?: 0
        },
    )

    data object DOUBLE : ParamType<Double>(
        parse = { value, defaultValue ->
            (value ?: defaultValue)?.let { v -> v.toDoubleOrNull() ?: throw IllegalArgumentException("expected a number, got '$v'") } ?: 0.0
        },
    )

    data object FLAG : ParamType<Boolean>(
        parse = { value, _ ->
            value != null
        },
    )

    data object DATE : ParamType<LocalDate>(
        parse = { value, _ ->
            value?.let { v ->
                try { LocalDate.parse(v) } catch (_: java.time.format.DateTimeParseException) { throw IllegalArgumentException("expected a date like 2026-01-31, got '$v'") }
            } ?: LocalDate.now().minusYears(1)
        },
    )
}

data class ParamDef<T>(
    val name: String,
    val valuePlaceholder: String,
    val description: String,
    val flag: Boolean,
    val defaultValue: String?,
    val enhancePattern: Boolean,
    val type: ParamType<T>,
    /**
     * Optional despite having no default. Without this, help text infers "required" from a null
     * default, which is wrong for pure filters like `--exclude` — they narrow results when given and
     * are simply absent otherwise.
     */
    val optional: Boolean = false,
    val deprecated: Boolean = false,
    val deprecatedMessage: String? = null,
) {
    fun render(tool: BuildTool): String = when (flag) {
        true -> tool.paramFlag(name)
        false -> tool.param(name, valuePlaceholder)
    }

    fun parse(value: String?): T =
        try {
            type.parse(value?.trim(), defaultValue)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("'$name': ${e.message}", e)
        }

    fun parseFrom(properties: Map<String, String?>): T =
        if (type is ParamType.FLAG) {
            @Suppress("UNCHECKED_CAST")
            (flagValue(properties) as T)
        } else {
            parse(properties[name])
        }

    /** Present without a value (`--preview`, `-Dpreview`) means on; `=true`/`=false` says which. */
    private fun flagValue(properties: Map<String, String?>): Boolean {
        if (!properties.containsKey(name)) return false
        val value = properties[name]?.trim()
        return when {
            value.isNullOrEmpty() || value.equals("true", ignoreCase = true) -> true
            value.equals("false", ignoreCase = true) -> false
            else -> throw IllegalArgumentException("'$name' is a flag: give it without a value, or =true / =false, not '$value'")
        }
    }

    fun parseRequiredFrom(properties: Map<String, String?>): T & Any =
        parseFrom(properties) ?: throw IllegalArgumentException("Missing required property '$name'")

    companion object {
        fun parseFormat(properties: Map<String, String?>): OutputFormat =
            OutputFormat.from(
                format = properties["format"] ?: if (properties["llm"]?.toBoolean() == true) "llm" else null,
            )
    }
}

data class UsageExample(
    val params: List<Pair<ParamDef<*>, String?>>,
) {
    fun render(goal: String, tool: BuildTool): String {
        val parts = params.map { (param, value) ->
            if (value == null) tool.paramFlag(param.name) else tool.param(param.name, value)
        }
        return (listOf(tool.command, tool.taskName(goal)) + parts).joinToString(" ")
    }
}

data class TaskDef(
    val goal: String,
    val description: String,
    val params: List<ParamDef<*>>,
    val requiresCompilation: Boolean,
    val category: TaskCategory,
    val legacyGradleTaskName: String? = null,
    val requiresTestCompilation: Boolean = false,
    val paramDefaultOverrides: Map<String, String> = emptyMap(),
    val aliases: List<String> = emptyList(),
    val examples: List<UsageExample> = emptyList(),
    /** What the task does to the project; see [TaskKind]. Only MUTATION tasks need [intent]. */
    val kind: TaskKind = TaskKind.QUERY,
    /** Short intent phrase for "I want to..." lists (e.g. "Change method parameters"). Required for MUTATION tasks. */
    val intent: String? = null,
    /** Brief explanation of what the task does for summaries (e.g. "add/remove/reorder params, updates call sites"). */
    val intentDetail: String? = null,
) {
    init {
        val paramNames = params.map { it.name }.toSet()
        for ((index, example) in examples.withIndex()) {
            val unknownParams = example.params.map { it.first.name }.filter { it !in paramNames }
            require(unknownParams.isEmpty()) {
                "Task '$goal' example #${index + 1} references unknown params: $unknownParams. Known: ${paramNames.sorted()}"
            }
        }
    }

    val gradleTaskName: String = goalToGradleTaskName(goal)

    /** Prose documentation for this task; see [TaskDocs]. */
    val doc: TaskDoc get() = TaskDocs.of(goal)
    val aliasGradleTaskNames: List<String> = aliases.map { goalToGradleTaskName(it) }

    fun effectiveDefault(param: ParamDef<*>): String? =
        paramDefaultOverrides[param.name] ?: param.defaultValue

    /** [param]'s value, with this task's own default when it has one: what its help says the default is. */
    @Suppress("UNCHECKED_CAST")
    fun <T> parse(param: ParamDef<T>, properties: Map<String, String?>): T {
        // A text param's type ignores its default, so a task's own default is applied here.
        if (param.type is ParamType.STRING && properties[param.name] == null) paramDefaultOverrides[param.name]?.let { return it as T }
        return param.copy(defaultValue = effectiveDefault(param)).parseFrom(properties)
    }

    /** The source set this task looks at: the option, else this task's own default, else all. */
    fun scope(properties: Map<String, String?>): no.f12.codenavigator.navigation.types.Scope =
        no.f12.codenavigator.navigation.types.Scope.parse(parse(TaskRegistry.SCOPE, properties))

    fun taskName(tool: BuildTool): String = tool.taskName(goal)

    fun usageHint(tool: BuildTool): String {
        val visibleParams = params.filter { !it.deprecated && it.name != "format" && it.name != "llm" }
        val parts = visibleParams.map { param ->
            val rendered = param.render(tool)
            if (param.defaultValue == null && !param.flag && !param.optional) rendered else "[$rendered]"
        }
        return "Usage: ${tool.command} ${taskName(tool)}${if (parts.isEmpty()) "" else " ${parts.joinToString(" ")}"}"
    }

    fun paramByName(name: String): ParamDef<*> =
        params.first { it.name == name }

    fun renderExamples(tool: BuildTool): List<String> =
        examples.map { "Usage: ${it.render(goal, tool)}" }

    fun deprecations(properties: Map<String, String?>): List<String> =
        params
            .filter { it.deprecated && properties.containsKey(it.name) }
            .mapNotNull { it.deprecatedMessage }

    fun warnUnsupportedProperties(availablePropertyNames: Set<String>): List<String> {
        val myParamNames = params.map { it.name }.toSet()
        val allCnavParamNames = TaskRegistry.ALL_TASKS.flatMap { it.params }.map { it.name }.toSet()
        val unsupported = availablePropertyNames
            .filter { it in allCnavParamNames && it !in myParamNames }
            .sorted()
        return unsupported.map { name ->
            "Parameter '$name' is not supported by task '$goal'.\n${usageHint(BuildTool.GRADLE)}"
        }
    }

    fun warnUnknownProperties(availablePropertyNames: Set<String>): List<String> {
        val allCnavParamNames = TaskRegistry.ALL_TASKS.flatMap { it.params }.map { it.name }.toSet()
        val unknown = availablePropertyNames
            .filter { it !in allCnavParamNames && !it.startsWith("org.gradle.") && !it.startsWith("android.") }
            .sorted()
        return unknown.map { name ->
            "Unknown parameter '$name' is not recognized by any code-navigator task.\n${usageHint(BuildTool.GRADLE)}"
        }
    }

    /**
     * Maven silently ignores a -D the goal doesn't declare, so a misremembered option (target-class on find-callers)
     * just vanishes. [given] is every property name passed; only names that are options of some other cnav task count.
     */
    fun misplacedParamWarning(given: Set<String>, tool: BuildTool): String? {
        val own = params.map { it.name }.toSet()
        val allCnav = TaskRegistry.ALL_TASKS.flatMap { it.params }.map { it.name }.toSet()
        val misplaced = given.filter { it in allCnav && it !in own }.sorted()
        if (misplaced.isEmpty()) return null
        val valid = params.filterNot { it.deprecated }.joinToString(" ") { tool.paramFlag(it.name) }
        return "Ignored ${misplaced.joinToString(", ") { tool.paramFlag(it) }}: not an option of ${tool.taskName(goal)}. Its options: $valid"
    }

    fun enhanceProperties(properties: Map<String, String?>): Map<String, String?> {
        val knownNames = params.map { it.name }.toSet()
        val unknown = properties.keys - knownNames
        require(unknown.isEmpty()) {
            "Task '$goal' received unknown properties: ${unknown.sorted()}. Known: ${knownNames.sorted()}"
        }
        val enhancedNames = params.filter { it.enhancePattern }.map { it.name }.toSet()
        return properties.mapValues { (key, value) ->
            if (value != null && key in enhancedNames) PatternEnhancer.enhance(value) else value
        }
    }

    companion object {
        fun goalToGradleTaskName(goal: String): String =
            "cnav" + goal.split("-").joinToString("") { it.replaceFirstChar { c -> c.uppercase() } }
    }
}

object TaskRegistry {

    // --- Shared parameter definitions ---

    val FORMAT = ParamDef("format", "json", "Output as machine-readable JSON", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val LLM = ParamDef("llm", "true", "Deprecated: use format=llm instead", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.BOOLEAN, deprecated = true, deprecatedMessage = "'llm' is deprecated. Use 'format=llm' instead (Gradle: format=llm, Maven: -Dformat=llm).", optional = true)
    val PATTERN = ParamDef("pattern", "<regex>", "Class/symbol name regex (camelCase-aware: MyService matches com.example.MyService)", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING)
    val CALL_PATTERN = ParamDef("pattern", "<regex>", "Class.method name regex (camelCase-aware: MyService.doWork matches com.example.MyService.doWork)", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING)
    val LEGACY_METHOD = ParamDef("method", "<regex>", "Deprecated: use pattern instead", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING, deprecated = true, deprecatedMessage = "'method' is deprecated for find-callers/find-callees. Use 'pattern' instead (Gradle: pattern=MyClass.myMethod, Maven: -Dpattern=MyClass.myMethod).")
    val METHOD = ParamDef("method", "<regex>", "Method name regex", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val DEPTH = ParamDef("depth", "<N>", "Same as maxdepth: how many levels of callers/callees to follow", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.INT, optional = true)
    val MAXDEPTH = ParamDef("maxdepth", "<N>", "Max call tree depth", flag = false, defaultValue = "3", enhancePattern = false, type = ParamType.INT)
    val MAX_IMPLEMENTORS = ParamDef("max-implementors", "<N>", "Max polymorphic implementors to expand per interface call site before collapsing the rest into a '+N more' note", flag = false, defaultValue = "5", enhancePattern = false, type = ParamType.INT)
    val PROJECTONLY = ParamDef("project-only", "false", "Hide JDK/stdlib/library classes (default: on)", flag = false, defaultValue = "true", enhancePattern = false, type = ParamType.BOOLEAN)
    val FILTER_SYNTHETIC = ParamDef("filter-synthetic", "false", "Set false to include synthetic methods (equals, hashCode, copy, componentN, etc.)", flag = false, defaultValue = "true", enhancePattern = false, type = ParamType.BOOLEAN)
    val TOP = ParamDef("top", "<N>", "Max results", flag = false, defaultValue = "50", enhancePattern = false, type = ParamType.INT)
    val MIN_METHODS = ParamDef("min-methods", "<N>", "Minimum eligible method count to include a class", flag = false, defaultValue = "0", enhancePattern = false, type = ParamType.INT)
    val MIN_TCC = ParamDef("min-tcc", "<0.0-1.0>", "Minimum Tight Class Cohesion to include a class", flag = false, defaultValue = "0.0", enhancePattern = false, type = ParamType.DOUBLE)
    val MAX_WMC = ParamDef("max-wmc", "<N>", "Maximum WMC (summed cyclomatic complexity) to include a class", flag = false, defaultValue = "${Int.MAX_VALUE}", enhancePattern = false, type = ParamType.INT)
    val MAX_CBO = ParamDef("max-cbo", "<N>", "Maximum CBO (coupling between objects) to include a class", flag = false, defaultValue = "${Int.MAX_VALUE}", enhancePattern = false, type = ParamType.INT)
    val OVER = ParamDef("over", "<N>", "Only show files over N lines", flag = false, defaultValue = "0", enhancePattern = false, type = ParamType.INT)
    val AFTER = ParamDef("after", "YYYY-MM-DD", "Only consider commits after this date", flag = false, defaultValue = "1 year ago", enhancePattern = false, type = ParamType.DATE)
    val NO_FOLLOW = ParamDef("no-follow", "", "Disable git rename tracking", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val MIN_REVS = ParamDef("min-revs", "<N>", "Min revisions to include", flag = false, defaultValue = "1", enhancePattern = false, type = ParamType.INT)

    // --- Task-specific parameter definitions ---

    val INCLUDETEST = ParamDef("include-test", "true", "Deprecated: test sources are now included by default. Use scope=prod to see only production code.", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.BOOLEAN, deprecated = true, deprecatedMessage = "'include-test' is deprecated. Test sources are now included by default. Use 'scope=prod' to see only production code.", optional = true)
    val PACKAGE = ParamDef("package", "<regex>", "Filter packages by regex", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val REVERSE = ParamDef("reverse", "true", "Show reverse dependencies", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.BOOLEAN, optional = true)
    val ROOT_PACKAGE = ParamDef("root-package", "<pkg>", "Deprecated: use package-filter instead. Only include packages under this prefix", flag = false, defaultValue = "all", enhancePattern = false, type = ParamType.STRING, deprecated = true, deprecatedMessage = "'root-package' is deprecated. Results are now automatically limited to classes in the project source sets. Use 'package-filter' to narrow further.")
    val PACKAGE_FILTER = ParamDef("package-filter", "<pkg>", "Only include packages under this prefix", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val MIN_EDGES = ParamDef("min-edges", "<N>", "Minimum total edges (internal+external) to include a package", flag = false, defaultValue = "0", enhancePattern = false, type = ParamType.INT)
    /**
     * A flag, not a value-taking option (breaking change in v0.1.118 — it previously required
     * `=true`). Kept as [ParamType.BOOLEAN] rather than [ParamType.FLAG] so Gradle's generated
     * `--no-fail-on-violation` can still switch off a `cnav-config.json` default; FLAG's
     * presence-means-true parse would read that as on.
     */
    val NO_COMPARE = ParamDef("no-compare", "true", "Don't compare with, or record to, the run history. By default analysis tasks keep their last 50 runs in .cnav/history and print what changed since the previous run (e.g. 'cycles 3 → 4 (+1)', with the specific cycles or violations that appeared or went away)", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val COMPARE_WITH = ParamDef("compare-with", "<N|age>", "Compare with an older stored run instead of the previous one: a run count (3 = three runs back) or an age (12h, 7d, 2w = the newest run at least that old)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val TREND = ParamDef("trend", "<window>", "Also show the trend: the value now, one window ago and two windows ago (a window of 7d shows now, 7 days ago and 14 days ago)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val FAIL_ON_VIOLATION = ParamDef("fail-on-violation", "", "Fail the build when violations exceed the configured threshold (no-fail-on-violation switches it back off)", flag = true, defaultValue = "false", enhancePattern = false, type = ParamType.BOOLEAN)
    val MAX_CYCLES = ParamDef("max-cycles", "<N>", "Max allowed cycles before failing the build (used with fail-on-violation)", flag = false, defaultValue = "0", enhancePattern = false, type = ParamType.INT)
    val MAX_VIOLATIONS = ParamDef("max-violations", "<N>", "Max allowed violations before failing the build (used with fail-on-violation)", flag = false, defaultValue = "0", enhancePattern = false, type = ParamType.INT)
    val MAX_FAN_IN = ParamDef("max-fan-in", "<N>", "Exclude ubiquitous types with fan-in above this threshold from move suggestions", flag = false, defaultValue = "10", enhancePattern = false, type = ParamType.INT)
    val MIN_GROUP_SIZE = ParamDef("min-group-size", "<N>", "Minimum number of classes in a structure group", flag = false, defaultValue = "2", enhancePattern = false, type = ParamType.INT)
    val INCLUDE_EXTERNAL = ParamDef("include-external", "true", "Include dependencies on classes outside the project", flag = false, defaultValue = "false", enhancePattern = false, type = ParamType.BOOLEAN)
    val DSM_DEPTH = ParamDef("dsm-depth", "<N>", "Package grouping depth", flag = false, defaultValue = "2", enhancePattern = false, type = ParamType.INT)
    val DSM_HTML = ParamDef("dsm-html", "<path>", "Write interactive HTML matrix to file", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val CYCLES = ParamDef("cycles", "true", "Show only cyclic dependencies with class-level edges", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.BOOLEAN, optional = true)
    val CYCLE = ParamDef("cycle", "<pkgA>,<pkgB>", "Show only the cycle between two specific packages", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val IMPACT_PATTERN = ParamDef("pattern", "<Class|Class.method>", "The class or method you are changing (simple class names are fine). Or give file + line", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val IMPACT_CHANGED_SINCE = ParamDef("changed-since", "<git-ref>", "Impact of every method changed since this git ref (committed or not), e.g. main for a review", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val IMPACT_ONLY = ParamDef("only", "endpoints|tests|entry-points|impacted|changed|effects", "Print only this list, one per line (JSON: an array), without markers: for scripts", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val IMPACT_VERBOSE = ParamDef("verbose", "true", "Also list every entry-point annotation that is checked for", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val IMPACT_DEPTH = ParamDef("depth", "<N>", "How many levels of callers to follow", flag = false, defaultValue = "5", enhancePattern = false, type = ParamType.INT)
    val POSITION_FILE = ParamDef("file", "<path>", "Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val POSITION_LINE = ParamDef("line", "<N>", "Line in file: the method or class declared or running there", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val OWNER_CLASS = ParamDef("owner-class", "<class>", "Class name or pattern — matches method call and field owners (camelCase-aware: MyService matches com.example.MyService)", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING, optional = true)
    val DECLARATION_KIND = ParamDef("kind", "all|class|function|property|typealias", "Restrict to a declaration kind: all (default), class (incl. interface/object/enum/annotation), function (incl. constructors), property, typealias", flag = false, defaultValue = "all", enhancePattern = false, type = ParamType.STRING)
    val FIELD = ParamDef("field", "<name>", "Field/property name — also finds getter/setter calls. Alone (no owner-class), searches every project class, incl. Kotlin top-level <File>Kt facades", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val TYPE = ParamDef("type", "<class>", "Find ALL references to a class: calls, fields, casts, signatures (camelCase-aware)", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING)
    val OUTSIDE_PACKAGE = ParamDef("outside-package", "<pkg>", "Exclude callers inside this package", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val FILTER = ParamDef("filter", "<regex>", "Only show results matching this regex", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val EXCLUDE = ParamDef("exclude", "<regex>", "Exclude results matching this regex", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val CLASSES_ONLY = ParamDef("classes-only", "true", "Show only unreferenced classes, skip dead methods", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.BOOLEAN, optional = true)
    val EXCLUDE_ANNOTATED = ParamDef("exclude-annotated", "<ann1>,<ann2>", "Exclude classes/methods bearing these annotations (simple names, comma-separated)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.LIST_STRING, optional = true)
    val SCOPE = ParamDef("scope", "all|prod|test", "Filter by source set: all, prod (production only), test (test only)", flag = false, defaultValue = "all", enhancePattern = false, type = ParamType.STRING)
    val PLAN_FILE = ParamDef("plan-file", "<path>", "JSON file with refactoring steps (simulates moves for analysis tasks, executes them for execute-plan)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val GROUP_BY = ParamDef("group-by", "none|file", "Group results: none (default, per-reference) or file (collapse to one line per source file with count)", flag = false, defaultValue = "none", enhancePattern = false, type = ParamType.STRING)
    val RAW = ParamDef("raw", "", "Show raw bytecode-level output without collapsing", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val INCLUDE_IMPLS = ParamDef("include-impls", "", "When target is an interface, also search usages of implementors", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val TREAT_AS_DEAD = ParamDef("treat-as-dead", "<name>", "Treat framework-annotated code as potentially dead (all frameworks protected by default). Available: ${FrameworkPresets.availablePresets().sorted().joinToString(", ")}. Use ALL to remove all framework protections.", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.LIST_STRING, optional = true)
    val BASELINE = ParamDef("baseline", "<path>", "Path to a previous dead JSON output file. Shows diff: removed, remaining, and new dead code since baseline.", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val MIN_CONFIDENCE = ParamDef("min-confidence", "high|medium|low", "Only show findings at or above this confidence level (high = strongest removal candidates, low = include framework-invoked maybes). Default: low (show all).", flag = false, defaultValue = "low", enhancePattern = false, type = ParamType.STRING)
    val INCLUDE_SUPPRESSED = ParamDef("include-suppressed", "", "Include findings annotated with @Suppress(\"unused\") (excluded by default)", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val DETAIL = ParamDef("detail", "true", "Show individual call details", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.BOOLEAN, optional = true)
    val COLLAPSE_LAMBDAS = ParamDef("collapse-lambdas", "false", "Set false to show lambda classes separately", flag = false, defaultValue = "true", enhancePattern = false, type = ParamType.BOOLEAN)
    val MIN_SHARED_REVS = ParamDef("min-shared-revs", "<N>", "Min shared commits", flag = false, defaultValue = "5", enhancePattern = false, type = ParamType.INT)
    val MIN_COUPLING = ParamDef("min-coupling", "<N>", "Min coupling degree %", flag = false, defaultValue = "30", enhancePattern = false, type = ParamType.INT)
    val MAX_CHANGESET_SIZE = ParamDef("max-changeset-size", "<N>", "Skip commits touching more files", flag = false, defaultValue = "30", enhancePattern = false, type = ParamType.INT)
    val METRICS_TOP = ParamDef("top", "<N>", "Max results per section", flag = false, defaultValue = "5", enhancePattern = false, type = ParamType.INT)
    val SECTION = ParamDef("section", "<name>", "Help section: install, setup, workflow, questions, interpretation, schemas, extraction, recommendations, refactor, getting-started, skill", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val TOPIC = ParamDef("topic", "<name>", "Philosophy topic: hexagonal, tttd, fakes, manual-di", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val HELP_TASK = ParamDef("task", "<goal>", "Full documentation for one task: parameters, examples, JSON schema, interpretation, caveats", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val JAR = ParamDef("jar", "<path-or-artifact>", "Scan a JAR file instead of project classes. Value: file path or artifact coordinate (group:name)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val REF = ParamDef("ref", "<git-ref>", "Git ref to compare against (branch, tag, or commit SHA)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val STRING_PATTERN = ParamDef("pattern", "<regex>", "Regex to match against string constant values", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val METHODS = ParamDef("methods", "true", "Deprecated: class, method, and field annotations are all searched by default now", flag = false, defaultValue = "false", enhancePattern = false, type = ParamType.BOOLEAN, deprecated = true, deprecatedMessage = "'methods' is deprecated. All targets (class, method, field) are searched by default now. Use 'target=class,method,field' to filter to specific targets.")
    val TARGET = ParamDef("target", "class,method,field", "Annotation targets to search (default: all)", flag = false, defaultValue = "class,method,field", enhancePattern = false, type = ParamType.LIST_STRING)
    val CONTEXT_MAXDEPTH = ParamDef("maxdepth", "<N>", "Max call tree depth (default: 2)", flag = false, defaultValue = "2", enhancePattern = false, type = ParamType.INT)
    val TARGET_PATTERN = ParamDef("pattern", "<Class.method>", "Class.method, as for find-callers (simple class names are resolved from the sources). Alternative to target-class + method", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val RENAME_CLASS = ParamDef("target-class", "<fqcn>", "Fully qualified class name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val RENAME_METHOD = ParamDef("method", "<name>", "Method name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val RENAME_PARAM = ParamDef("param", "<name>", "Current parameter name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val RENAME_PROPERTY = ParamDef("property", "<name>", "Current property name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val RENAME_NEW_NAME = ParamDef("new-name", "<name>", "New name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val MOVE_TESTS = ParamDef("move-tests", "true", "Also move tests that mirror the moved class's package (FooTest, FooTests, FooIT, FooSpec in the same package)", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val PREVIEW = ParamDef("preview", "true", "Preview changes without writing to source files", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val CHANGE_SIG_PARAMS = ParamDef("params", "<params>", "New parameter list (e.g. \"limit: Int, offset: Int, query: String\")", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val CHANGE_SIG_DEFAULTS = ParamDef("defaults", "<defaults>", "Default values for new params at call sites (e.g. \"query=\\\"\\\"\") comma-separated name=value pairs", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val MIN_TOKENS = ParamDef("min-tokens", "<N>", "Minimum duplicate token sequence length", flag = false, defaultValue = "50", enhancePattern = false, type = ParamType.INT)
    val MOVE_FROM = ParamDef("from", "<fqcn>", "Fully qualified class name to move/rename", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val MOVE_TO = ParamDef("to", "<fqcn>", "Target fully qualified class name", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val FROM_FILE = ParamDef("from-file", "<path>", "Relative path to the source file to move (e.g. src/main/kotlin/com/example/Foo.kt)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val FROM_PACKAGE = ParamDef("from-package", "<pkg>", "Source package (dot-separated)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val TO_PACKAGE = ParamDef("to-package", "<pkg>", "Target package (dot-separated)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val PORTS = ParamDef("ports", "<regex>", "Regex matching port interface names (hexagonal boundaries that get faked in tests, e.g. .*Repository|.*Client)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val COUPLING_SUBJECT = ParamDef("subject", "tests|adapters|both", "Who's checked for calling a port directly instead of through the domain service that owns it: tests (default, the original TTTD check), adapters (a driving adapter — a route/controller, not a service-tier class — calling a port WRITE method directly, meaning that write's orchestration has nowhere to live but the adapter), or both", flag = false, defaultValue = "tests", enhancePattern = false, type = ParamType.STRING)
    val WRITE_METHODS = ParamDef("write-methods", "<Iface.method1>,<Iface.method2>", "Force these port methods (simple-interface-name.method, comma-separated) to be treated as writes for subject=adapters, overriding the name-heuristic (add/update/delete/save/create/insert/remove/finalize/migrate/... prefixes)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.LIST_STRING, optional = true)
    val READ_METHODS = ParamDef("read-methods", "<Iface.method1>,<Iface.method2>", "Force these port methods (simple-interface-name.method, comma-separated) to be treated as reads for subject=adapters, overriding the name-heuristic", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.LIST_STRING, optional = true)
    val AFFINITY_THRESHOLD = ParamDef("threshold", "<N>", "Max number of consumer domains to still count as single-owner", flag = false, defaultValue = "1", enhancePattern = false, type = ParamType.INT)
    val RING_MODE = ParamDef("mode", "removed", "REMOVED: rings has no modes. Both former modes (emergent, package) computed topological depth, not hexagonal rings. Passing this now fails with an explanation rather than silently analysing something else.", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val BOOTSTRAP_CONFIG = ParamDef("bootstrap-config", "true", "Generate a starting cnav-config.json based on emergent ring analysis — best-effort suggestions meant to be reviewed and tweaked before use", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)
    val DOMAIN = ParamDef("domain", "<regex>", "Regex naming the domain classes to check. Default: ring 0 as rings computes it — pass this when rings cannot produce a layered hexagon for the project (e.g. \"\\\\.domain\\\\.|\\\\.model\\\\.\")", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val AMBIENT_CATEGORIES = ParamDef("categories", "clock,random,env,io", "Which kinds of ambient input to check for (comma-separated). Default: all four", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.LIST_STRING, optional = true)
    val CONVERGE_MODE = ParamDef("mode", "intersect|risk", "Analysis mode: intersect (default, cross-references cycles/rings/change-coupling for a ranked ACT NOW/LATENT/MISSING ABSTRACTION list) or risk (change-frequency x complexity x coupling ranking)", flag = false, defaultValue = "intersect", enhancePattern = false, type = ParamType.STRING)

    val PATH_FROM = ParamDef("from", "<regex>", "Entry-point method regex (Class.method, camelCase-aware). Combine with from-annotation to keep only methods matching both", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING, optional = true)
    val PATH_FROM_ANNOTATION = ParamDef("from-annotation", "<regex>", "Treat methods carrying a matching annotation as entry points (e.g. PostMapping|DeleteMapping); method-level annotations only", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val PATH_TO = ParamDef("to", "<regex>", "Target method regex (Class.method, camelCase-aware); library methods allowed", flag = false, defaultValue = null, enhancePattern = true, type = ParamType.STRING)
    val GUARD = ParamDef("guard", "<regex>", "Report only paths that skip this check: a method counts as guarded when its name or an annotation on it or its class matches, or it calls a match within guard-depth calls", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val GUARD_DEPTH = ParamDef("guard-depth", "<N>", "How many calls deep a method may reach the guard and still count as guarded (1 = calls it directly, 0 = only methods matching the guard themselves)", flag = false, defaultValue = "1", enhancePattern = false, type = ParamType.INT)
    val PATH_MAXDEPTH = ParamDef("maxdepth", "<N>", "Max calls along a path", flag = false, defaultValue = "8", enhancePattern = false, type = ParamType.INT)
    val PATH_TOP = ParamDef("top", "<N>", "Max entry points listed", flag = false, defaultValue = "50", enhancePattern = false, type = ParamType.INT)

    val BRANCHES = ParamDef("branches", "true", "Show the branches (if/else, when, try/catch, ?:, loops, return/throw) each call sits in, with their conditions, read from Kotlin source", flag = false, defaultValue = "false", enhancePattern = false, type = ParamType.BOOLEAN)

    val FORMAT_PARAMS = listOf(FORMAT)
    val SOURCE_SET_PARAMS = listOf(SCOPE)
    val PLAN_PARAMS = listOf(PLAN_FILE)
    val COMPARE_PARAMS = listOf(NO_COMPARE, COMPARE_WITH, TREND)

    // --- Task definitions ---

    val LIST_CLASSES = TaskDef(
        goal = "list-classes",
        description = "List all classes in the project",
        params = FORMAT_PARAMS + listOf(PATTERN, JAR) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(PATTERN to "Service")),
            UsageExample(listOf(JAR to "/path/to/lib.jar")),
            UsageExample(listOf(JAR to "com.example:my-lib")),
        ),
    )

    val FIND_CLASS = TaskDef(
        goal = "find-class",
        description = "Find classes matching a regex pattern",
        params = FORMAT_PARAMS + PATTERN + listOf(JAR) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PATTERN to "Service")),
            UsageExample(listOf(PATTERN to "\".*Reset.*\"")),
            UsageExample(listOf(PATTERN to "\"domain\\\\..*\"")),
            UsageExample(listOf(PATTERN to "Service", JAR to "/path/to/lib.jar")),
        ),
    )

    val FIND_SYMBOL = TaskDef(
        goal = "find-symbol",
        description = "Find methods and fields matching a regex pattern",
        params = FORMAT_PARAMS + listOf(PATTERN, JAR) + SOURCE_SET_PARAMS + listOf(INCLUDETEST),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PATTERN to "resetPassword")),
            UsageExample(listOf(PATTERN to "\".*Service.*\"")),
            UsageExample(listOf(PATTERN to "\"find.*\"")),
            UsageExample(listOf(PATTERN to "find", JAR to "com.example:my-lib")),
        ),
    )

    val FIND_DECLARATION = TaskDef(
        goal = "find-declaration",
        description = "Find Kotlin declarations by pattern and report their exact source boundaries (lines, columns, offsets) via the compiler PSI",
        params = FORMAT_PARAMS + listOf(PATTERN, DECLARATION_KIND) + SOURCE_SET_PARAMS,
        requiresCompilation = false,
        category = TaskCategory.SOURCE,
        examples = listOf(
            UsageExample(listOf(PATTERN to "OrderService")),
            UsageExample(listOf(PATTERN to "OrderService.place")),
            UsageExample(listOf(PATTERN to "\"OrderService\\\\..*\"", DECLARATION_KIND to "function")),
            UsageExample(listOf(PATTERN to "placeOrder", SCOPE to "prod")),
        ),
    )

    val CLASS_DETAIL = TaskDef(
        goal = "class-detail",
        description = "Show detailed class information (methods, fields, interfaces)",
        params = FORMAT_PARAMS + PATTERN + listOf(JAR) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        legacyGradleTaskName = "cnavClass",
        examples = listOf(
            UsageExample(listOf(PATTERN to "ResetPasswordService")),
            UsageExample(listOf(PATTERN to "\".*Client\"")),
            UsageExample(listOf(PATTERN to "\"domain\\\\.DomainError\"")),
            UsageExample(listOf(PATTERN to "MyClient", JAR to "com.example:client-sdk")),
        ),
    )

    val FIND_CALLERS = TaskDef(
        goal = "find-callers",
        description = "Full call hierarchy: find all callers of a method, recursively",
        params = FORMAT_PARAMS + listOf(CALL_PATTERN, LEGACY_METHOD, MAXDEPTH, DEPTH, PROJECTONLY, FILTER_SYNTHETIC, SCOPE),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        legacyGradleTaskName = "cnavCallers",
        examples = listOf(
            UsageExample(listOf(CALL_PATTERN to "resetPassword", MAXDEPTH to "3")),
            UsageExample(listOf(CALL_PATTERN to "\".*Service\\\\.find.*\"", MAXDEPTH to "5")),
            UsageExample(listOf(CALL_PATTERN to "\"Repo\\\\.save\"", MAXDEPTH to "5", PROJECTONLY to "true")),
        ),
    )

    val IMPACT = TaskDef(
        goal = "impact",
        description = "Change impact of classes or methods (or everything changed since a git ref): every method that calls or references them, through every level, with the entry points it reaches and the tests to run",
        params = FORMAT_PARAMS + listOf(IMPACT_PATTERN, POSITION_FILE, POSITION_LINE, IMPACT_CHANGED_SINCE, IMPACT_DEPTH, SCOPE, IMPACT_VERBOSE, IMPACT_ONLY),
        requiresCompilation = true,
        requiresTestCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(IMPACT_PATTERN to "Person.actionsOn")),
            UsageExample(listOf(IMPACT_PATTERN to "Person", IMPACT_DEPTH to "3")),
            UsageExample(listOf(POSITION_FILE to "src/main/kotlin/com/example/Person.kt", POSITION_LINE to "35")),
            UsageExample(listOf(IMPACT_CHANGED_SINCE to "main")),
            UsageExample(listOf(IMPACT_CHANGED_SINCE to "main", IMPACT_ONLY to "endpoints")),
        ),
    )

    val FIND_CALLEES = TaskDef(
        goal = "find-callees",
        description = "Full call hierarchy: find all methods called by a method, recursively",
        params = FORMAT_PARAMS + listOf(CALL_PATTERN, LEGACY_METHOD, MAXDEPTH, DEPTH, PROJECTONLY, FILTER_SYNTHETIC, SCOPE, MAX_IMPLEMENTORS, BRANCHES),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        legacyGradleTaskName = "cnavCallees",
        examples = listOf(
            UsageExample(listOf(CALL_PATTERN to "resetPassword", MAXDEPTH to "3")),
            UsageExample(listOf(CALL_PATTERN to "\".*Controller\\\\.handle.*\"", MAXDEPTH to "5")),
            UsageExample(listOf(CALL_PATTERN to "\"Service\\\\.create\"", MAXDEPTH to "5", PROJECTONLY to "true")),
            UsageExample(listOf(CALL_PATTERN to "\"Repository\\\\.save\"", MAX_IMPLEMENTORS to "10")),
            UsageExample(listOf(CALL_PATTERN to "\"OrderService\\\\.place\"", MAXDEPTH to "2", BRANCHES to "true")),
        ),
    )

    val CALL_PATHS = TaskDef(
        goal = "call-paths",
        description = "Call paths from entry points to a target method; with guard, only the paths that skip the check",
        params = FORMAT_PARAMS + listOf(PATH_FROM, PATH_FROM_ANNOTATION, PATH_TO, GUARD, GUARD_DEPTH, PATH_MAXDEPTH, PATH_TOP, PROJECTONLY, SCOPE, BRANCHES),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PATH_FROM to "\"Controller\\\\.\"", PATH_TO to "\"UserRepository\\\\.delete\"")),
            UsageExample(listOf(PATH_FROM_ANNOTATION to "\"PostMapping|DeleteMapping\"", PATH_TO to "\"UserRepository\\\\.delete\"", GUARD to "\"authorize|PreAuthorize\"")),
            UsageExample(listOf(PATH_FROM to "\"Routes\\\\.\"", PATH_TO to "\"PaymentGateway\\\\.charge\"", GUARD to "requireRole", GUARD_DEPTH to "2", SCOPE to "prod")),
            UsageExample(listOf(PATH_FROM to "\"Controller\\\\.\"", PATH_TO to "\"Repo\\\\.delete\"", BRANCHES to "true")),
        ),
    )

    val FIND_INTERFACES = TaskDef(
        goal = "find-interfaces",
        description = "Find implementations of an interface",
        params = FORMAT_PARAMS + listOf(PATTERN) + SOURCE_SET_PARAMS + listOf(INCLUDETEST),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        legacyGradleTaskName = "cnavInterfaces",
        examples = listOf(
            UsageExample(listOf(PATTERN to "Repository")),
            UsageExample(listOf(PATTERN to "\".*Client\"")),
            UsageExample(listOf(PATTERN to "\"services\\\\.interfaces\\\\..*\"")),
            UsageExample(listOf(PATTERN to "Repository", SCOPE to "test")),
        ),
    )

    val TYPE_HIERARCHY = TaskDef(
        goal = "type-hierarchy",
        description = "Show type hierarchy (supertypes upward, implementors downward)",
        params = FORMAT_PARAMS + listOf(PATTERN, PROJECTONLY) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PATTERN to "Service")),
            UsageExample(listOf(PATTERN to "\".*Repository\"")),
            UsageExample(listOf(PATTERN to "\"domain\\\\..*\"", PROJECTONLY to "true")),
        ),
    )

    val PACKAGE_DEPS = TaskDef(
        goal = "package-deps",
        description = "Show package-level dependencies",
        params = FORMAT_PARAMS + listOf(PACKAGE, PROJECTONLY, REVERSE) + SOURCE_SET_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        legacyGradleTaskName = "cnavDeps",
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(PACKAGE to "services")),
            UsageExample(listOf(PACKAGE to "\"ktor\\\\.routes\"")),
            UsageExample(listOf(REVERSE to "true")),
            UsageExample(listOf(PACKAGE to "domain", REVERSE to "true")),
            UsageExample(listOf(PROJECTONLY to "true")),
        ),
    )

    val WHY_DEPENDS = TaskDef(
        goal = "why-depends",
        description = "Show why one package depends on another at class level",
        params = FORMAT_PARAMS + listOf(FROM_PACKAGE, TO_PACKAGE) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(FROM_PACKAGE to "com.example.api", TO_PACKAGE to "com.example.db")),
        ),
    )

    val DSM = TaskDef(
        goal = "dsm",
        description = "Generate Dependency Structure Matrix",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, INCLUDE_EXTERNAL, DSM_DEPTH, DSM_HTML, CYCLES, CYCLE, ROOT_PACKAGE) + SOURCE_SET_PARAMS + PLAN_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(PACKAGE_FILTER to "com.example.api", DSM_DEPTH to "3")),
            UsageExample(listOf(INCLUDE_EXTERNAL to "true", PACKAGE_FILTER to "com.example")),
            UsageExample(listOf(DSM_HTML to "build/dsm.html")),
            UsageExample(listOf(CYCLES to "true")),
            UsageExample(listOf(CYCLE to "api,service")),
        ),
    )

    val CYCLE_DETECTION = TaskDef(
        goal = "cycles",
        description = "Detect dependency cycles using Tarjan's SCC algorithm. Supports fail-on-violation for CI gating.",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, INCLUDE_EXTERNAL, DSM_DEPTH, ROOT_PACKAGE, FAIL_ON_VIOLATION, MAX_CYCLES) + SOURCE_SET_PARAMS + PLAN_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(PACKAGE_FILTER to "com.example", DSM_DEPTH to "3")),
            UsageExample(listOf(FAIL_ON_VIOLATION to null, MAX_CYCLES to "0")),
        ),
    )

    val SIMULATE_MOVE = TaskDef(
        goal = "simulate-move",
        description = "Predict cycle impact of moving a class to a different package without modifying code",
        params = FORMAT_PARAMS + listOf(TYPE, TO_PACKAGE, PACKAGE_FILTER, DSM_DEPTH, ROOT_PACKAGE) + SOURCE_SET_PARAMS + PLAN_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(TYPE to "RedisCache", TO_PACKAGE to "com.example.infrastructure")),
        ),
    )

    val FIND_USAGES = TaskDef(
        goal = "find-usages",
        description = "Find project references to types, methods, and fields/properties",
        params = FORMAT_PARAMS + listOf(OWNER_CLASS, METHOD, FIELD, TYPE, POSITION_FILE, POSITION_LINE, OUTSIDE_PACKAGE, FILTER_SYNTHETIC, SCOPE, GROUP_BY, RAW, INCLUDE_IMPLS),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        legacyGradleTaskName = "cnavUsages",
        examples = listOf(
            UsageExample(listOf(OWNER_CLASS to "kotlinx.datetime.LocalDate", METHOD to "getMonthNumber")),
            UsageExample(listOf(OWNER_CLASS to "kotlinx.datetime.Clock")),
            UsageExample(listOf(OWNER_CLASS to "com.example.Config", FIELD to "timeout")),
            UsageExample(listOf(FIELD to "RATE_LIMIT_PUBLIC")),
            UsageExample(listOf(TYPE to "kotlinx.datetime.Instant")),
            UsageExample(listOf(TYPE to "kotlinx.datetime.Instant", OUTSIDE_PACKAGE to "com.example.datetime")),
            UsageExample(listOf(TYPE to "com.example.SignatureContext", GROUP_BY to "file")),
        ),
    )

    val RANK = TaskDef(
        goal = "rank",
        description = "Rank types by importance (PageRank on call graph)",
        params = FORMAT_PARAMS + listOf(TOP, PROJECTONLY, COLLAPSE_LAMBDAS, SCOPE),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(TOP to "20")),
            UsageExample(listOf(PROJECTONLY to "false")),
        ),
    )

    val DEAD = TaskDef(
        goal = "dead",
        description = "Detect dead code (unreferenced classes and methods)",
        params = FORMAT_PARAMS + listOf(FILTER, EXCLUDE, CLASSES_ONLY, EXCLUDE_ANNOTATED, SCOPE, TREAT_AS_DEAD, BASELINE, MIN_CONFIDENCE, INCLUDE_SUPPRESSED) + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        requiresTestCompilation = true,
        paramDefaultOverrides = mapOf("scope" to "prod"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(FILTER to "\"service\"")),
            UsageExample(listOf(EXCLUDE to "\"Main|Test|Application\"")),
            UsageExample(listOf(EXCLUDE to "\"com\\\\.example\\\\.grpc\"")),
            UsageExample(listOf(CLASSES_ONLY to "true")),
            UsageExample(listOf(EXCLUDE_ANNOTATED to "\"RestController,Scheduled\"")),
            UsageExample(listOf(SCOPE to "prod")),
            UsageExample(listOf(TREAT_AS_DEAD to "spring")),
        UsageExample(listOf(TREAT_AS_DEAD to "ALL")),
        UsageExample(listOf(BASELINE to "build/cnav/dead-baseline.json")),
        UsageExample(listOf(MIN_CONFIDENCE to "high")),
        UsageExample(listOf(INCLUDE_SUPPRESSED to "true")),
        ),
    )

    val HOTSPOTS = TaskDef(
        goal = "hotspots",
        description = "Rank files by change frequency",
        params = FORMAT_PARAMS + listOf(AFTER, MIN_REVS, TOP, NO_FOLLOW, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.GIT_HISTORY,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(AFTER to "2024-01-01", MIN_REVS to "5", TOP to "20")),
        ),
    )

    val CHURN = TaskDef(
        goal = "churn",
        description = "Show code churn (lines added/deleted per file)",
        params = FORMAT_PARAMS + listOf(AFTER, TOP, NO_FOLLOW, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.GIT_HISTORY,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(AFTER to "2024-06-01", TOP to "30")),
        ),
    )

    val CODE_AGE = TaskDef(
        goal = "code-age",
        description = "Show time since last modification per file",
        params = FORMAT_PARAMS + listOf(AFTER, TOP, NO_FOLLOW, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.GIT_HISTORY,
        legacyGradleTaskName = "cnavAge",
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(AFTER to "2023-01-01", TOP to "20")),
        ),
    )

    val AUTHORS = TaskDef(
        goal = "authors",
        description = "Show number of distinct contributors per file",
        params = FORMAT_PARAMS + listOf(AFTER, MIN_REVS, TOP, NO_FOLLOW, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.GIT_HISTORY,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(MIN_REVS to "3", TOP to "20")),
        ),
    )

    val COUPLING = TaskDef(
        goal = "coupling",
        description = "Find files that change together (temporal coupling)",
        params = FORMAT_PARAMS + listOf(AFTER, MIN_SHARED_REVS, MIN_COUPLING, MAX_CHANGESET_SIZE, TOP, NO_FOLLOW, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.GIT_HISTORY,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(MIN_SHARED_REVS to "10", MIN_COUPLING to "50")),
        ),
    )

    val COMPLEXITY = TaskDef(
        goal = "complexity",
        description = "Show fan-in/fan-out complexity per class",
        params = FORMAT_PARAMS + listOf(PATTERN, PROJECTONLY, DETAIL, COLLAPSE_LAMBDAS, TOP, SCOPE) + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(PATTERN to "Service")),
            UsageExample(listOf(PATTERN to "\".*Controller\"", PROJECTONLY to "false")),
            UsageExample(listOf(PATTERN to "\"domain\\\\..*\"", DETAIL to "true")),
        ),
    )

    val CLASS_METRICS = TaskDef(
        goal = "class-metrics",
        description = "Per-class cohesion (TCC/LCC) and complexity (WMC/CBO/DIT) metrics",
        params = FORMAT_PARAMS + listOf(MIN_METHODS, MIN_TCC, MAX_WMC, MAX_CBO) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(MIN_METHODS to "5")),
            UsageExample(listOf(MIN_TCC to "0.0", MAX_WMC to "20")),
        ),
    )

    val METRICS = TaskDef(
        goal = "metrics",
        description = "Quick project health snapshot: classes, packages, fan-in/out, cycles, dead code, hotspots",
        params = FORMAT_PARAMS + listOf(AFTER, METRICS_TOP, NO_FOLLOW, PACKAGE_FILTER, INCLUDE_EXTERNAL, EXCLUDE_ANNOTATED, TREAT_AS_DEAD, ROOT_PACKAGE) + SOURCE_SET_PARAMS + PLAN_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(METRICS_TOP to "10", AFTER to "2024-01-01")),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
        ),
    )

    val HELP = TaskDef(
        goal = "help",
        description = "List every task and its options; task=<goal> documents one task in full",
        params = listOf(HELP_TASK),
        requiresCompilation = false,
        category = TaskCategory.HELP,
        examples = listOf(
            UsageExample(emptyList()),
        ),
    )

    val AGENT_HELP = TaskDef(
        goal = "agent-help",
        description = "Show workflow guidance for AI coding agents",
        params = listOf(SECTION, TOPIC, HELP_TASK),
        requiresCompilation = false,
        category = TaskCategory.HELP,
        examples = listOf(
            UsageExample(emptyList()),
        ),
    )

    val FIND_STRING_CONSTANT = TaskDef(
        goal = "find-string-constant",
        description = "Search string constants in compiled code matching a regex",
        params = FORMAT_PARAMS + STRING_PATTERN + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(STRING_PATTERN to "\"http://\"")),
            UsageExample(listOf(STRING_PATTERN to "\"SELECT.*FROM\"")),
            UsageExample(listOf(STRING_PATTERN to "\"password|secret|key\"")),
        ),
    )

    val ANNOTATIONS = TaskDef(
        goal = "annotations",
        description = "Find classes, methods, and fields by annotation pattern",
        params = FORMAT_PARAMS + listOf(PATTERN, METHODS, TARGET) + SOURCE_SET_PARAMS + listOf(INCLUDETEST),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PATTERN to "RestController")),
            UsageExample(listOf(PATTERN to "\".*Mapping\"")),
            UsageExample(listOf(PATTERN to "Inject", TARGET to "field")),
        ),
    )

    val CONFIG_HELP = TaskDef(
        goal = "config-help",
        description = "Show configuration reference for all parameters",
        params = emptyList(),
        requiresCompilation = false,
        category = TaskCategory.HELP,
        legacyGradleTaskName = "cnavHelpConfig",
        examples = listOf(
            UsageExample(emptyList()),
        ),
    )

    val EFFECTS_PATTERN = IMPACT_PATTERN.copy(description = "The method (Class.method) whose effects to list, or a class for all its methods. Or give file + line")
    val EFFECTS_CHANGED_SINCE = IMPACT_CHANGED_SINCE.copy(description = "Effects of every method changed since this git ref (committed or not), e.g. main for a review")
    val EFFECTS_MAXDEPTH = ParamDef("maxdepth", "<N>", "How deep to follow project methods", flag = false, defaultValue = "10", enhancePattern = false, type = ParamType.INT)
    val INCLUDE_READS = ParamDef("include-reads", "", "Also list database reads", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)

    val EFFECTS = TaskDef(
        goal = "effects",
        description = "A method's side effects in the order they happen (DB writes, commits, HTTP calls, events, the project's own), with the lambdas, branches and loops they run in",
        params = FORMAT_PARAMS + listOf(EFFECTS_PATTERN, POSITION_FILE, POSITION_LINE, EFFECTS_CHANGED_SINCE, EFFECTS_MAXDEPTH, INCLUDE_READS, SCOPE),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("scope" to "prod"),
        examples = listOf(
            UsageExample(listOf(EFFECTS_PATTERN to "OrderService.approve")),
            UsageExample(listOf(EFFECTS_CHANGED_SINCE to "main", FORMAT to "llm")),
        ),
    )

    val SPANS = ParamDef("spans", "<path>", "The spans of a test run under the OpenTelemetry Java agent: a file or a directory (OTLP JSON, e.g. the logging-otlp exporter's output captured in the test reports)", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING)
    val COVERAGE = ParamDef("coverage", "<path>", "The tests' JaCoCo XML report (jacocoTestReport): says which methods ran", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)

    val EFFECTS_OBSERVED = TaskDef(
        goal = "effects-observed",
        description = "The static effects of every method next to what a test run saw them do (OpenTelemetry spans) and which methods the tests ran (JaCoCo)",
        params = FORMAT_PARAMS + listOf(SPANS, COVERAGE, SCOPE),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("scope" to "prod"),
        examples = listOf(
            UsageExample(listOf(SPANS to "spans.jsonl")),
            UsageExample(listOf(SPANS to "build/test-results/test", COVERAGE to "build/reports/jacoco/test/jacocoTestReport.xml", FORMAT to "llm")),
        ),
    )

    val DECISIONS_PATTERN = IMPACT_PATTERN.copy(description = "The entry point (Class.method), or a class for all its methods. Or give file + line")
    val DECISIONS_MAXDEPTH = EFFECTS_MAXDEPTH
    val DECISIONS_ONLY = ParamDef("only", "candidates", "Print only the branches worth a look, without the trees", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)

    val DECISIONS = TaskDef(
        goal = "decisions",
        description = "Where a use case is decided: an entry point's branches and the calls that cross a ring (IN, OUT, through a PORT), with the arm each call sits in",
        params = FORMAT_PARAMS + listOf(DECISIONS_PATTERN, POSITION_FILE, POSITION_LINE, DECISIONS_MAXDEPTH, DECISIONS_ONLY, SCOPE),
        paramDefaultOverrides = mapOf("scope" to "prod"),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(DECISIONS_PATTERN to "OrderController.submit")),
            UsageExample(listOf(DECISIONS_PATTERN to "AppKt", DECISIONS_ONLY to "candidates")),
        ),
    )

    val ENTRY_POINTS_PATTERN = ParamDef("pattern", "<name>", "Only these, with their choices listed: part of a route (POST /orders), a class, or any Class.method", flag = false, defaultValue = null, enhancePattern = false, type = ParamType.STRING, optional = true)
    val ENTRY_POINTS_MAXDEPTH = EFFECTS_MAXDEPTH.copy(defaultValue = "50")
    val ENTRY_POINTS_ALL = ParamDef("all", "true", "Also list the entry points that change nothing", flag = true, defaultValue = null, enhancePattern = false, type = ParamType.FLAG)

    val ENTRY_POINTS = TaskDef(
        goal = "entry-points",
        description = "Every entry point with the choices that decide whether it changes something, split by where they are made (way in, core, way out), and the systems it changes",
        params = FORMAT_PARAMS + listOf(ENTRY_POINTS_PATTERN, ENTRY_POINTS_MAXDEPTH, ENTRY_POINTS_ALL, TOP, SCOPE),
        paramDefaultOverrides = mapOf("scope" to "prod"),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(ENTRY_POINTS_PATTERN to "/orders")),
            UsageExample(listOf(ENTRY_POINTS_PATTERN to "OrderController.submit")),
        ),
    )

    val VERSION = TaskDef(
        goal = "version",
        description = "Show the installed version and every task with its options (for agents checking what exists)",
        params = FORMAT_PARAMS,
        requiresCompilation = false,
        category = TaskCategory.HELP,
        examples = listOf(
            UsageExample(listOf(FORMAT to "llm")),
        ),
    )

    val CHANGED_SINCE = TaskDef(
        goal = "changed-since",
        description = "Show blast radius of changes since a git ref (changed classes and their callers)",
        params = FORMAT_PARAMS + listOf(REF, PROJECTONLY) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.HYBRID,
        examples = listOf(
            UsageExample(listOf(REF to "main")),
            UsageExample(listOf(REF to "v1.2.0")),
            UsageExample(listOf(REF to "HEAD~5")),
        ),
    )

    val CONTEXT = TaskDef(
        goal = "context",
        description = "Gather full context for a class: detail, callers, callees, interfaces",
        params = FORMAT_PARAMS + listOf(PATTERN, CONTEXT_MAXDEPTH, PROJECTONLY, FILTER_SYNTHETIC, SCOPE),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PATTERN to "ResetPasswordService")),
            UsageExample(listOf(PATTERN to "\".*Controller\"", CONTEXT_MAXDEPTH to "3")),
            UsageExample(listOf(PATTERN to "MyService", FORMAT to "json")),
        ),
    )

    val DISTANCE = TaskDef(
        goal = "distance",
        description = "Compute structural distance between coupled packages",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, INCLUDE_EXTERNAL, DSM_DEPTH, TOP) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("top" to "all"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(TOP to "20")),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
        ),
    )

    val STRENGTH = TaskDef(
        goal = "strength",
        description = "Classify integration strength of inter-package dependencies",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, INCLUDE_EXTERNAL, DSM_DEPTH, TOP) + SOURCE_SET_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("top" to "all", "dsm-depth" to "0"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(TOP to "20")),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
        ),
    )

    val COHESION = TaskDef(
        goal = "cohesion",
        description = "Score package cohesion: ratio of internal to total class dependencies per package. Edges into a parent or child package count as internal (as in move-suggest). Also scores each package within its feature (the first package below the project root) and each feature as a whole; a package weak alone but cohesive within its feature is LAYERED, not REVIEW",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, TOP, MIN_EDGES) + SOURCE_SET_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("top" to "all"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(TOP to "10")),
            UsageExample(listOf(MIN_EDGES to "5")),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
        ),
    )

    val MOVE_SUGGEST = TaskDef(
        goal = "move-suggest",
        description = "Suggest misplaced classes based on dependency gravity — classes with more edges to another package than their own. Edges into a nested (parent or child) package count as internal, and a nested package is never proposed as a destination: a service package that orchestrates a domain sub-package always references it more than itself, which is what layering is, not misplacement. Test classes are not subjects unless scope=test — use test-alignment for test placement, since a test's gravity follows its object mothers, not its subject",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, TOP, MAX_FAN_IN) + SOURCE_SET_PARAMS + PLAN_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("top" to "all"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(TOP to "10")),
            UsageExample(listOf(MAX_FAN_IN to "5")),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
            UsageExample(listOf(PLAN_FILE to "plan.json")),
        ),
    )

    val SUGGEST_STRUCTURE = TaskDef(
        goal = "suggest-structure",
        description = "Group misplaced classes by target package — shows which classes should move together and computes structural drift",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, TOP, MAX_FAN_IN, MIN_GROUP_SIZE) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        paramDefaultOverrides = mapOf("top" to "all"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(MIN_GROUP_SIZE to "3")),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
        ),
    )

    val VOLATILITY = TaskDef(
        goal = "volatility",
        description = "Show package-level volatility from git history (change frequency and churn)",
        params = FORMAT_PARAMS + listOf(AFTER, MIN_REVS, TOP, NO_FOLLOW, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.GIT_HISTORY,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(AFTER to "2024-01-01", TOP to "20")),
        ),
    )

    val BALANCE = TaskDef(
        goal = "balance",
        description = "Composite balanced coupling analysis: strength × distance × volatility",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, INCLUDE_EXTERNAL, DSM_DEPTH, TOP, AFTER, MIN_REVS, NO_FOLLOW) + SOURCE_SET_PARAMS + PLAN_PARAMS + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.COMPOSITE,
        paramDefaultOverrides = mapOf("top" to "all", "dsm-depth" to "0"),
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(PACKAGE_FILTER to "com.example")),
            UsageExample(listOf(TOP to "20")),
        ),
    )

    val RINGS = TaskDef(
        goal = "rings",
        description = "Detect hexagonal architecture rings and report violations. Rings are derived from dependency inversions (a port implemented by a class that does I/O), so the ring count is emergent, not fixed — code with no inversion anywhere reports a single ring and says so. Violations are inner classes reaching outward across a boundary; same-ring edges are peers, not violations. Composition roots are excluded. Supports fail-on-violation for CI gating.",
        params = FORMAT_PARAMS + SOURCE_SET_PARAMS + listOf(RING_MODE, BOOTSTRAP_CONFIG, FAIL_ON_VIOLATION, MAX_VIOLATIONS) + PLAN_PARAMS + COMPARE_PARAMS,
        paramDefaultOverrides = mapOf("scope" to "prod"),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(BOOTSTRAP_CONFIG to "true")),
            UsageExample(listOf(FAIL_ON_VIOLATION to null, MAX_VIOLATIONS to "0")),
        ),
    )

    val TYPE_AFFINITY = TaskDef(
        goal = "type-affinity",
        description = "Find types in a shared package that are exclusively used by one feature — candidates to move closer to their consumer",
        params = FORMAT_PARAMS + listOf(PACKAGE, AFFINITY_THRESHOLD) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PACKAGE to "com.example.domain")),
            UsageExample(listOf(PACKAGE to "com.example.domain", AFFINITY_THRESHOLD to "2")),
        ),
    )

    val SIZE = TaskDef(
        goal = "size",
        description = "List source files by line count",
        params = FORMAT_PARAMS + listOf(TOP, OVER, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.SOURCE,
        intent = "List files by size",
        intentDetail = "sorts source files by line count",
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(OVER to "100")),
            UsageExample(listOf(OVER to "200", TOP to "10")),
        ),
    )

    val DUPLICATES = TaskDef(
        goal = "duplicates",
        description = "Detect duplicate code blocks across source files (import/package headers excluded)",
        params = FORMAT_PARAMS + listOf(TOP, MIN_TOKENS, SCOPE),
        requiresCompilation = false,
        category = TaskCategory.SOURCE,
        intent = "Find duplicate code",
        intentDetail = "token-based duplicate detection across source files",
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(SCOPE to "prod")),
            UsageExample(listOf(MIN_TOKENS to "100")),
            UsageExample(listOf(MIN_TOKENS to "30", TOP to "20")),
        ),
    )

    val RENAME_PARAM_TASK = TaskDef(
        goal = "rename-param",
        description = "Rename a method parameter and update all named-argument call sites",
        params = FORMAT_PARAMS + listOf(TARGET_PATTERN, RENAME_CLASS, RENAME_METHOD, RENAME_PARAM, RENAME_NEW_NAME, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Rename a parameter",
        intentDetail = "updates named-argument call sites",
        examples = listOf(
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "findUsers", RENAME_PARAM to "limit", RENAME_NEW_NAME to "maxResults")),
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "findUsers", RENAME_PARAM to "limit", RENAME_NEW_NAME to "maxResults", PREVIEW to null)),
        ),
    )

    val RENAME_METHOD_TASK = TaskDef(
        goal = "rename-method",
        description = "Rename a method and update all call sites (including interface implementations)",
        params = FORMAT_PARAMS + listOf(TARGET_PATTERN, RENAME_CLASS, RENAME_METHOD, RENAME_NEW_NAME, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Rename a method",
        intentDetail = "updates all call sites incl. interface impls",
        examples = listOf(
            UsageExample(listOf(TARGET_PATTERN to "UserService.findUsers", RENAME_NEW_NAME to "findAll", PREVIEW to null)),
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "findUsers", RENAME_NEW_NAME to "searchUsers")),
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "findUsers", RENAME_NEW_NAME to "searchUsers", PREVIEW to null)),
        ),
    )

    val MOVE_CLASS_TASK = TaskDef(
        goal = "move-class",
        description = "Move and/or rename a class (or a whole file with from-file), updating all references",
        params = FORMAT_PARAMS + listOf(MOVE_FROM, MOVE_TO, FROM_FILE, MOVE_TESTS, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Move/rename a class",
        intentDetail = "rewrites package decl, all imports, same-package refs",
        aliases = listOf("rename-class"),
        examples = listOf(
            UsageExample(listOf(MOVE_FROM to "com.example.services.UserService", MOVE_TO to "com.example.domain.UserService")),
            UsageExample(listOf(MOVE_FROM to "com.example.services.UserService", MOVE_TO to "com.example.services.AccountService")),
            UsageExample(listOf(MOVE_FROM to "com.example.services.UserService", MOVE_TO to "com.example.domain.AccountService", PREVIEW to null)),
            UsageExample(listOf(FROM_FILE to "src/main/kotlin/com/example/services/Events.kt", MOVE_TO to "com.example.events")),
        ),
    )

    val MOVE_PACKAGE_TASK = TaskDef(
        goal = "move-package",
        description = "Move all classes in a package to a different package, updating all references",
        params = FORMAT_PARAMS + listOf(FROM_PACKAGE, TO_PACKAGE, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Batch-move every class in a package to a new package",
        intentDetail = "iterates move-class for each class found in the source package",
        examples = listOf(
            UsageExample(listOf(FROM_PACKAGE to "com.example.services", TO_PACKAGE to "com.example.domain")),
            UsageExample(listOf(FROM_PACKAGE to "com.example.services", TO_PACKAGE to "com.example.domain", PREVIEW to null)),
        ),
    )

    val MOVE_FILE_TASK = TaskDef(
        goal = "move-file",
        description = "Move a Kotlin source file to a new package, updating all class and top-level declaration references",
        params = FORMAT_PARAMS + listOf(FROM_FILE, TO_PACKAGE, MOVE_TESTS, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Move a file to another package",
        intentDetail = "updates package declaration + all imports + references",
        examples = listOf(
            UsageExample(listOf(FROM_FILE to "src/main/kotlin/com/example/Metrics.kt", TO_PACKAGE to "com.example.billing")),
            UsageExample(listOf(FROM_FILE to "src/main/kotlin/com/example/Metrics.kt", TO_PACKAGE to "com.example.billing", PREVIEW to null)),
        ),
    )

    val RENAME_PROPERTY_TASK = TaskDef(
        goal = "rename-property",
        description = "Rename a property (val/var) and update all access sites, constructor call sites, and copy() calls",
        params = FORMAT_PARAMS + listOf(RENAME_CLASS, RENAME_PROPERTY, RENAME_NEW_NAME, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Rename a property",
        intentDetail = "updates access sites, constructors, copy() calls",
        examples = listOf(
            UsageExample(listOf(RENAME_CLASS to "com.example.UserProfile", RENAME_PROPERTY to "fullName", RENAME_NEW_NAME to "displayName")),
            UsageExample(listOf(RENAME_CLASS to "com.example.UserProfile", RENAME_PROPERTY to "fullName", RENAME_NEW_NAME to "displayName", PREVIEW to null)),
        ),
    )

    val CHANGE_SIGNATURE_TASK = TaskDef(
        goal = "change-signature",
        description = "Change method signature: add, remove, or reorder parameters. Rewrites declaration and all call sites.",
        params = FORMAT_PARAMS + listOf(TARGET_PATTERN, RENAME_CLASS, RENAME_METHOD, CHANGE_SIG_PARAMS, CHANGE_SIG_DEFAULTS, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Change method parameters",
        intentDetail = "add/remove/reorder params, updates call sites",
        examples = listOf(
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "findUsers", CHANGE_SIG_PARAMS to "\"limit: Int, offset: Int, query: String\"", CHANGE_SIG_DEFAULTS to "\"query=\\\"\\\"\"")),
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "findUsers", CHANGE_SIG_PARAMS to "\"offset: Int, limit: Int\"", PREVIEW to null)),
        ),
    )

    val SAFE_DELETE_TASK = TaskDef(
        goal = "safe-delete",
        description = "Delete a class or method only if it has no usages (verified via bytecode analysis)",
        params = FORMAT_PARAMS + listOf(TARGET_PATTERN, RENAME_CLASS, RENAME_METHOD, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Safely delete unused code",
        intentDetail = "verifies zero usages via bytecode before deleting",
        examples = listOf(
            UsageExample(listOf(RENAME_CLASS to "com.example.UnusedService")),
            UsageExample(listOf(RENAME_CLASS to "com.example.UserService", RENAME_METHOD to "unusedMethod")),
            UsageExample(listOf(RENAME_CLASS to "com.example.UnusedService", PREVIEW to null)),
        ),
    )

    val EXECUTE_PLAN_TASK = TaskDef(
        goal = "execute-plan",
        description = "Execute a refactoring plan file, applying each move sequentially",
        params = FORMAT_PARAMS + listOf(PLAN_FILE, PREVIEW),
        requiresCompilation = true,
        category = TaskCategory.SOURCE,
        kind = TaskKind.MUTATION,
        intent = "Execute a sequence of refactoring steps from a plan file",
        intentDetail = "reads plan JSON, applies each move-class step in order",
        examples = listOf(
            UsageExample(listOf(PLAN_FILE to "refactoring-plan.json")),
            UsageExample(listOf(PLAN_FILE to "refactoring-plan.json", PREVIEW to null)),
        ),
    )

    /** Still accepted, since it was once offered: limiting the callers to production would leave no tests to check, and pass. */
    val TEST_COUPLING_SCOPE = SCOPE.copy(
        deprecated = true,
        deprecatedMessage = "'scope' has no effect here: 'subject' decides whose calls are checked (tests, adapters or both).",
    )

    val TEST_COUPLING = TaskDef(
        goal = "test-coupling",
        description = "Detect callers that bypass domain services by calling port interface methods directly. subject=tests (default) is the original TTTD check; subject=adapters checks driving adapters (routes/controllers) for use-case orchestration hiding behind a direct port WRITE call, invisible to rings (an adapter calling a port is exactly what dependency-direction analysis permits)",
        params = FORMAT_PARAMS + listOf(PORTS, DETAIL, EXCLUDE, COUPLING_SUBJECT, WRITE_METHODS, READ_METHODS, FAIL_ON_VIOLATION, MAX_VIOLATIONS) + listOf(TEST_COUPLING_SCOPE) + COMPARE_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(listOf(PORTS to "\".*Repository|.*Client\"")),
            UsageExample(listOf(PORTS to "\".*Repository|.*Client|.*Gateway\"", DETAIL to "true")),
            UsageExample(listOf(PORTS to "\".*Repository\"", COUPLING_SUBJECT to "adapters")),
        ),
    )

    val TEST_ALIGNMENT = TaskDef(
        goal = "test-alignment",
        description = "Check that every test sits with, and is named after, the class it tests. Infers the subject from the call graph (most distinct methods called, which sees same-package calls that imports cannot) and cross-checks it against the FooTest -> Foo convention; a package move is only proposed where both signals agree. Reports the package delta, the name delta, and duplicate test class names separately — they have different fixes, and no dependency metric can see any of them",
        params = FORMAT_PARAMS + listOf(EXCLUDE, FAIL_ON_VIOLATION, MAX_VIOLATIONS),
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(EXCLUDE to "\"Journey|EndpointsTest\"")),
            UsageExample(listOf(FAIL_ON_VIOLATION to null, MAX_VIOLATIONS to "3")),
        ),
    )

    val AMBIENT = TaskDef(
        goal = "ambient",
        description = "Detect domain (ring-0) classes reading ambient input directly: the wall clock (Instant.now()), randomness (UUID.randomUUID()), the environment (System.getenv()) or the filesystem/network. Invisible to rings and every other direction check — it is a static call on an already-imported type, not a dependency edge",
        params = FORMAT_PARAMS + listOf(DOMAIN, AMBIENT_CATEGORIES, DETAIL, EXCLUDE, FAIL_ON_VIOLATION, MAX_VIOLATIONS) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.NAVIGATION,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(AMBIENT_CATEGORIES to "clock")),
            UsageExample(listOf(DOMAIN to "\"\\\\.domain\\\\.\"", DETAIL to "true")),
        ),
    )

    val REPORT = TaskDef(
        goal = "report",
        description = "Consolidated codebase health report: metrics, cycles, rings, move-suggest, cohesion, dead code",
        params = FORMAT_PARAMS + listOf(PACKAGE_FILTER, INCLUDE_EXTERNAL, TOP, AFTER, NO_FOLLOW, EXCLUDE_ANNOTATED, TREAT_AS_DEAD) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        requiresTestCompilation = true,
        category = TaskCategory.COMPOSITE,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(SCOPE to "prod")),
        ),
    )

    val CONVERGE = TaskDef(
        goal = "converge",
        description = "Composite architectural signal: intersect mode cross-references cycles/rings/change-coupling into a ranked ACT NOW/LATENT/MISSING ABSTRACTION list; risk mode ranks classes by change-frequency x complexity x coupling. Includes test sources by default (scope=all); when the result is large it emits an advisory pointing at scope=prod / exclude, since manually-wired DI and shared test infrastructure often inflate it with cycles that don't exist in production.",
        params = FORMAT_PARAMS + listOf(CONVERGE_MODE, PACKAGE_FILTER, EXCLUDE, AFTER, MIN_SHARED_REVS, MIN_COUPLING, MAX_CHANGESET_SIZE, NO_FOLLOW, TOP) + SOURCE_SET_PARAMS,
        requiresCompilation = true,
        category = TaskCategory.COMPOSITE,
        examples = listOf(
            UsageExample(emptyList()),
            UsageExample(listOf(CONVERGE_MODE to "risk")),
            UsageExample(listOf(SCOPE to "prod")),
            UsageExample(listOf(EXCLUDE to "\"\\\\.di\\\\.|testutil|e2e\"")),
        ),
    )

    val ALL_TASKS: List<TaskDef> = listOf(
        IMPACT,
        LIST_CLASSES,
        FIND_CLASS,
        FIND_SYMBOL,
        FIND_DECLARATION,
        CLASS_DETAIL,
        FIND_CALLERS,
        FIND_CALLEES,
        CALL_PATHS,
        FIND_INTERFACES,
        TYPE_HIERARCHY,
        PACKAGE_DEPS,
        WHY_DEPENDS,
        DSM,
        CYCLE_DETECTION,
        SIMULATE_MOVE,
        FIND_USAGES,
        RANK,
        DEAD,
        FIND_STRING_CONSTANT,
        ANNOTATIONS,
        COMPLEXITY,
        CLASS_METRICS,
        METRICS,
        HOTSPOTS,
        CHURN,
        CODE_AGE,
        AUTHORS,
        COUPLING,
        CHANGED_SINCE,
        CONTEXT,
        DISTANCE,
        STRENGTH,
        COHESION,
        MOVE_SUGGEST,
        SUGGEST_STRUCTURE,
        VOLATILITY,
        BALANCE,
        RINGS,
        TYPE_AFFINITY,
        REPORT,
        CONVERGE,
        SIZE,
        DUPLICATES,
        TEST_COUPLING,
        TEST_ALIGNMENT,
        AMBIENT,
        RENAME_PARAM_TASK,
        RENAME_METHOD_TASK,
        MOVE_CLASS_TASK,
        MOVE_FILE_TASK,
        MOVE_PACKAGE_TASK,
        RENAME_PROPERTY_TASK,
        CHANGE_SIGNATURE_TASK,
        SAFE_DELETE_TASK,
        EXECUTE_PLAN_TASK,
        HELP,
        AGENT_HELP,
        CONFIG_HELP,
        VERSION,
        EFFECTS,
        EFFECTS_OBSERVED,
        DECISIONS,
        ENTRY_POINTS,
    )

    /** Every task that rewrites source files. */
    val REFACTORING_TASKS: List<TaskDef> = ALL_TASKS.filter { it.kind == TaskKind.MUTATION }
}
