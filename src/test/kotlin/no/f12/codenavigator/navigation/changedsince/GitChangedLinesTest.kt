package no.f12.codenavigator.navigation.changedsince

import kotlin.test.Test
import kotlin.test.assertEquals

class GitChangedLinesTest {

    @Test
    fun `changed lines per file come from the new side of each hunk, a pure deletion counting the line it was at`() {
        val diff = """
            diff --git a/src/main/kotlin/a/Person.kt b/src/main/kotlin/a/Person.kt
            --- a/src/main/kotlin/a/Person.kt
            +++ b/src/main/kotlin/a/Person.kt
            @@ -6 +6,2 @@ class Person {
            @@ -20,3 +21,0 @@
            diff --git a/README.md b/README.md
            +++ b/README.md
            @@ -1 +1 @@
            diff --git a/src/main/kotlin/a/Gone.kt b/src/main/kotlin/a/Gone.kt
            +++ /dev/null
            @@ -1,5 +0,0 @@
        """.trimIndent()

        assertEquals(mapOf("src/main/kotlin/a/Person.kt" to setOf(6, 7, 21)), GitChangedLines.parse(diff))
    }
}
