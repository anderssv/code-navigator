package no.f12.codenavigator.testsupport

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

/**
 * Compiles Kotlin sources into a class directory, for bytecode shapes the test project's compiler settings don't
 * produce (e.g. `-jvm-default=disable`, the default before Kotlin 2.2).
 */
object KotlinSnippet {
    fun compile(outDir: File, sources: Map<String, String>, vararg options: String, classpath: List<File> = emptyList()): File {
        val srcDir = File(outDir, "src").apply { mkdirs() }
        sources.forEach { (name, text) -> File(srcDir, name).writeText(text) }
        val classes = File(outDir, "classes")
        val stdlib = System.getProperty("java.class.path").split(File.pathSeparator).filter { "kotlin-stdlib" in it }
        val log = ByteArrayOutputStream()
        val args = arrayOf("-d", classes.path, "-classpath", (stdlib + classpath.map { it.path }).joinToString(File.pathSeparator), "-no-stdlib", "-no-reflect", *options, srcDir.path)
        val exit = K2JVMCompiler().exec(PrintStream(log), *args)
        check(exit == ExitCode.OK) { "compile failed:\n$log" }
        return classes
    }
}
