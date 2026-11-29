package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** rename-method edits what resolves to the method (or its overrides), whatever the call looks like, and nothing else. */
class RenameMethodResolvedTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p

        interface Greeter { fun greet(): String }
        class Polite : Greeter { override fun greet() = "hi" }
        class Other { fun greet() = "other" }
        infix fun Greeter.and(other: Greeter) = greet() + other.greet()

        class User(private val g: Greeter, private val o: Other) {
            fun a() = g.greet()
            fun b() = o.greet()
            fun c() = with(g) { greet() }
            fun d() = listOf(g).map(Greeter::greet)
            fun e(p: Polite) = p.greet()
            fun f() = Other::greet
        }
    """.trimIndent()

    @Test
    fun `every use of the method and its overrides is renamed, same-named members elsewhere are not`() {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val src = File(dir, "src")

        val after = RenameMethodRewriter.rename(listOf(src), "p.Greeter", "greet", "hello", preview = true, classesRoots = listOf(classes))
            .changes.single().after

        assertEquals(
            source
                .replace("interface Greeter { fun greet()", "interface Greeter { fun hello()")
                .replace("override fun greet()", "override fun hello()")
                .replace("= greet() + other.greet()", "= hello() + other.hello()")
                .replace("g.greet()", "g.hello()")
                .replace("with(g) { greet() }", "with(g) { hello() }")
                .replace("Greeter::greet", "Greeter::hello")
                .replace("p.greet()", "p.hello()"),
            after,
        )
    }

    private val lib = "package lib\n\nclass Box(val g: p.Greeter)\nobject Lib { fun box(g: p.Greeter) = Box(g) }\n"
    private val greeter = "package p\n\ninterface Greeter { fun greet(): String }\n"
    private val user = "package p\n\nclass User {\n    fun a(g: Greeter) = lib.Lib.box(g).g.greet()\n}\n"

    private fun libraryCase(): Pair<File, File> {
        val core = KotlinSnippet.compile(File(dir, "core"), mapOf("Greeter.kt" to greeter))
        val libClasses = KotlinSnippet.compile(File(dir, "lib"), mapOf("Lib.kt" to lib), classpath = listOf(core))
        val app = File(dir, "app")
        val appClasses = KotlinSnippet.compile(app, mapOf("Greeter.kt" to greeter, "User.kt" to user), classpath = listOf(libClasses))
        return appClasses to libClasses
    }

    @Test
    fun `a call through a library type resolves when the library is on the classpath`() {
        val (appClasses, libClasses) = libraryCase()

        val result = RenameMethodRewriter.rename(listOf(File(dir, "app/src")), "p.Greeter", "greet", "hello", preview = true,
            classesRoots = listOf(appClasses), dependencyClasspath = listOf(libClasses.toPath()))

        assertEquals(2, result.changes.size, "${result.changes.map { it.after }}")
        assertEquals(emptyList(), result.warnings)
    }

    @Test
    fun `without the library the call is still renamed by name, with a warning`() {
        val (appClasses, _) = libraryCase()

        val result = RenameMethodRewriter.rename(listOf(File(dir, "app/src")), "p.Greeter", "greet", "hello", preview = true, classesRoots = listOf(appClasses))

        assertEquals(true, result.changes.single { it.filePath.endsWith("User.kt") }.after.contains(".g.hello()"))
        assertEquals(1, result.warnings.size, "${result.warnings}")
        assertEquals(true, "User.kt" in result.warnings.single(), result.warnings.single())
    }
}
