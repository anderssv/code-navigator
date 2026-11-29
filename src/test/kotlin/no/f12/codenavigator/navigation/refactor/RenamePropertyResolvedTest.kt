package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** rename-property edits what resolves to the property: declaration, reads, named arguments, `copy`; nothing else. */
class RenamePropertyResolvedTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p

        data class Person(val name: String, val age: Int) {
            fun greeting() = "hi " + name
        }
        data class Pet(val name: String)

        fun use(p: Person, pet: Pet): String {
            val older = p.copy(name = "x", age = 3)
            val made = Person(name = "y", age = 1)
            return p.name + pet.name + older.name + made.name + Pet(name = "z").name + listOf(p).map(Person::name)
        }
    """.trimIndent()

    @Test
    fun `every use of the property is renamed, same-named properties of other classes are not`() {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))

        val result = RenamePropertyRewriter.rename(listOf(File(dir, "src")), "p.Person", "name", "fullName", preview = true, classesRoots = listOf(classes))

        assertEquals(
            source
                .replace("data class Person(val name", "data class Person(val fullName")
                .replace("\"hi \" + name", "\"hi \" + fullName")
                .replace("p.copy(name =", "p.copy(fullName =")
                .replace("Person(name = \"y\"", "Person(fullName = \"y\"")
                .replace("p.name + pet.name + older.name + made.name", "p.fullName + pet.name + older.fullName + made.fullName")
                .replace("Person::name", "Person::fullName"),
            result.changes.single().after,
        )
        assertEquals(emptyList(), result.warnings)
    }
}
