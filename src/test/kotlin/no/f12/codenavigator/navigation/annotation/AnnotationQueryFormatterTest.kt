package no.f12.codenavigator.navigation.annotation

import no.f12.codenavigator.navigation.*

import no.f12.codenavigator.navigation.types.AnnotationName
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.annotation.AnnotationMatch
import no.f12.codenavigator.navigation.annotation.AnnotationQueryFormatter
import no.f12.codenavigator.navigation.annotation.MethodAnnotationMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnnotationQueryFormatterTest {

    @Test
    fun `formats single class match with annotations`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.MyController"),
                sourceFile = "MyController.kt",
                classAnnotations = setOf(AnnotationName("RestController")),
                matchedMethods = emptyList(),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        assertEquals(
            "com.example.MyController (MyController.kt) [@RestController]",
            result,
        )
    }

    @Test
    fun `formats class with multiple annotations sorted`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.MyController"),
                sourceFile = "MyController.kt",
                classAnnotations = setOf(AnnotationName("RestController"), AnnotationName("RequestMapping")),
                matchedMethods = emptyList(),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        assertEquals(
            "com.example.MyController (MyController.kt) [@RequestMapping, @RestController]",
            result,
        )
    }

    @Test
    fun `formats class with method matches`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.MyController"),
                sourceFile = "MyController.kt",
                classAnnotations = setOf(AnnotationName("RestController")),
                matchedMethods = listOf(
                    MethodAnnotationMatch(
                        method = MethodRef(ClassName("com.example.MyController"), "getUsers"),
                        annotations = setOf(AnnotationName("GetMapping")),
                    ),
                ),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        val expected = """
            com.example.MyController (MyController.kt) [@RestController]
              method getUsers [@GetMapping]
        """.trimIndent()
        assertEquals(expected, result)
    }

    @Test
    fun `formats class with field matches`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.MyService"),
                sourceFile = "MyService.kt",
                classAnnotations = emptySet(),
                matchedMethods = emptyList(),
                matchedFields = listOf(
                    FieldAnnotationMatch(
                        field = FieldRef(ClassName("com.example.MyService"), "repo"),
                        annotations = setOf(AnnotationName("Inject")),
                    ),
                ),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        val expected = """
            com.example.MyService (MyService.kt)
              field repo [@Inject]
        """.trimIndent()
        assertEquals(expected, result)
    }

    @Test
    fun `formats class with both method and field matches`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.MyService"),
                sourceFile = "MyService.kt",
                classAnnotations = emptySet(),
                matchedMethods = listOf(
                    MethodAnnotationMatch(
                        method = MethodRef(ClassName("com.example.MyService"), "run"),
                        annotations = setOf(AnnotationName("Scheduled")),
                    ),
                ),
                matchedFields = listOf(
                    FieldAnnotationMatch(
                        field = FieldRef(ClassName("com.example.MyService"), "repo"),
                        annotations = setOf(AnnotationName("Inject")),
                    ),
                ),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        val expected = """
            com.example.MyService (MyService.kt)
              method run [@Scheduled]
              field repo [@Inject]
        """.trimIndent()
        assertEquals(expected, result)
    }

    @Test
    fun `formats multiple classes separated by blank line`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.ControllerA"),
                sourceFile = "ControllerA.kt",
                classAnnotations = setOf(AnnotationName("RestController")),
                matchedMethods = emptyList(),
            ),
            AnnotationMatch(
                className = ClassName("com.example.ControllerB"),
                sourceFile = "ControllerB.kt",
                classAnnotations = setOf(AnnotationName("RestController")),
                matchedMethods = emptyList(),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        val expected = """
            com.example.ControllerA (ControllerA.kt) [@RestController]
            com.example.ControllerB (ControllerB.kt) [@RestController]
        """.trimIndent()
        assertEquals(expected, result)
    }

    @Test
    fun `formats empty results`() {
        val result = AnnotationQueryFormatter.format(emptyList())

        assertEquals("No matching annotations found.", result)
    }

    @Test
    fun `formats class with no class annotations but method matches`() {
        val matches = listOf(
            AnnotationMatch(
                className = ClassName("com.example.Plain"),
                sourceFile = "Plain.kt",
                classAnnotations = emptySet(),
                matchedMethods = listOf(
                    MethodAnnotationMatch(
                        method = MethodRef(ClassName("com.example.Plain"), "scheduled"),
                        annotations = setOf(AnnotationName("Scheduled")),
                    ),
                ),
            ),
        )

        val result = AnnotationQueryFormatter.format(matches)

        val expected = """
            com.example.Plain (Plain.kt)
              method scheduled [@Scheduled]
        """.trimIndent()
        assertEquals(expected, result)
    }

    @Test
    fun `noResultsHints includes target hint when targets is narrowed`() {
        val hints = AnnotationQueryFormatter.noResultsHints("Test", targets = setOf(AnnotationTarget.CLASS))

        assertTrue(hints.any { it.contains(no.f12.codenavigator.registry.toolText("{p:target=class,method,field}")) })
        assertTrue(hints.any { it.contains("SOURCE retention") })
    }

    @Test
    fun `noResultsHints omits target hint when all targets are searched`() {
        val hints = AnnotationQueryFormatter.noResultsHints("Test", targets = AnnotationTarget.ALL)

        assertTrue(hints.none { it.contains("--target=") })
        assertTrue(hints.any { it.contains("SOURCE retention") })
    }
}
