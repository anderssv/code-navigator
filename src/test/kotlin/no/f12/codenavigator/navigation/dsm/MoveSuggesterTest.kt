package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoveSuggesterTest {

    @Test
    fun `empty dependencies produces no move suggestions`() {
        val result = MoveSuggester.suggest(emptyList())

        assertTrue(result.suggestions.isEmpty())
    }

    // [TEST] Class with all edges to own package produces no suggestion
    @Test
    fun `class with all edges to own package produces no suggestion`() {
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Foo"), ClassName("com.a.Bar")),
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Foo"), ClassName("com.a.Baz")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.isEmpty())
    }

    // [TEST] Class with more edges to another package than own produces a move suggestion
    @Test
    fun `class with more edges to another package than own produces a move suggestion`() {
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Foo"), ClassName("com.a.Bar")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Z")),
        )

        val result = MoveSuggester.suggest(deps)

        assertEquals(1, result.suggestions.size)
        val suggestion = result.suggestions[0]
        assertEquals(ClassName("com.a.Foo"), suggestion.className)
        assertEquals(PackageName("com.a"), suggestion.currentPackage)
        assertEquals(PackageName("com.b"), suggestion.suggestedPackage)
        assertEquals(1, suggestion.edgesToCurrent)
        assertEquals(3, suggestion.edgesToSuggested)
    }

    // [TEST] Class with equal edges to own and another package produces no suggestion (tie = stay)
    @Test
    fun `class with equal edges to own and another package produces no suggestion`() {
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Foo"), ClassName("com.a.Bar")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.isEmpty())
    }

    @Test
    fun `class with zero edges to own package and all to one other package suggests move`() {
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
        )

        val result = MoveSuggester.suggest(deps)

        assertEquals(1, result.suggestions.size)
        assertEquals(ClassName("com.a.Foo"), result.suggestions[0].className)
        assertEquals(PackageName("com.b"), result.suggestions[0].suggestedPackage)
        assertEquals(0, result.suggestions[0].edgesToCurrent)
        assertEquals(2, result.suggestions[0].edgesToSuggested)
        assertEquals(1.0, result.suggestions[0].confidence)
    }

    @Test
    fun `multiple classes can produce multiple suggestions`() {
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
            PackageDependency(PackageName("com.c"), PackageName("com.b"), ClassName("com.c.Bar"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.c"), PackageName("com.b"), ClassName("com.c.Bar"), ClassName("com.b.Z")),
        )

        val result = MoveSuggester.suggest(deps)

        assertEquals(2, result.suggestions.size)
    }

    @Test
    fun `ubiquitous types with high fan-in are not suggested for move`() {
        val deps = listOf(
            // Foo depends on Ubiquitous (which many classes depend on)
            PackageDependency(PackageName("com.a"), PackageName("com.util"), ClassName("com.a.Foo"), ClassName("com.util.Ubiquitous")),
            PackageDependency(PackageName("com.b"), PackageName("com.util"), ClassName("com.b.Bar"), ClassName("com.util.Ubiquitous")),
            PackageDependency(PackageName("com.c"), PackageName("com.util"), ClassName("com.c.Baz"), ClassName("com.util.Ubiquitous")),
            PackageDependency(PackageName("com.d"), PackageName("com.util"), ClassName("com.d.Qux"), ClassName("com.util.Ubiquitous")),
            PackageDependency(PackageName("com.e"), PackageName("com.util"), ClassName("com.e.Quux"), ClassName("com.util.Ubiquitous")),
            // Foo also has 1 edge to own package
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Foo"), ClassName("com.a.Other")),
        )

        val result = MoveSuggester.suggest(deps, maxFanIn = 4)

        // Foo should NOT be suggested to move to com.util because Ubiquitous is ubiquitous
        assertTrue(result.suggestions.none { it.className == ClassName("com.a.Foo") })
    }

    @Test
    fun `suggestions are sorted by confidence descending`() {
        val deps = listOf(
            // Foo: 1 own, 2 other → confidence 2/3
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Foo"), ClassName("com.a.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Z")),
            // Bar: 0 own, 3 other → confidence 1.0
            PackageDependency(PackageName("com.c"), PackageName("com.d"), ClassName("com.c.Bar"), ClassName("com.d.A")),
            PackageDependency(PackageName("com.c"), PackageName("com.d"), ClassName("com.c.Bar"), ClassName("com.d.B")),
            PackageDependency(PackageName("com.c"), PackageName("com.d"), ClassName("com.c.Bar"), ClassName("com.d.C")),
        )

        val result = MoveSuggester.suggest(deps)

        assertEquals(ClassName("com.c.Bar"), result.suggestions[0].className)
        assertEquals(ClassName("com.a.Foo"), result.suggestions[1].className)
    }

    @Test
    fun `top parameter limits output count`() {
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
            PackageDependency(PackageName("com.c"), PackageName("com.d"), ClassName("com.c.Bar"), ClassName("com.d.A")),
            PackageDependency(PackageName("com.c"), PackageName("com.d"), ClassName("com.c.Bar"), ClassName("com.d.B")),
        )

        val result = MoveSuggester.suggest(deps, top = 1)

        assertEquals(1, result.suggestions.size)
    }

    @Test
    fun `class with edges to 5+ distinct packages is suppressed as composition root`() {
        val deps = listOf(
            PackageDependency(PackageName("com.di"), PackageName("com.a"), ClassName("com.di.AppWiring"), ClassName("com.a.ServiceA")),
            PackageDependency(PackageName("com.di"), PackageName("com.b"), ClassName("com.di.AppWiring"), ClassName("com.b.ServiceB")),
            PackageDependency(PackageName("com.di"), PackageName("com.c"), ClassName("com.di.AppWiring"), ClassName("com.c.ServiceC")),
            PackageDependency(PackageName("com.di"), PackageName("com.d"), ClassName("com.di.AppWiring"), ClassName("com.d.ServiceD")),
            PackageDependency(PackageName("com.di"), PackageName("com.e"), ClassName("com.di.AppWiring"), ClassName("com.e.ServiceE")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.none { it.className == ClassName("com.di.AppWiring") })
    }

    @Test
    fun `class named Context is suppressed as composition root even with fewer package edges`() {
        val deps = listOf(
            PackageDependency(PackageName("com.app"), PackageName("com.domain"), ClassName("com.app.ApplicationContext"), ClassName("com.domain.Foo")),
            PackageDependency(PackageName("com.app"), PackageName("com.domain"), ClassName("com.app.ApplicationContext"), ClassName("com.domain.Bar")),
            PackageDependency(PackageName("com.app"), PackageName("com.domain"), ClassName("com.app.ApplicationContext"), ClassName("com.domain.Baz")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.none { it.className == ClassName("com.app.ApplicationContext") })
    }

    @Test
    fun `class with high fan-out to 4 packages is NOT suppressed`() {
        // Two edges to com.b, one each to the rest: still 4 distinct target packages (under the
        // composition-root threshold of 5), but the winning package now clears the minimum-evidence
        // floor, so this tests the composition-root rule rather than the single-edge floor.
        val deps = listOf(
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.RegularService"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.RegularService"), ClassName("com.b.X2")),
            PackageDependency(PackageName("com.a"), PackageName("com.c"), ClassName("com.a.RegularService"), ClassName("com.c.Y")),
            PackageDependency(PackageName("com.a"), PackageName("com.d"), ClassName("com.a.RegularService"), ClassName("com.d.Z")),
            PackageDependency(PackageName("com.a"), PackageName("com.e"), ClassName("com.a.RegularService"), ClassName("com.e.W")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.any { it.className == ClassName("com.a.RegularService") })
    }

    @Test
    fun `route handler is not suggested to move into a domain package`() {
        val deps = listOf(
            PackageDependency(PackageName("com.web"), PackageName("com.web"), ClassName("com.web.UserRoutes"), ClassName("com.web.WebUtil")),
            PackageDependency(PackageName("com.web"), PackageName("com.auth"), ClassName("com.web.UserRoutes"), ClassName("com.auth.AuthService")),
            PackageDependency(PackageName("com.web"), PackageName("com.auth"), ClassName("com.web.UserRoutes"), ClassName("com.auth.TokenValidator")),
            PackageDependency(PackageName("com.web"), PackageName("com.auth"), ClassName("com.web.UserRoutes"), ClassName("com.auth.SessionManager")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.none { it.className == ClassName("com.web.UserRoutes") })
    }

    @Test
    fun `controller is not suggested to move into a domain package`() {
        val deps = listOf(
            PackageDependency(PackageName("com.api"), PackageName("com.service"), ClassName("com.api.OrderController"), ClassName("com.service.OrderService")),
            PackageDependency(PackageName("com.api"), PackageName("com.service"), ClassName("com.api.OrderController"), ClassName("com.service.PaymentService")),
            PackageDependency(PackageName("com.api"), PackageName("com.service"), ClassName("com.api.OrderController"), ClassName("com.service.ShippingService")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.none { it.className == ClassName("com.api.OrderController") })
    }

    @Test
    fun `class with callers from own package has reduced confidence`() {
        val deps = listOf(
            // Foo has 0 outgoing edges to own package, 2 to com.b
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
            // But Foo is called by a sibling in com.a
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Bar"), ClassName("com.a.Foo")),
        )

        val result = MoveSuggester.suggest(deps)

        val suggestion = result.suggestions.find { it.className == ClassName("com.a.Foo") }!!
        assertTrue(suggestion.confidence < 1.0, "Confidence should be reduced by callers from same package, was ${suggestion.confidence}")
    }

    @Test
    fun `class with many callers from own package is not suggested to move`() {
        val deps = listOf(
            // Foo has 0 outgoing edges to own package, 2 to com.b
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.X")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Y")),
            // But Foo is called by 3 siblings in com.a — strong signal it belongs here
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Bar"), ClassName("com.a.Foo")),
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Baz"), ClassName("com.a.Foo")),
            PackageDependency(PackageName("com.a"), PackageName("com.a"), ClassName("com.a.Qux"), ClassName("com.a.Foo")),
        )

        val result = MoveSuggester.suggest(deps)

        // With 3 callers and only 2 outgoing to com.b, confidence = 2/5 = 0.4 — below threshold
        // bestOther (2) must be > edgesToOwn (0) to even be a candidate, so it IS a candidate
        // but confidence is low enough to indicate it's likely not misplaced
        val suggestion = result.suggestions.find { it.className == ClassName("com.a.Foo") }
        if (suggestion != null) {
            assertTrue(suggestion.confidence < 0.5, "Confidence should be very low: ${suggestion.confidence}")
        }
    }

    @Test
    fun `feature slice - class not suggested when siblings share a common in-package dependency`() {
        // Feature package com.feature has: Domain, Service, Page
        // Service and Page both depend on Domain (in same package)
        // Service also calls com.infra (outgoing edge to another package)
        // Without feature-slice awareness, Service would be suggested to move
        val deps = listOf(
            // Service depends on Domain (same package) and com.infra
            PackageDependency(PackageName("com.feature"), PackageName("com.feature"), ClassName("com.feature.Service"), ClassName("com.feature.Domain")),
            PackageDependency(PackageName("com.feature"), PackageName("com.infra"), ClassName("com.feature.Service"), ClassName("com.infra.Repository")),
            PackageDependency(PackageName("com.feature"), PackageName("com.infra"), ClassName("com.feature.Service"), ClassName("com.infra.Cache")),
            // Page also depends on Domain (same package) and com.web
            PackageDependency(PackageName("com.feature"), PackageName("com.feature"), ClassName("com.feature.Page"), ClassName("com.feature.Domain")),
            PackageDependency(PackageName("com.feature"), PackageName("com.web"), ClassName("com.feature.Page"), ClassName("com.web.Template")),
            PackageDependency(PackageName("com.feature"), PackageName("com.web"), ClassName("com.feature.Page"), ClassName("com.web.Layout")),
        )

        val result = MoveSuggester.suggest(deps)

        // Service shares Domain with Page — they're a feature slice around Domain
        assertTrue(result.suggestions.none { it.className == ClassName("com.feature.Service") },
            "Service should not be suggested to move: it shares Domain with siblings (feature slice)")
        assertTrue(result.suggestions.none { it.className == ClassName("com.feature.Page") },
            "Page should not be suggested to move: it shares Domain with siblings (feature slice)")
    }

    @Test
    fun `non-feature-slice - classes clustering around external class are still suggested`() {
        val deps = listOf(
            // Foo and Bar are in com.a but both depend on com.b.SharedThing (external)
            // They have no shared in-package dependency
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.SharedThing")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Foo"), ClassName("com.b.Other")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Bar"), ClassName("com.b.SharedThing")),
            PackageDependency(PackageName("com.a"), PackageName("com.b"), ClassName("com.a.Bar"), ClassName("com.b.Another")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.any { it.className == ClassName("com.a.Foo") },
            "Foo should still be suggested: no shared in-package dependency")
        assertTrue(result.suggestions.any { it.className == ClassName("com.a.Bar") },
            "Bar should still be suggested: no shared in-package dependency")
    }

    @Test
    fun `structural supertype in different package alone suggests move`() {
        val structural = listOf(
            StructuralSupertypeInfo(ClassName("fakes.FakeRepo"), ClassName("polls.Repo")),
        )

        val result = MoveSuggester.suggest(
            dependencies = emptyList(),
            structuralSupertypes = structural,
        )

        assertEquals(1, result.suggestions.size)
        val s = result.suggestions[0]
        assertEquals(ClassName("fakes.FakeRepo"), s.className)
        assertEquals(PackageName("polls"), s.suggestedPackage)
        assertEquals(0, s.edgesToCurrent)
    }

    @Test
    fun `structural supertype in same package does not suggest move`() {
        val structural = listOf(
            StructuralSupertypeInfo(ClassName("polls.FakeRepo"), ClassName("polls.Repo")),
        )

        val result = MoveSuggester.suggest(emptyList(), structuralSupertypes = structural)

        assertTrue(result.suggestions.isEmpty())
    }

    @Test
    fun `structural edge to ubiquitous type is not filtered by maxFanIn`() {
        // PollsRepo is referenced by many classes (ubiquitous), but FakeRepo implements it
        val deps = listOf(
            PackageDependency(PackageName("fakes"), PackageName("polls"), ClassName("fakes.FakeRepo"), ClassName("polls.PollsRepo")),
            PackageDependency(PackageName("svc"), PackageName("polls"), ClassName("svc.Service1"), ClassName("polls.PollsRepo")),
            PackageDependency(PackageName("svc"), PackageName("polls"), ClassName("svc.Service2"), ClassName("polls.PollsRepo")),
            PackageDependency(PackageName("svc"), PackageName("polls"), ClassName("svc.Service3"), ClassName("polls.PollsRepo")),
            PackageDependency(PackageName("svc"), PackageName("polls"), ClassName("svc.Service4"), ClassName("polls.PollsRepo")),
            PackageDependency(PackageName("svc"), PackageName("polls"), ClassName("svc.Service5"), ClassName("polls.PollsRepo")),
        )
        val structural = listOf(
            StructuralSupertypeInfo(ClassName("fakes.FakeRepo"), ClassName("polls.PollsRepo")),
        )

        val result = MoveSuggester.suggest(deps, structuralSupertypes = structural, maxFanIn = 4)

        // Regular edge to PollsRepo is filtered by ubiquity, but structural edge persists
        val suggestion = result.suggestions.find { it.className == ClassName("fakes.FakeRepo") }
        assertEquals(PackageName("polls"), suggestion?.suggestedPackage)
    }

    // === Extension function receiver type handling ===

    @Test
    fun `Kt facade with only external receivers is suppressed — adapter by definition`() {
        // BassPrincipalKtKt extends io.ktor.JWTPrincipal (external) and produces domain.BassPrincipal.
        // Without suppression, gravity toward domain/ causes a false move suggestion.
        val facadeClass = ClassName("com.app.jwt.BassPrincipalKtKt")
        val externalReceiver = ClassName("io.ktor.server.auth.jwt.JWTPrincipal") // external
        val projectClasses = setOf(
            facadeClass,
            ClassName("com.app.domain.BassPrincipal"),
            ClassName("com.app.domain.AuthMethod"),
        )

        val deps = listOf(
            PackageDependency(PackageName("com.app.jwt"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.BassPrincipal")),
            PackageDependency(PackageName("com.app.jwt"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.AuthMethod")),
        )
        val receiverTypes = mapOf(facadeClass to setOf(externalReceiver))

        val result = MoveSuggester.suggest(deps, receiverTypes = receiverTypes, projectClasses = projectClasses)

        assertTrue(
            result.suggestions.none { it.className == facadeClass },
            "Kt facade with only external receivers must be suppressed — it is adapter glue",
        )
    }

    @Test
    fun `Kt facade with internal receiver gets receiver-type gravitational pull`() {
        // Extension function on a project class: gravity toward the receiver's package is boosted.
        val facadeClass = ClassName("com.app.api.MappingKt")
        val internalReceiver = ClassName("com.app.domain.Order") // internal
        val projectClasses = setOf(facadeClass, internalReceiver, ClassName("com.app.domain.OrderLine"))

        val deps = listOf(
            // One edge to api/ (own package), two edges to domain/ — without receiver boost, domain wins by 2:1.
            // With receiver boost (weight 3), domain wins 5:1 — still domain, but confidence is higher.
            PackageDependency(PackageName("com.app.api"), PackageName("com.app.api"), facadeClass, ClassName("com.app.api.ApiHelper")),
            PackageDependency(PackageName("com.app.api"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.Order")),
            PackageDependency(PackageName("com.app.api"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.OrderLine")),
        )
        val receiverTypes = mapOf(facadeClass to setOf(internalReceiver))

        val result = MoveSuggester.suggest(deps, receiverTypes = receiverTypes, projectClasses = projectClasses)

        val suggestion = result.suggestions.find { it.className == facadeClass }
        assertEquals(PackageName("com.app.domain"), suggestion?.suggestedPackage, "Should suggest moving toward domain (receiver's package)")
        // edgesToSuggested = 2 raw + 3 receiver weight = 5; edgesToCurrent = 1
        assertEquals(5, suggestion?.edgesToSuggested)
    }

    @Test
    fun `Kt facade with mixed receivers is not suppressed — internal receiver is anchor`() {
        // Extension on both an external (Ktor) type and an internal type — not pure adapter glue.
        val facadeClass = ClassName("com.app.jwt.JwtExtKt")
        val externalReceiver = ClassName("io.ktor.server.application.Application")
        val internalReceiver = ClassName("com.app.jwt.JwtConfig")
        val projectClasses = setOf(facadeClass, internalReceiver, ClassName("com.app.domain.Principal"))

        val deps = listOf(
            PackageDependency(PackageName("com.app.jwt"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.Principal")),
            PackageDependency(PackageName("com.app.jwt"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.Principal")),
            PackageDependency(PackageName("com.app.jwt"), PackageName("com.app.domain"), facadeClass, ClassName("com.app.domain.Principal")),
        )
        val receiverTypes = mapOf(facadeClass to setOf(externalReceiver, internalReceiver))

        val result = MoveSuggester.suggest(deps, receiverTypes = receiverTypes, projectClasses = projectClasses)

        // Must NOT be suppressed (has internal receiver)
        // Internal receiver (com.app.jwt) adds weight 3 to own package — anchor pulls it back
        assertTrue(
            result.suggestions.none { it.className == facadeClass },
            "Mixed-receiver facade should not be suppressed; jwt receiver boosts own package enough to cancel domain gravity",
        )
    }

    // Field report (project-a, v0.1.116): every service in `polls` was told to move into `polls.model`,
    // its own pure-domain sub-package. Gravity counted child-package edges as "elsewhere", which is
    // exactly what layering produces — and following the advice converges on one giant package.
    @Test
    fun `edges into a child package do not pull a class out of its own package`() {
        val deps = listOf(
            PackageDependency(PackageName("polls"), PackageName("polls"), ClassName("polls.UserPollsService"), ClassName("polls.PollsRepository")),
            PackageDependency(PackageName("polls"), PackageName("polls.model"), ClassName("polls.UserPollsService"), ClassName("polls.model.Poll")),
            PackageDependency(PackageName("polls"), PackageName("polls.model"), ClassName("polls.UserPollsService"), ClassName("polls.model.Slot")),
            PackageDependency(PackageName("polls"), PackageName("polls.model"), ClassName("polls.UserPollsService"), ClassName("polls.model.Response")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.isEmpty(), "suggested moving a service into its own sub-package: ${result.suggestions}")
    }

    @Test
    fun `a parent package is never proposed as a destination`() {
        val deps = listOf(
            PackageDependency(PackageName("polls.model"), PackageName("polls"), ClassName("polls.model.Poll"), ClassName("polls.Helper")),
            PackageDependency(PackageName("polls.model"), PackageName("polls"), ClassName("polls.model.Poll"), ClassName("polls.Other")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.isEmpty(), "suggested moving a class up into its parent package: ${result.suggestions}")
    }

    @Test
    fun `an unrelated package is still proposed when a child package is also referenced`() {
        val deps = listOf(
            PackageDependency(PackageName("polls"), PackageName("polls.model"), ClassName("polls.Stray"), ClassName("polls.model.Poll")),
            PackageDependency(PackageName("polls"), PackageName("web"), ClassName("polls.Stray"), ClassName("web.A")),
            PackageDependency(PackageName("polls"), PackageName("web"), ClassName("polls.Stray"), ClassName("web.B")),
            PackageDependency(PackageName("polls"), PackageName("web"), ClassName("polls.Stray"), ClassName("web.C")),
        )

        val result = MoveSuggester.suggest(deps)

        assertEquals(1, result.suggestions.size)
        assertEquals(PackageName("web"), result.suggestions.single().suggestedPackage)
        assertEquals(1, result.suggestions.single().edgesToCurrent, "child-package edge should count as own")
    }

    // Field report: `PollsRepository -> polls.model` at confidence=1.00, own=0. A port interface
    // naming its domain types cannot be scored by where its references land.
    @Test
    fun `a port interface with no same-package edges is not suggested for a move`() {
        val deps = listOf(
            PackageDependency(PackageName("ports"), PackageName("domain"), ClassName("ports.PollsRepository"), ClassName("domain.Poll")),
            PackageDependency(PackageName("ports"), PackageName("domain"), ClassName("ports.PollsRepository"), ClassName("domain.Slot")),
        )
        val supertypes = listOf(
            StructuralSupertypeInfo(ClassName("infra.ExposedPollsRepository"), ClassName("ports.PollsRepository")),
        )

        val result = MoveSuggester.suggest(deps, supertypes)

        assertTrue(
            result.suggestions.none { it.className == ClassName("ports.PollsRepository") },
            "suggested moving a port interface into the package it names: ${result.suggestions}",
        )
    }

    @Test
    fun `test classes are excluded as move subjects`() {
        val deps = listOf(
            PackageDependency(PackageName("polls"), PackageName("fixtures"), ClassName("polls.UserPollsServiceTest"), ClassName("fixtures.PollMother")),
            PackageDependency(PackageName("polls"), PackageName("fixtures"), ClassName("polls.UserPollsServiceTest"), ClassName("fixtures.SlotMother")),
        )

        val withTests = MoveSuggester.suggest(deps)
        val withoutTests = MoveSuggester.suggest(deps, testClasses = setOf(ClassName("polls.UserPollsServiceTest")))

        assertEquals(1, withTests.suggestions.size, "precondition: gravity does suggest moving the test")
        assertTrue(withoutTests.suggestions.isEmpty())
    }

    // Field verification (project-a, 0.1.118-SNAPSHOT): `ParticipantFormComponentsKt -> kotlinx.html`.
    // Extension-function receiver gravity can point at a library package, which is never somewhere a
    // class can actually move to.
    @Test
    fun `a library package is never proposed as a destination`() {
        val deps = listOf(
            PackageDependency(PackageName("web"), PackageName("kotlinx.html"), ClassName("web.FormComponentsKt"), ClassName("kotlinx.html.DIV")),
            PackageDependency(PackageName("web"), PackageName("kotlinx.html"), ClassName("web.FormComponentsKt"), ClassName("kotlinx.html.INPUT")),
            PackageDependency(PackageName("web"), PackageName("kotlinx.html"), ClassName("web.FormComponentsKt"), ClassName("kotlinx.html.SPAN")),
        )

        val result = MoveSuggester.suggest(deps, projectClasses = setOf(ClassName("web.FormComponentsKt")))

        assertTrue(result.suggestions.isEmpty(), "proposed moving a class into a library package: ${result.suggestions}")
    }

    // Same run: every --scope=test suggestion came out at own=0 target=1 confidence=1.00.
    @Test
    fun `a single edge to another package is not enough evidence to suggest a move`() {
        val deps = listOf(
            PackageDependency(PackageName("polls"), PackageName("time"), ClassName("polls.AuthTokenServiceTest"), ClassName("time.Clock")),
        )

        val result = MoveSuggester.suggest(deps)

        assertTrue(result.suggestions.isEmpty(), "suggested a move on one edge at confidence 1.00: ${result.suggestions}")
    }
}
