package no.f12.codenavigator.registry

enum class BuildTool(
    val command: String,
    private val paramPrefix: String,
) {
    GRADLE("./gradlew", "--"),
    MAVEN("mvn", "-D");

    fun taskName(goal: String): String = when (this) {
        GRADLE -> TaskDef.goalToGradleTaskName(goal)
        MAVEN -> "cnav:$goal"
    }

    fun param(name: String, value: String): String = "$paramPrefix$name=$value"

    fun paramFlag(name: String): String = "$paramPrefix$name"

    fun usage(goal: String, vararg params: String): String =
        (listOf(command, taskName(goal)) + params).joinToString(" ")

    companion object {
        /**
         * The tool this code runs under. Core is packaged into both plugins, and only the Maven one has Maven's
         * plugin API on its classpath.
         */
        val current: BuildTool by lazy {
            if (runCatching { Class.forName("org.apache.maven.plugin.AbstractMojo", false, BuildTool::class.java.classLoader) }.isSuccess) MAVEN else GRADLE
        }
    }
}

/** [template] ([DocTemplate] placeholders) spelled for the tool this runs under: for hints in shared output. */
fun toolText(template: String): String = DocTemplate.render(template, BuildTool.current)
