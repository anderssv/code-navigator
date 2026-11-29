package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import kotlin.test.Test
import kotlin.test.assertEquals

/** The ring impact of moving a type into its single owner counts what the type brings along, not just what goes away. */
class TypeAffinityRingImpactTest {

    private fun dep(from: String, to: String) =
        PackageDependency(PackageName(from.substringBeforeLast('.')), PackageName(to.substringBeforeLast('.')), ClassName(from), ClassName(to))

    @Test
    fun `the moved type's own dependencies come with it`() {
        // x: ring 0; t -> x: ring 1; o -> t: ring 2. Moving T into o makes o depend on x: ring 1, a drop of 1, not 2.
        val deps = listOf(dep("o.O", "t.T"), dep("t.T", "x.X"))

        val result = TypeAffinityBuilder.analyze(deps, PackageName("t"), threshold = 1)

        assertEquals(1, result.singleOwnerTypes.single().ringImpact)
    }
}
