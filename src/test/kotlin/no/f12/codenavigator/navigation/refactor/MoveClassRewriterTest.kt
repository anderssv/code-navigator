package no.f12.codenavigator.navigation.refactor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import java.io.File
import java.nio.file.Files

class MoveClassRewriterTest {

    private val testProjectSrc = File("test-project/src/main/kotlin")
    private val testProjectClasses = File("test-project/build/classes/kotlin/main").toPath()

    companion object {
        private val cachedParsedSources by lazy {
            parseKotlinSources(
                listOf(File("test-project/src/main/kotlin")),
                classpath = listOf(File("test-project/build/classes/kotlin/main").toPath()),
            )
        }

        private val sharedTempDir by lazy {
            val testProjectSrc = File("test-project/src/main/kotlin")
            val tempDir = Files.createTempDirectory("cnav-test-moveclass-shared").toFile()
            for (pkg in listOf("com/example/variants/moveclass/original", "com/example/variants/moveclass/consumer")) {
                File(testProjectSrc, pkg).copyRecursively(File(tempDir, pkg))
            }
            tempDir
        }

        private val sharedTempParsedSources by lazy {
            parseKotlinSources(
                listOf(sharedTempDir),
                classpath = listOf(File("test-project/build/classes/kotlin/main").toPath()),
            )
        }
    }

    @Test
    fun `empty source roots returns no changes`() {
        val result = MoveClassRewriter.move(
            sourceRoots = emptyList(),
            className = "com.example.Foo",
            newFqcn = "com.example.bar.Foo",
            preview = true,
        )

        assertTrue(result.changes.isEmpty())
    }

    @Test
    fun `moving when no Kotlin sources are found says so instead of reporting no changes needed`() {
        val empty = java.nio.file.Files.createTempDirectory("cnav-empty-src").toFile()
        val missing = File(empty, "does-not-exist")

        val result = MoveClassRewriter.move(
            sourceRoots = listOf(empty, missing),
            className = "com.example.Foo",
            newFqcn = "com.example.other.Foo",
            preview = true,
        )

        assertTrue(result.changes.isEmpty())
        val error = result.error
        assertTrue(error != null && error.contains("No Kotlin"), "expected a no-sources error, got: $error")
        assertTrue(error!!.contains(empty.path) && error.contains(missing.path), "should name the roots it looked in: $error")
        assertTrue(error.contains("does not exist"), "should say which root is missing: $error")
    }

    @Test
    fun `a class that is not among the scanned sources is reported as not found with the number of files scanned`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.NonExistentClass",
            newFqcn = "com.example.newpkg.NonExistentClass",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val error = result.error
        assertTrue(error != null && error.contains("com.example.NonExistentClass") && error.contains("not found"), "got: $error")
        assertTrue(Regex("""\d+ Kotlin source file""").containsMatchIn(error!!), "should say how many files were scanned: $error")
    }

    @Test
    fun `class not found returns no changes`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.NonExistentClass",
            newFqcn = "com.example.newpkg.NonExistentClass",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isEmpty())
    }

    @Test
    fun `updates package declaration of moved class`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes. Result has ${result.changes.size} changes. Moved: ${result.movedFilePath}")
        val changedFiles = result.changes.map { it.filePath }
        val paymentChange = result.changes.firstOrNull { it.filePath.endsWith("PaymentService.kt") }
        assertTrue(paymentChange != null, "Should have a change for PaymentService.kt. Changed files: $changedFiles")
        assertTrue(paymentChange.after.contains("package com.example.variants.moveclass.billing"), "Package declaration should be updated. Content:\n${paymentChange.after}")
        assertTrue(!paymentChange.after.contains("package com.example.variants.moveclass.original"), "Old package declaration should be gone. Content:\n${paymentChange.after}")
    }

    @Test
    fun `updates import in a file that imports the moved class`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val orderChange = result.changes.firstOrNull { it.filePath.endsWith("moveclass/consumer/OrderService.kt") }
        assertTrue(orderChange != null, "Should have a change for OrderService.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(orderChange.after.contains("import com.example.variants.moveclass.billing.PaymentService"), "Import should be updated. Content:\n${orderChange.after}")
        assertTrue(!orderChange.after.contains("import com.example.variants.moveclass.original.PaymentService"), "Old import should be gone. Content:\n${orderChange.after}")
    }

    @Test
    fun `updates multiple files that import the moved class`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val orderChange = result.changes.firstOrNull { it.filePath.endsWith("moveclass/consumer/OrderService.kt") }
        val reportChange = result.changes.firstOrNull { it.filePath.endsWith("moveclass/consumer/ReportService.kt") }

        assertTrue(orderChange != null, "OrderService should be updated")
        assertTrue(reportChange != null, "ReportService should be updated")
        assertTrue(orderChange.after.contains("import com.example.variants.moveclass.billing.PaymentService"))
        assertTrue(reportChange.after.contains("import com.example.variants.moveclass.billing.PaymentService"))
    }

    @Test
    fun `does not modify files that dont reference the moved class`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val shippingChange = result.changes.firstOrNull { it.filePath.endsWith("ShippingService.kt") }
        assertTrue(shippingChange == null, "ShippingService should NOT be changed. Changed files: ${result.changes.map { it.filePath }}")
    }

    @Test
    fun `preview mode does not write to disk or move files`() {
        val paymentFile = File(testProjectSrc, "com/example/variants/moveclass/original/PaymentService.kt")
        val originalContent = paymentFile.readText()

        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes")
        assertEquals(originalContent, paymentFile.readText(), "File should not be modified in preview mode")
        assertTrue(paymentFile.exists(), "Original file should still exist in preview mode")
    }

    @Test
    fun `non-preview mode moves file and updates imports on disk`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(sharedTempDir),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = false,
            parsedSources = sharedTempParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes")
        assertTrue(result.movedFilePath != null, "Should report moved file path")
        assertTrue(result.newFilePath != null, "Should report new file path")

        val newFile = File(result.newFilePath!!)
        assertTrue(newFile.exists(), "File should exist at new location: ${result.newFilePath}")
        assertTrue(newFile.readText().contains("package com.example.variants.moveclass.billing"), "New file should have updated package")

        val oldFile = File(result.movedFilePath!!)
        assertTrue(!oldFile.exists(), "Old file should no longer exist at: ${result.movedFilePath}")

        val orderFile = File(sharedTempDir, "com/example/variants/moveclass/consumer/OrderService.kt")
        val orderContent = orderFile.readText()
        assertTrue(orderContent.contains("import com.example.variants.moveclass.billing.PaymentService"), "Import should be updated on disk. Content:\n$orderContent")
    }

    @Test
    fun `moves an interface file to new package directory`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(sharedTempDir),
            className = "com.example.variants.moveclass.original.Notifier",
            newFqcn = "com.example.variants.moveclass.events.Notifier",
            classpath = listOf(testProjectClasses),
            preview = false,
            parsedSources = sharedTempParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes")
        assertTrue(result.movedFilePath != null, "Should report moved file path")
        assertTrue(result.newFilePath != null, "Should report new file path")

        val newFile = File(result.newFilePath!!)
        assertTrue(newFile.exists(), "Interface file should exist at new location: ${result.newFilePath}")
        assertTrue(newFile.readText().contains("package com.example.variants.moveclass.events"), "New file should have updated package")

        val oldFile = File(result.movedFilePath!!)
        assertTrue(!oldFile.exists(), "Old interface file should no longer exist at: ${result.movedFilePath}")
    }

    @Test
    fun `rename class in same package updates class declaration`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.original.BillingService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes")
        val paymentChange = result.changes.firstOrNull { it.filePath.endsWith("PaymentService.kt") }
        assertTrue(paymentChange != null, "Should have a change for PaymentService.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(paymentChange.after.contains("class BillingService"), "Class declaration should be renamed. Content:\n${paymentChange.after}")
        assertTrue(!paymentChange.after.contains("class PaymentService"), "Old class name should be gone. Content:\n${paymentChange.after}")
        assertTrue(paymentChange.after.contains("package com.example.variants.moveclass.original"), "Package should remain unchanged. Content:\n${paymentChange.after}")
    }

    @Test
    fun `rename class in same package updates import in consumer files`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.original.BillingService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val orderChange = result.changes.firstOrNull { it.filePath.endsWith("moveclass/consumer/OrderService.kt") }
        assertTrue(orderChange != null, "Should have a change for consumer/OrderService.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(orderChange.after.contains("import com.example.variants.moveclass.original.BillingService"), "Import should use new class name. Content:\n${orderChange.after}")
        assertTrue(!orderChange.after.contains("PaymentService"), "Old class name should be gone. Content:\n${orderChange.after}")
    }

    @Test
    fun `rename class in same package renames file on disk`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(sharedTempDir),
            className = "com.example.variants.moveclass.original.InventoryService",
            newFqcn = "com.example.variants.moveclass.original.StockService",
            classpath = listOf(testProjectClasses),
            preview = false,
            parsedSources = sharedTempParsedSources,
        )

        assertTrue(result.newFilePath != null, "Should report new file path")
        val newFile = File(result.newFilePath!!)
        assertTrue(newFile.exists(), "New file should exist: ${result.newFilePath}")
        assertTrue(newFile.name == "StockService.kt", "File should be renamed. Actual: ${newFile.name}")
        assertTrue(newFile.readText().contains("class StockService"), "File content should have new class name")

        val oldFile = File(result.movedFilePath!!)
        assertTrue(!oldFile.exists(), "Old file should no longer exist: ${result.movedFilePath}")
    }

    @Test
    fun `move and rename updates package declaration and class name`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.BillingService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes")
        val paymentChange = result.changes.firstOrNull { it.filePath.endsWith("PaymentService.kt") }
        assertTrue(paymentChange != null, "Should have a change for PaymentService.kt")
        assertTrue(paymentChange.after.contains("package com.example.variants.moveclass.billing"), "Package should be updated. Content:\n${paymentChange.after}")
        assertTrue(paymentChange.after.contains("class BillingService"), "Class should be renamed. Content:\n${paymentChange.after}")
        assertTrue(!paymentChange.after.contains("class PaymentService"), "Old class name should be gone. Content:\n${paymentChange.after}")

        val orderChange = result.changes.firstOrNull { it.filePath.endsWith("OrderService.kt") }
        assertTrue(orderChange != null, "Consumer should be updated")
        assertTrue(orderChange.after.contains("import com.example.variants.moveclass.billing.BillingService"), "Import should have new package + new name. Content:\n${orderChange.after}")
    }

    @Test
    fun `move without rename preserves class name`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.PaymentService",
            newFqcn = "com.example.variants.moveclass.billing.PaymentService",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes")
        val paymentChange = result.changes.firstOrNull { it.filePath.endsWith("PaymentService.kt") }
        assertTrue(paymentChange != null, "Should have a change for PaymentService.kt")
        assertTrue(paymentChange.after.contains("class PaymentService"), "Class name should be preserved. Content:\n${paymentChange.after}")
        assertTrue(paymentChange.after.contains("package com.example.variants.moveclass.billing"), "Package should be updated. Content:\n${paymentChange.after}")
    }

    @Test
    fun `MoveClassResult JSON roundtrip preserves empty changes`() {
        val result = MoveClassResult(emptyList())

        val json = result.toJson()
        val deserialized = MoveClassResult.fromJson(json)

        assertEquals(result.changes, deserialized.changes)
    }

    @Test
    fun `MoveClassResult JSON roundtrip preserves error field`() {
        val result = MoveClassResult(
            changes = emptyList(),
            error = "Class Foo is defined in Bar.kt which also contains: Baz",
        )

        val json = result.toJson()
        val deserialized = MoveClassResult.fromJson(json)

        assertEquals(result.error, deserialized.error)
        assertTrue(deserialized.changes.isEmpty())
    }

    @Test
    fun `MoveClassResult JSON roundtrip preserves changes with paths`() {
        val result = MoveClassResult(
            changes = listOf(
                RenameChange(
                    filePath = "/path/to/File.kt",
                    before = "package com.old",
                    after = "package com.new",
                ),
            ),
            movedFilePath = "/path/to/old/File.kt",
            newFilePath = "/path/to/new/File.kt",
        )

        val json = result.toJson()
        val deserialized = MoveClassResult.fromJson(json)

        assertEquals(result.changes, deserialized.changes)
        assertEquals(result.movedFilePath, deserialized.movedFilePath)
        assertEquals(result.newFilePath, deserialized.newFilePath)
    }

    @Test
    fun `move Kt facade updates package declaration in file with top-level functions`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.CookieSupportKt",
            newFqcn = "com.example.variants.moveclass.http.CookieSupportKt",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.changes.isNotEmpty(), "Should detect changes when using Kt facade name. Result: $result")
        val cookieChange = result.changes.firstOrNull { it.filePath.endsWith("CookieSupport.kt") }
        assertTrue(cookieChange != null, "Should have a change for CookieSupport.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(cookieChange.after.contains("package com.example.variants.moveclass.http"), "Package declaration should be updated. Content:\n${cookieChange.after}")
    }

    @Test
    fun `move Kt facade updates class imports in consumer files`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.CookieSupportKt",
            newFqcn = "com.example.variants.moveclass.http.CookieSupportKt",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val consumerChange = result.changes.firstOrNull { it.filePath.endsWith("CookieConsumer.kt") }
        assertTrue(consumerChange != null, "Should have a change for CookieConsumer.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(consumerChange.after.contains("import com.example.variants.moveclass.http.CookieConfig"), "Class import should be updated. Content:\n${consumerChange.after}")
        assertTrue(!consumerChange.after.contains("import com.example.variants.moveclass.original.CookieConfig"), "Old class import should be gone. Content:\n${consumerChange.after}")
    }

    @Test
    fun `move Kt facade updates top-level function imports in consumer files`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.CookieSupportKt",
            newFqcn = "com.example.variants.moveclass.http.CookieSupportKt",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val consumerChange = result.changes.firstOrNull { it.filePath.endsWith("CookieConsumer.kt") }
        assertTrue(consumerChange != null, "Should have a change for CookieConsumer.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(consumerChange.after.contains("import com.example.variants.moveclass.http.extractCookie"), "Function import should be updated. Content:\n${consumerChange.after}")
        assertTrue(consumerChange.after.contains("import com.example.variants.moveclass.http.validateCookie"), "Function import should be updated. Content:\n${consumerChange.after}")
        assertTrue(!consumerChange.after.contains("import com.example.variants.moveclass.original.extractCookie"), "Old function import should be gone. Content:\n${consumerChange.after}")
        assertTrue(!consumerChange.after.contains("import com.example.variants.moveclass.original.validateCookie"), "Old function import should be gone. Content:\n${consumerChange.after}")
    }

    @Test
    fun `move Kt facade reports correct moved and new file paths`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.CookieSupportKt",
            newFqcn = "com.example.variants.moveclass.http.CookieSupportKt",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        assertTrue(result.movedFilePath != null, "Should report moved file path")
        assertTrue(result.movedFilePath!!.endsWith("CookieSupport.kt"), "Moved path should point to CookieSupport.kt, got: ${result.movedFilePath}")
        assertTrue(result.newFilePath != null, "Should report new file path")
        assertTrue(result.newFilePath!!.contains("moveclass/http/CookieSupport.kt".replace("/", File.separator)), "New path should be in http package. Got: ${result.newFilePath}")
    }

    @Test
    fun `isKtFacadeName detects Kt suffix`() {
        assertTrue(MoveClassRewriter.isKtFacadeName("com.example.FooKt"))
        assertTrue(MoveClassRewriter.isKtFacadeName("com.example.CookieSupportKt"))
    }

    @Test
    fun `isKtFacadeName rejects non-Kt names`() {
        assertTrue(!MoveClassRewriter.isKtFacadeName("com.example.Foo"))
        assertTrue(!MoveClassRewriter.isKtFacadeName("com.example.FooKtService"))
    }

    @Test
    fun `isKtFacadeName rejects bare Kt`() {
        assertTrue(!MoveClassRewriter.isKtFacadeName("com.example.Kt"))
    }

    @Test
    fun `extractDeclaredClassNames finds top-level classes interfaces and objects`() {
        val source = """
            package com.example
            
            data class CookieConfig(val name: String)
            
            sealed class NinExtraction {
                data class Success(val nin: String) : NinExtraction()
                object NotFound : NinExtraction()
            }
            
            interface Validator
            
            internal object Registry
            
            fun topLevelFunction() {}
        """.trimIndent()

        val names = MoveClassRewriter.extractDeclaredClassNames(source)

        assertTrue(names.contains("CookieConfig"), "Should find data class. Found: $names")
        assertTrue(names.contains("NinExtraction"), "Should find sealed class. Found: $names")
        assertTrue(!names.contains("Success"), "Nested classes move with their outer class, they aren't siblings. Found: $names")
        assertTrue(!names.contains("NotFound"), "A nested object is not a sibling. Found: $names")
        assertTrue(names.contains("Validator"), "Should find interface. Found: $names")
        assertTrue(names.contains("Registry"), "Should find object. Found: $names")
        assertTrue(!names.contains("topLevelFunction"), "Should not include functions. Found: $names")
    }

    @Test
    fun `extractDeclaredClassNames finds classes with visibility modifiers and annotations`() {
        // Regression: visibility modifiers were previously unmatched, so `internal class` in a file not
        // named after the class was undetectable -> the move silently produced (0 files) and left a stale package.
        val source = """
            package com.example

            internal class RedisCache
            public class PublicThing
            private object PrivateObj

            @Component
            internal class Annotated

            @Named("x") class SameLineAnnotated
        """.trimIndent()

        val names = MoveClassRewriter.extractDeclaredClassNames(source)

        assertTrue(names.contains("RedisCache"), "Should find internal class. Found: $names")
        assertTrue(names.contains("PublicThing"), "Should find public class. Found: $names")
        assertTrue(names.contains("PrivateObj"), "Should find private object. Found: $names")
        assertTrue(names.contains("Annotated"), "Should find annotated internal class. Found: $names")
        assertTrue(names.contains("SameLineAnnotated"), "Should find same-line-annotated class. Found: $names")
    }

    @Test
    fun `move Kt facade does not modify files that dont reference the moved file`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.CookieSupportKt",
            newFqcn = "com.example.variants.moveclass.http.CookieSupportKt",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val shippingChange = result.changes.firstOrNull { it.filePath.endsWith("ShippingService.kt") }
        assertTrue(shippingChange == null, "ShippingService should NOT be changed. Changed files: ${result.changes.map { it.filePath }}")
    }

    @Test
    fun `move Kt facade does not rewrite imports of sibling classes in the same package`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.CookieSupportKt",
            newFqcn = "com.example.variants.moveclass.http.CookieSupportKt",
            classpath = listOf(testProjectClasses),
            preview = true,
            parsedSources = cachedParsedSources,
        )

        val orderChange = result.changes.firstOrNull { it.filePath.endsWith("OrderService.kt") }
        assertTrue(orderChange == null, "OrderService imports PaymentService from same package but should NOT be changed when moving CookieSupportKt. Changed files: ${result.changes.map { it.filePath }}")

        val reportChange = result.changes.firstOrNull { it.filePath.endsWith("ReportService.kt") }
        assertTrue(reportChange == null, "ReportService imports PaymentService from same package but should NOT be changed when moving CookieSupportKt. Changed files: ${result.changes.map { it.filePath }}")
    }

    @Test
    fun `moved file gets imports for former same-package classes it references`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.OrderService",
            newFqcn = "com.example.variants.moveclass.billing.OrderService",
            classpath = listOf(testProjectClasses),
            preview = true,
        )

        val movedChange = result.changes.firstOrNull { it.filePath.endsWith("original/OrderService.kt") }
        assertTrue(movedChange != null, "Should have a change for OrderService.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(movedChange!!.after.contains("package com.example.variants.moveclass.billing"), "Package should be updated")
        assertTrue(movedChange.after.contains("import com.example.variants.moveclass.original.PaymentService"), "Should add import for PaymentService (former same-package class)")
        assertTrue(movedChange.after.contains("import com.example.variants.moveclass.original.InventoryService"), "Should add import for InventoryService (former same-package class)")
        assertTrue(movedChange.after.contains("import com.example.variants.moveclass.original.Notifier"), "Should add import for Notifier (former same-package interface)")
    }

    @Test
    fun `moving named class also updates consumer imports of top-level declarations from same file`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.Metrics",
            newFqcn = "com.example.variants.moveclass.billing.Metrics",
            classpath = listOf(testProjectClasses),
            preview = true,
        )

        val consumerChange = result.changes.firstOrNull { it.filePath.endsWith("MetricsConsumer.kt") }
        assertTrue(consumerChange != null, "Should update MetricsConsumer.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(consumerChange!!.after.contains("import com.example.variants.moveclass.billing.metricsRegistry"), "Should update top-level val import. Content:\n${consumerChange.after}")
        assertTrue(!consumerChange.after.contains("import com.example.variants.moveclass.original.metricsRegistry"), "Old top-level val import should be gone. Content:\n${consumerChange.after}")
    }

    @Test
    fun `moving named class from multi-class file returns error listing siblings`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.EventProcessor",
            newFqcn = "com.example.variants.moveclass.events.EventProcessor",
            classpath = listOf(testProjectClasses),
            preview = true,
        )

        // EventProcessor lives in Events.kt which also contains Event
        assertTrue(result.error != null, "Should return error. Got: $result")
        assertTrue(result.error!!.contains("Event"), "Error should mention sibling class 'Event'. Error: ${result.error}")
        assertTrue(result.error!!.contains("Events.kt"), "Error should mention the file name. Error: ${result.error}")
        assertTrue(result.changes.isEmpty(), "Should have no changes when multi-class file detected")
    }

    @Test
    fun `the multi-class error gives a runnable move-file command for the build tool in use`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.EventProcessor",
            newFqcn = "com.example.variants.moveclass.events.EventProcessor",
            classpath = listOf(testProjectClasses),
            preview = true,
        )

        val maven = no.f12.codenavigator.registry.DocTemplate.render(result.error!!, no.f12.codenavigator.registry.BuildTool.MAVEN)
        assertTrue(maven.contains("-Dfrom-file=src/main/kotlin/com/example/variants/moveclass/original/Events.kt -Dto-package=com.example.variants.moveclass.events"), maven)
        assertTrue(maven.contains("move-file") && !maven.contains("cnavMoveFile"), maven)
    }

    @Test
    fun `moving named class from multi-class file with allowMultiClass moves entire file`() {
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.EventProcessor",
            newFqcn = "com.example.variants.moveclass.events.EventProcessor",
            classpath = listOf(testProjectClasses),
            preview = true,
            allowMultiClass = true,
        )

        // With allowMultiClass=true, the entire file moves as before
        assertTrue(
            result.movedFilePath != null && result.movedFilePath!!.endsWith("Events.kt"),
            "Should find Events.kt even though class name doesn't match filename. movedFilePath: ${result.movedFilePath}",
        )

        // Both classes in the file should have their consumer imports updated
        val consumerChange = result.changes.firstOrNull { it.filePath.endsWith("EventConsumer.kt") }
        assertTrue(consumerChange != null, "Should update EventConsumer.kt. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(
            consumerChange!!.after.contains("import com.example.variants.moveclass.events.EventProcessor"),
            "Should update EventProcessor import",
        )
        assertTrue(
            consumerChange.after.contains("import com.example.variants.moveclass.events.Event"),
            "Should also update Event import (co-located in same file, moves with it). Content:\n${consumerChange.after}",
        )
    }

    @Test
    fun `moving a multi-class file with a top-level function adds a new import to a same-package caller that had none`() {
        // Same bug as MoveFileRewriterTest's Kt-facade case, but for the moveMultiClassFile path:
        // Events.kt (multi-class file: Event, EventProcessor) also declares a top-level function
        // describeEvent(). EventLogger.kt, in the SAME package, calls it unqualified — no import
        // exists to rewrite. replacePackageImports only rewrites existing imports in OTHER packages;
        // it never adds a new one for a former same-package caller.
        val result = MoveClassRewriter.move(
            sourceRoots = listOf(testProjectSrc),
            className = "com.example.variants.moveclass.original.EventProcessor",
            newFqcn = "com.example.variants.moveclass.events.EventProcessor",
            classpath = listOf(testProjectClasses),
            preview = true,
            allowMultiClass = true,
        )

        val loggerChange = result.changes.firstOrNull { it.filePath.endsWith("EventLogger.kt") }
        assertTrue(loggerChange != null, "Should update EventLogger.kt with a new import. Changed files: ${result.changes.map { it.filePath }}")
        assertTrue(
            loggerChange!!.after.contains("import com.example.variants.moveclass.events.describeEvent"),
            "Should add a new import for the moved top-level function, got:\n${loggerChange.after}",
        )
    }

    @Test
    fun `move errors and writes nothing when destination file already holds a different class`() {
        val tempDir = Files.createTempDirectory("cnav-test-moveclass-collide").toFile()
        val sourceFile = File(tempDir, "com/app/polls/UserPollsService.kt").apply {
            parentFile.mkdirs()
            writeText("package com.app.polls\n\nclass UserPollsService { fun a() = \"moving-me\" }\n")
        }
        val destFile = File(tempDir, "com/app/polls/model/UserPollsService.kt").apply {
            parentFile.mkdirs()
            writeText("package com.app.polls.model\n\nclass UserPollsService { fun b() = \"already-here\" }\n")
        }

        val result = MoveClassRewriter.move(
            sourceRoots = listOf(tempDir),
            className = "com.app.polls.UserPollsService",
            newFqcn = "com.app.polls.model.UserPollsService",
            preview = false,
        )

        assertTrue(result.error != null, "Should return an error. Got: $result")
        assertTrue(result.error!!.contains("already exists"), "Error should explain the collision. Error: ${result.error}")
        assertTrue(result.changes.isEmpty(), "Should have no changes on collision")
        // No writes: destination keeps its original class, source is not deleted.
        assertTrue(destFile.readText().contains("already-here"), "Destination must not be overwritten. Content:\n${destFile.readText()}")
        assertTrue(sourceFile.exists(), "Source must not be deleted when the move is refused")
    }

}
