package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cohesion, move-suggest and structure give the same answer for the same code, however the classes were scanned. */
class CohesionConsistencyTest {

    private fun dep(from: String, to: String) =
        PackageDependency(PackageName(from.substringBeforeLast('.', "")), PackageName(to.substringBeforeLast('.', "")), ClassName(from), ClassName(to))

    private val deps = listOf(
        dep("app.users.A", "app.users.web.W"), dep("app.users.B", "app.orders.O"), dep("app.users.C", "app.billing.X"),
        dep("app.orders.O", "app.users.A"), dep("app.orders.P", "app.billing.Y"), dep("app.billing.X", "app.orders.P"),
        dep("app.billing.Y", "app.users.B"), dep("app.users.web.W", "app.users.A"),
    )

    @Test
    fun `the detail of a package counts its parent and child packages as internal, like its score`() {
        val score = CohesionScorer.score(deps).entries.single { it.packageName.value == "app.users" }
        val detail = CohesionScorer.detail(deps, PackageName("app.users"))

        assertEquals(score.internalEdges, detail.sumOf { it.internalEdges })
        assertEquals(score.externalEdges, detail.sumOf { it.externalEdges })
    }

    @Test
    fun `ties are ordered by name, not by scan order`() {
        val reversed = deps.reversed()

        assertEquals(CohesionScorer.score(deps), CohesionScorer.score(reversed))
        assertEquals(CohesionScorer.detail(deps, PackageName("app.users")), CohesionScorer.detail(reversed, PackageName("app.users")))
        assertEquals(MoveSuggester.suggest(deps), MoveSuggester.suggest(reversed))
        assertEquals(StructureGrouper.group(MoveSuggester.suggest(deps), 9, minGroupSize = 1), StructureGrouper.group(MoveSuggester.suggest(reversed), 9, minGroupSize = 1))
    }

    @Test
    fun `classes in the default package don't make a nameless feature`() {
        val result = CohesionScorer.score(deps + dep("Main", "app.users.A") + dep("Util", "Main"))

        assertTrue(result.features.none { it.feature.value.isEmpty() }, "${result.features}")
    }
}
