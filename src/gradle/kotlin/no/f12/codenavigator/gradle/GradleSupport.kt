package no.f12.codenavigator.gradle

import no.f12.codenavigator.navigation.types.SourceSet
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.SourceSetContainer
import java.io.File

fun Project.codeNavigatorExtension(): CodeNavigatorExtension =
    extensions.getByType(CodeNavigatorExtension::class.java)

fun Project.taggedClassDirectories(): List<Pair<File, SourceSet>> {
    return AnalysisWorkspaceResolver.resolve(this).taggedClassDirectories()
}

fun Project.taggedSourceDirectories(): List<Pair<File, SourceSet>> {
    val sourceSets = extensions.getByType(SourceSetContainer::class.java)
    val result = mutableListOf<Pair<File, SourceSet>>()

    val mainSourceSet = sourceSets.getByName("main")
    for (dir in mainSourceSet.allSource.srcDirs) {
        if (dir.exists()) result.add(dir to SourceSet.MAIN)
    }

    val testSourceSet = sourceSets.findByName("test")
    testSourceSet?.allSource?.srcDirs
        ?.filter { it.exists() }
        ?.forEach { dir -> result.add(dir to SourceSet.TEST) }

    return result
}

/** Every source root of this project. A source set of its own (integrationTest, testFixtures) is test code when its name says so. */
fun Project.taggedSourceRoots(): List<Pair<File, SourceSet>> =
    extensions.findByType(SourceSetContainer::class.java).orEmpty().flatMap { sourceSet ->
        val tag = if (sourceSet.name.contains("test", ignoreCase = true)) SourceSet.TEST else SourceSet.MAIN
        sourceSet.allSource.srcDirs.map { it to tag }
    }

/** The source roots git history can name from this project: its own and those of the other modules in the build. */
fun Project.historySourceRoots(): List<Pair<File, SourceSet>> = buildProjects().flatMap { it.taggedSourceRoots() }

/**
 * Resolves a `--jar` value to a [File].
 *
 * - If the value contains `:` and doesn't start with `/` or a drive letter → treat as artifact coordinate
 *   (group:name), resolve the first matching JAR from the `runtimeClasspath` configuration.
 * - Otherwise → treat as a file path.
 */
fun Project.resolveJar(jarValue: String): File {
    if (isArtifactCoordinate(jarValue)) {
        return resolveArtifactFromClasspath(jarValue)
    }
    val jarFile = file(jarValue)
    if (!jarFile.exists()) {
        throw GradleException("JAR file not found: $jarValue (resolved to ${jarFile.absolutePath})")
    }
    return jarFile
}

private fun isArtifactCoordinate(value: String): Boolean {
    if (!value.contains(':')) return false
    // Absolute paths on Unix start with /, on Windows with drive letter like C:
    if (value.startsWith("/")) return false
    if (value.length >= 2 && value[1] == ':' && value[0].isLetter()) return false
    return true
}

private fun Project.resolveArtifactFromClasspath(coordinate: String): File {
    val parts = coordinate.split(":")
    if (parts.size < 2) {
        throw GradleException("Invalid artifact coordinate: '$coordinate'. Expected format: group:name")
    }
    val group = parts[0]
    val name = parts[1]

    val runtimeClasspath = configurations.findByName("runtimeClasspath")
        ?: throw GradleException("Cannot resolve artifact '$coordinate': no 'runtimeClasspath' configuration found.")

    val resolvedFiles = runtimeClasspath.resolvedConfiguration.resolvedArtifacts
        .filter { it.moduleVersion.id.group == group && it.moduleVersion.id.name == name }
        .map { it.file }

    if (resolvedFiles.isEmpty()) {
        throw GradleException(
            "Artifact '$coordinate' not found in runtimeClasspath. " +
                "Make sure it is declared as a dependency in your build."
        )
    }
    return resolvedFiles.first()
}

/**
 * Every project in the build that has source sets. Refactorings edit across all of them: a member renamed in one module
 * is used in the modules that depend on it, which the analysis workspace (this module and what it uses) leaves out.
 */
fun Project.buildProjects(): List<Project> =
    rootProject.allprojects.filter { it.extensions.findByType(SourceSetContainer::class.java) != null }

private fun Project.buildSourceSets(): List<org.gradle.api.tasks.SourceSet> =
    buildProjects().flatMap { it.extensions.getByType(SourceSetContainer::class.java) }

/** Every existing source dir of every project in the build: what refactorings edit. */
fun Project.buildSourceDirectories(): List<File> =
    buildSourceSets().flatMap { it.allSource.srcDirs }.filter { it.exists() }.distinct()

/** Every existing compiled class dir of every project in the build. */
fun Project.compiledClassDirs(): List<File> =
    buildSourceSets().flatMap { it.output.classesDirs.files }.filter { it.exists() }.distinct()

/**
 * What the resolver behind the edit refactorings needs: [classDirs] and the libraries every source set compiles
 * against (calls through library types only resolve with them). Empty without compiled classes.
 */
fun Project.resolverClasspath(classDirs: List<File>): List<String> {
    if (classDirs.isEmpty()) return emptyList()
    val libraries = buildSourceSets().flatMap { it.compileClasspath.files }
    return (classDirs + libraries).filter { it.exists() }.map { it.absolutePath }.distinct()
}
