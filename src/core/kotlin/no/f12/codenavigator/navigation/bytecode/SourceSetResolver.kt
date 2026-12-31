package no.f12.codenavigator.navigation.bytecode

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

class SourceSetResolver private constructor(
    private val sourceSets: Map<ClassName, SourceSet>,
    val classDirectories: List<File>,
) {
    fun sourceSetOf(className: ClassName): SourceSet? = sourceSets[className]

    /** A class in none of the directories is in every scope. */
    fun isIn(scope: Scope, className: ClassName): Boolean = sourceSetOf(className)?.let(scope::matchesSourceSet) ?: true

    companion object {
        fun from(taggedDirectories: List<Pair<File, SourceSet>>): SourceSetResolver {
            val sourceSets = mutableMapOf<ClassName, SourceSet>()

            taggedDirectories
                .filter { it.first.exists() }
                .forEach { (dir, sourceSet) ->
                    dir.walkTopDown()
                        .filter { it.isFile && it.extension == "class" }
                        .forEach { classFile ->
                            val relativePath = classFile.relativeTo(dir).path
                            val className = ClassName(
                                relativePath
                                    .removeSuffix(".class")
                                    .replace(File.separatorChar, '.'),
                            )
                            sourceSets[className] = sourceSet
                        }
                }

            return SourceSetResolver(
                sourceSets = sourceSets,
                classDirectories = taggedDirectories.map { it.first },
            )
        }
    }
}
