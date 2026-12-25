package it.maicol07.spraypaintkt_test

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import it.maicol07.spraypaintkt.ResourceRegistry
import it.maicol07.spraypaintkt.registerResources
import it.maicol07.spraypaintkt_test.models.NetworkResource

class ResourceRegistryTest : FunSpec({
    test("registered types resolve to their companion, class and instances") {
        ResourceRegistry.registerResources()
        ResourceRegistry["network-resource"] shouldBe NetworkResource.Companion
        ResourceRegistry.getEntry("network-resource") shouldBe (NetworkResource::class to NetworkResource.Companion)
        ResourceRegistry.createInstance("network-resource").shouldBeInstanceOf<NetworkResource>()
    }

    test("unknown types are rejected with the same message") {
        val lookups = listOf<() -> Any>(
            { ResourceRegistry["unknown"] },
            { ResourceRegistry.getEntry("unknown") },
            { ResourceRegistry.createInstance("unknown") },
        )
        for (lookup in lookups) {
            shouldThrow<IllegalArgumentException> { lookup() }.message shouldBe
                "No registered resource found for type unknown"
        }
    }
})
