package no.f12.codenavigator.config

import no.f12.codenavigator.formatting.parseJsonObject
import no.f12.codenavigator.navigation.dsm.RingsConfig
import java.io.File

/**
 * Everything `cnav-config.json` says, read once when a task starts and passed to whoever needs a part of it:
 * `defaults` (per-task option values), `rings` (the ring classifier) and `effects` (the project's own effect kinds).
 */
data class ProjectConfig(
    val defaults: Map<String, String> = emptyMap(),
    val rings: RingsConfig = RingsConfig(),
    val effects: Map<String, List<String>> = emptyMap(),
) {
    /** The config's defaults under [properties]: an option set explicitly wins. */
    fun applyDefaults(properties: Map<String, String?>): Map<String, String?> =
        if (defaults.isEmpty()) properties else defaults + properties

    companion object {
        val EMPTY = ProjectConfig()

        /** The config a module in [directory] uses (see [CnavConfig.locate]), or [EMPTY] when there is none. */
        fun load(directory: File): ProjectConfig {
            val file = CnavConfig.locate(directory) ?: return EMPTY
            return try {
                fromJson(file.readText())
            } catch (e: RuntimeException) {
                throw IllegalArgumentException("${file.path}: ${e.message}", e)
            }
        }

        fun fromJson(json: String): ProjectConfig {
            val root = parseJsonObject(json)
            return ProjectConfig(
                defaults = (root["defaults"] as? Map<*, *>).orEmpty().entries.mapNotNull { (key, value) -> (key as? String)?.let { it to stringify(value) } }.toMap(),
                rings = RingsConfig.fromRoot(root),
                effects = (root["effects"] as? Map<*, *>).orEmpty().mapNotNull { (name, patterns) ->
                    (patterns as? List<*>)?.filterIsInstance<String>()?.let { name.toString() to it }
                }.toMap(),
            )
        }

        private fun stringify(value: Any?): String = when (value) {
            null -> ""
            is List<*> -> value.joinToString(",")
            else -> value.toString()
        }
    }
}
