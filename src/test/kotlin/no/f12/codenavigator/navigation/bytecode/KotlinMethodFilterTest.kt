package no.f12.codenavigator.navigation.bytecode

import no.f12.codenavigator.navigation.*

import no.f12.codenavigator.navigation.bytecode.KotlinMethodFilter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KotlinMethodFilterTest {

    @Test
    fun `excludes constructors`() {
        assertTrue(KotlinMethodFilter.isGenerated("<init>"))
    }

    @Test
    fun `excludes static initializers`() {
        assertTrue(KotlinMethodFilter.isGenerated("<clinit>"))
    }

    @Test
    fun `excludes data class methods - toString hashCode equals copy`() {
        assertTrue(KotlinMethodFilter.isGenerated("toString"))
        assertTrue(KotlinMethodFilter.isGenerated("hashCode"))
        assertTrue(KotlinMethodFilter.isGenerated("equals"))
        assertTrue(KotlinMethodFilter.isGenerated("copy"))
    }

    @Test
    fun `excludes data class componentN methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("component1"))
        assertTrue(KotlinMethodFilter.isGenerated("component2"))
        assertTrue(KotlinMethodFilter.isGenerated("component99"))
    }

    @Test
    fun `excludes copy dollar default`() {
        assertTrue(KotlinMethodFilter.isGenerated("copy\$default"))
    }

    @Test
    fun `excludes access dollar bridge methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("access\$getDb\$p"))
        assertTrue(KotlinMethodFilter.isGenerated("access\$setName"))
    }

    @Test
    fun `excludes lambda methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("invoke\$lambda\$0"))
    }

    @Test
    fun `does not exclude lambda methods when treatLambdaBodyAsGenerated is false`() {
        // A $lambda$-named method can be a real call site (e.g. a DSL block's body), not just a
        // synthetic bridge — the caller-position query needs to see it.
        assertFalse(KotlinMethodFilter.isGenerated("registerV1Routes\$lambda\$0\$0", treatLambdaBodyAsGenerated = false))
    }

    @Test
    fun `still excludes other generated patterns when treatLambdaBodyAsGenerated is false`() {
        assertTrue(KotlinMethodFilter.isGenerated("<init>", treatLambdaBodyAsGenerated = false))
        assertTrue(KotlinMethodFilter.isGenerated("access\$doWork", treatLambdaBodyAsGenerated = false))
        assertTrue(KotlinMethodFilter.isGenerated("component1", treatLambdaBodyAsGenerated = false))
    }

    @Test
    fun `allows normal user-defined methods`() {
        assertFalse(KotlinMethodFilter.isGenerated("process"))
        assertFalse(KotlinMethodFilter.isGenerated("findUser"))
        assertFalse(KotlinMethodFilter.isGenerated("handleRequest"))
    }

    @Test
    fun `excludes enum generated methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("\$values"))
        assertTrue(KotlinMethodFilter.isGenerated("valueOf"))
        assertTrue(KotlinMethodFilter.isGenerated("values"))
    }

    @Test
    fun `excludes inline value class generated methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("box-impl"))
        assertTrue(KotlinMethodFilter.isGenerated("unbox-impl"))
        assertTrue(KotlinMethodFilter.isGenerated("equals-impl"))
        assertTrue(KotlinMethodFilter.isGenerated("hashCode-impl"))
        assertTrue(KotlinMethodFilter.isGenerated("toString-impl"))
        assertTrue(KotlinMethodFilter.isGenerated("equals-impl0"))
        assertTrue(KotlinMethodFilter.isGenerated("constructor-impl"))
    }

    @Test
    fun `excludes main entry point`() {
        assertTrue(KotlinMethodFilter.isGenerated("main"))
    }

    @Test
    fun `excludes dollar-default bridge methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("renderAdminPage\$default"))
        assertTrue(KotlinMethodFilter.isGenerated("adminCalendarWrapper\$default"))
        assertTrue(KotlinMethodFilter.isGenerated("getUserPolls\$default"))
        assertTrue(KotlinMethodFilter.isGenerated("configureHTTP\$default"))
    }

    @Test
    fun `excludes dollar-dollar-forInline methods`() {
        assertTrue(KotlinMethodFilter.isGenerated("withAdminPoll\$\$forInline"))
    }

    @Test
    fun `does not exclude normal methods containing default or inline`() {
        assertFalse(KotlinMethodFilter.isGenerated("getDefaultValue"))
        assertFalse(KotlinMethodFilter.isGenerated("setDefaultConfig"))
        assertFalse(KotlinMethodFilter.isGenerated("inlineHelper"))
    }

    @Test
    fun `excludes name-mangled copy methods for inline value class parameters`() {
        assertTrue(KotlinMethodFilter.isGenerated("copy-H3nQObg"))
        assertTrue(KotlinMethodFilter.isGenerated("copy-H3nQObg\$default"))
        assertTrue(KotlinMethodFilter.isGenerated("copy-abc123XY"))
        assertTrue(KotlinMethodFilter.isGenerated("copy-abc123XY\$default"))
    }
}

class KotlinMethodFilterCallerRoleTest {
    @org.junit.jupiter.api.Test
    fun `main is real code in the caller role, so its calls are not dropped`() {
        kotlin.test.assertFalse(KotlinMethodFilter.isGenerated("main", treatLambdaBodyAsGenerated = false, treatInitializersAsGenerated = false))
        kotlin.test.assertTrue(KotlinMethodFilter.isGenerated("main"))
    }
}

class MangledCopyTest {
    @org.junit.jupiter.api.Test
    fun `copy with a hash containing - or _ is generated`() {
        for (name in listOf("copy-abc", "copy-a_b", "copy-a-b", "copy-IoAF18A\$default", "copy-_x-")) {
            kotlin.test.assertTrue(KotlinMethodFilter.isGenerated(name), name)
        }
    }
}

class CapitalisedPropertyAccessorTest {
    @org.junit.jupiter.api.Test
    fun `accessors of capitalised properties are recognised`() {
        kotlin.test.assertTrue(KotlinMethodFilter.isAccessorForField("getBUSINESS_ZONE", setOf("BUSINESS_ZONE")))
        kotlin.test.assertTrue(KotlinMethodFilter.isAccessorForField("getURL", setOf("URL")))
        kotlin.test.assertTrue(KotlinMethodFilter.isAccessorForField("getAppId", setOf("appId")))
        kotlin.test.assertEquals("BUSINESS_ZONE", KotlinMethodFilter.propertyName("BUSINESS_ZONE"))
    }
}
