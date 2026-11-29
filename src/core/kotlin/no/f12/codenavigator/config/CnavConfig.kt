package no.f12.codenavigator.config

import no.f12.codenavigator.formatting.parseJsonObject
import java.io.File

/**
 * Reads the `defaults` section of `cnav-config.json` — per-task CLI defaults applied before
 * explicit task properties, so a project can commit shared settings (format, scope, etc.)
 * instead of every CLI invocation repeating the same flags.
 *
 * Any key here works for any task that has a matching [no.f12.codenavigator.registry.ParamDef]
 * name — there is no per-task allowlist. Unknown keys are silently ignored by tasks that don't
 * have a matching param, exactly like an unrecognized CLI flag would be.
 *
 * `hints`/`overrides`/`ringNames` (the ring-classifier config) live in the same file but are
 * parsed separately by [no.f12.codenavigator.navigation.dsm.RingsHintsConfig] — kept independent
 * to avoid touching that already-tested parser.
 */
object CnavConfig {
    private const val CONFIG_FILE_NAME = "cnav-config.json"

    /**
     * The `cnav-config.json` a module in [directory] uses: its own, else the nearest one in a parent directory that is
     * still part of the same build (has a build file), stopping at a Gradle settings root. A multi-module build
     * configures every module from its root; a file above the build is never picked up.
     */
    fun locate(directory: File): File? {
        var dir = directory.absoluteFile
        while (true) {
            File(dir, CONFIG_FILE_NAME).takeIf { it.isFile }?.let { return it }
            if (BUILD_ROOT_FILES.any { File(dir, it).isFile }) return null
            val parent = dir.parentFile ?: return null
            if (BUILD_FILES.none { File(parent, it).isFile }) return null
            dir = parent
        }
    }

    private val BUILD_ROOT_FILES = listOf("settings.gradle.kts", "settings.gradle")
    private val BUILD_FILES = BUILD_ROOT_FILES + listOf("build.gradle.kts", "build.gradle", "pom.xml")

    /** Reads the top-level `defaults` object as string values. Returns an empty map if the file or the section is absent. */
    fun loadDefaults(directory: File): Map<String, String> {
        val file = locate(directory) ?: return emptyMap()

        val obj = parseJsonObject(file.readText())
        val defaults = obj["defaults"] as? Map<*, *> ?: return emptyMap()

        return defaults.entries.mapNotNull { (key, value) ->
            (key as? String)?.let { it to stringify(value) }
        }.toMap()
    }

    private fun stringify(value: Any?): String = when (value) {
        null -> ""
        is List<*> -> value.joinToString(",")
        else -> value.toString()
    }

    /**
     * Merges `cnav-config.json`'s `defaults` under [properties] — any key already present in
     * [properties] (i.e. explicitly set on the CLI) wins over the config-file default.
     */
    fun applyDefaults(properties: Map<String, String?>, directory: File): Map<String, String?> {
        val defaults = loadDefaults(directory)
        if (defaults.isEmpty()) return properties
        return defaults + properties
    }
}
