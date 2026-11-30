package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A lambda or object expression compiled to its own class is only constructed by the method that writes it;
 * nothing in bytecode calls its body. The call graph links the construction to the body.
 */
class AnonymousBodyLinkTest {

    private fun ref(cls: String, method: String) = MethodRef(ClassName("p.$cls"), method)

    private val outer = ref("Svc", "removeAll")
    private val lambdaClass = "Svc\$removeAll\$2"
    private val lambdaInit = ref(lambdaClass, "<init>")
    private val lambdaBody = ref(lambdaClass, "invokeSuspend")
    private val delete = ref("Repo", "delete")

    private fun graph(edges: Map<MethodRef, Set<MethodRef>>, declared: Map<String, Set<String>>) =
        CallGraph(edges, declaredMethods = declared.mapKeys { ClassName("p.${it.key}") })

    @Test
    fun `constructing a suspend lambda calls its body`() {
        val g = graph(
            mapOf(outer to setOf(lambdaInit), lambdaBody to setOf(delete)),
            mapOf(lambdaClass to setOf("<init>", "invokeSuspend", "create", "invoke")),
        )

        val callees = g.calleesOf(outer.className, outer.methodName)
        assertEquals(setOf(lambdaInit, lambdaBody), callees, "only invokeSuspend: invoke and create are coroutine plumbing")
        assertTrue(outer in g.callersOf(lambdaBody.className, lambdaBody.methodName))
    }

    @Test
    fun `a plain lambda class links its invoke`() {
        val g = graph(mapOf(outer to setOf(lambdaInit)), mapOf(lambdaClass to setOf("<init>", "invoke")))

        assertTrue(ref(lambdaClass, "invoke") in g.calleesOf(outer.className, outer.methodName))
    }

    @Test
    fun `an object expression's methods are linked too`() {
        val objectClass = "Svc\$start\$1"
        val start = ref("Svc", "start")
        val g = graph(
            mapOf(start to setOf(ref(objectClass, "<init>"))),
            mapOf(objectClass to setOf("<init>", "run")),
        )

        assertTrue(ref(objectClass, "run") in g.calleesOf(start.className, start.methodName))
    }

    @Test
    fun `a suspend function's continuation is not linked - its body calls the function back`() {
        val remove = ref("Svc", "remove")
        val continuation = "Svc\$remove\$1"
        val g = graph(
            mapOf(remove to setOf(ref(continuation, "<init>")), ref(continuation, "invokeSuspend") to setOf(remove)),
            mapOf(continuation to setOf("<init>", "invokeSuspend")),
        )

        assertEquals(setOf(ref(continuation, "<init>")), g.calleesOf(remove.className, remove.methodName))
    }

    @Test
    fun `named nested classes are not linked`() {
        val build = ref("Svc", "build")
        val g = graph(mapOf(build to setOf(ref("Svc\$Builder", "<init>"))), mapOf("Svc\$Builder" to setOf("<init>", "build")))

        assertEquals(setOf(ref("Svc\$Builder", "<init>")), g.calleesOf(build.className, build.methodName))
    }

    @Test
    fun `the linked edges survive the cache`() {
        val g = graph(
            mapOf(outer to setOf(lambdaInit), lambdaBody to setOf(delete)),
            mapOf(lambdaClass to setOf("<init>", "invokeSuspend")),
        )
        val file = kotlin.io.path.createTempFile("call-graph", ".cache").toFile()

        CallGraphCache.write(file, g)

        assertTrue(lambdaBody in CallGraphCache.read(file).calleesOf(outer.className, outer.methodName))
    }

    @Test
    fun `a non-capturing lambda class fetched through its INSTANCE field is linked like a constructed one`() {
        val g = graph(
            mapOf(outer to setOf(ref(lambdaClass, "<field:INSTANCE>")), ref(lambdaClass, "invoke") to setOf(delete)),
            mapOf(lambdaClass to setOf("<init>", "invoke", "<clinit>")),
        )

        assertTrue(outer in g.callersOf(ClassName("p.$lambdaClass"), "invoke"))
    }

    @Test
    fun `a lambda body nothing reaches is linked to the method its name belongs to`() {
        val nested = "Routes\$register\$1\$1\$1"
        val parent = "Routes\$register\$1"
        val register = ref("Routes", "register")
        val g = graph(
            mapOf(ref(nested, "invokeSuspend") to setOf(delete), ref("Svc", "removeAll\$lambda\$0\$lambda\$1") to setOf(delete)),
            mapOf(
                "Routes" to setOf("register"),
                nested to setOf("<init>", "invokeSuspend", "invoke", "create"),
                parent to setOf("<init>", "invoke"),
                "Svc" to setOf("removeAll", "removeAll\$lambda\$0\$lambda\$1"),
            ),
        )

        assertTrue(ref("Svc", "removeAll") in g.callersOf(ClassName("p.Svc"), "removeAll\$lambda\$0\$lambda\$1"))
        assertEquals(setOf(ref(parent, "invoke")), g.callersOf(ClassName("p.$nested"), "invokeSuspend"), "a nested lambda is written in the lambda around it")
        assertEquals(setOf(register), g.callersOf(ClassName("p.$parent"), "invoke"))
    }

    @Test
    fun `a coroutine continuation calling its own function back is not a caller`() {
        val submit = ref("Svc", "submit")
        val continuation = "Svc\$submit\$1"
        val g = graph(
            mapOf(submit to setOf(ref(continuation, "<init>"), delete), ref(continuation, "invokeSuspend") to setOf(submit)),
            mapOf("Svc" to setOf("submit"), continuation to setOf("<init>", "invokeSuspend")),
        )

        assertEquals(emptySet(), g.callersOf(submit.className, "submit"))
    }

    @Test
    fun `every compiler-made body maps to the source method it is written in`() {
        val g = graph(
            emptyMap(),
            mapOf(
                "Routes" to setOf("register"),
                "Routes\$register\$1" to setOf("<init>", "invoke"),
                "Routes\$register\$1\$1" to setOf("<init>", "invokeSuspend", "invoke", "create"),
                "Svc" to setOf("removeAll", "removeAll\$lambda\$0\$lambda\$1", "removeAll\$lambda\$0"),
            ),
        )
        val register = ref("Routes", "register")

        assertEquals(register, g.sourceMethodOf(ref("Routes\$register\$1\$1", "invokeSuspend")))
        assertEquals(ref("Svc", "removeAll"), g.sourceMethodOf(ref("Svc", "removeAll\$lambda\$0\$lambda\$1")))
        assertEquals(register, g.sourceMethodOf(register))
    }

    @Test
    fun `a lambda class named after the local variable it is assigned to maps to its function`() {
        val body = "Svc\$createOrUpdate\$result\$1"
        val g = graph(emptyMap(), mapOf("Svc" to setOf("createOrUpdate"), body to setOf("<init>", "invokeSuspend", "invoke", "create")))

        assertEquals(ref("Svc", "createOrUpdate"), g.sourceMethodOf(ref(body, "invokeSuspend")))
        assertEquals(ref("Svc", "createOrUpdate"), g.sourceMethodOf(ref(body, "invoke")))
    }

    @Test
    fun `a private suspend function's continuation calling back through its accessor is not a caller`() {
        val fn = ref("Svc", "createOrUpdateUser")
        val accessor = ref("Svc", "access\$createOrUpdateUser")
        val continuation = "Svc\$createOrUpdateUser\$1"
        val g = graph(
            mapOf(
                fn to setOf(ref(continuation, "<init>")),
                ref(continuation, "invokeSuspend") to setOf(accessor),
                accessor to setOf(fn),
                ref("Svc", "submit") to setOf(fn),
            ),
            mapOf("Svc" to setOf("createOrUpdateUser", "access\$createOrUpdateUser", "submit"), continuation to setOf("<init>", "invokeSuspend")),
        )

        assertEquals(setOf(ref("Svc", "submit"), accessor), g.callersOf(fn.className, fn.methodName))
    }

    @Test
    fun `a lambda method with indexes after the lambda index maps to its function`() {
        val g = graph(emptyMap(), mapOf("RoutesKt" to setOf("register", "register\$lambda\$0\$0")))

        assertEquals(ref("RoutesKt", "register"), g.sourceMethodOf(ref("RoutesKt", "register\$lambda\$0\$0")))
    }

    @Test
    fun `a lambda in a function with a mangled JVM name (Result or value-class return) maps to that function`() {
        val body = "Client\$submitBooking\$2"
        val g = graph(emptyMap(), mapOf("Client" to setOf("submitBooking-gIAlu-s"), body to setOf("<init>", "invokeSuspend", "invoke", "create")))

        assertEquals(ref("Client", "submitBooking-gIAlu-s"), g.sourceMethodOf(ref(body, "invokeSuspend")))
    }

    @Test
    fun `calls between a lambda class's own plumbing methods are not callers`() {
        val g = graph(
            mapOf(
                outer to setOf(lambdaInit),
                ref(lambdaClass, "invoke") to setOf(ref(lambdaClass, "create"), lambdaBody, ref(lambdaClass, "invoke")),
                ref(lambdaClass, "create") to setOf(lambdaInit),
                lambdaBody to setOf(delete),
            ),
            mapOf(lambdaClass to setOf("<init>", "invokeSuspend", "create", "invoke")),
        )

        assertEquals(setOf(outer), g.callersOf(lambdaBody.className, lambdaBody.methodName))
    }
}
