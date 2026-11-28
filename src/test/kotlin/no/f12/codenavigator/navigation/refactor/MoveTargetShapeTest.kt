package no.f12.codenavigator.navigation.refactor

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * A move target in the wrong shape is refused before anything is parsed: a class name where a package is expected
 * and the reverse. In a field test a mixed-up target rewrote 67 files.
 */
class MoveTargetShapeTest {

    private fun refused(block: () -> Unit, mention: String) =
        assertTrue(mention in assertFailsWith<IllegalArgumentException> { block() }.message!!)

    @Test
    fun `move-class needs a class name as target, not a package`() {
        refused({ MoveClassConfig.parse(mapOf("from" to "a.b.Foo", "to" to "a.c")) }, "a.c.Foo")
    }

    @Test
    fun `move-class needs a fully qualified source`() {
        refused({ MoveClassConfig.parse(mapOf("from" to "Foo", "to" to "a.c.Foo")) }, "package")
    }

    @Test
    fun `to-package is a package, not a class`() {
        refused({ MoveFileConfig.parse(mapOf("from-file" to "src/main/kotlin/a/Foo.kt", "to-package" to "a.c.Foo")) }, "a.c")
        refused({ MovePackageConfig.parse(mapOf("from-package" to "a.b", "to-package" to "a.c.Foo")) }, "a.c")
    }

    @Test
    fun `well-formed targets are accepted`() {
        MoveClassConfig.parse(mapOf("from" to "a.b.Foo", "to" to "a.c.Foo"))
        MoveClassConfig.parse(mapOf("from" to "a.b.FooKt", "to" to "a.c.FooKt"))
        MoveFileConfig.parse(mapOf("from-file" to "src/main/kotlin/a/Foo.kt", "to-package" to "a.c"))
        MovePackageConfig.parse(mapOf("from-package" to "a.b", "to-package" to "a.c"))
    }
}
