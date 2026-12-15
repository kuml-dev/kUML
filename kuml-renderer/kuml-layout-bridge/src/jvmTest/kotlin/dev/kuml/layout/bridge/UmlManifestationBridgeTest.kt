package dev.kuml.layout.bridge

import dev.kuml.uml.UmlManifestation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave 80: a manifestation runs from the artifact to the manifested element. */
class UmlManifestationBridgeTest :
    FunSpec(body = {
        test("a manifestation runs from artifact to element") {
            EndpointResolver.resolve(UmlManifestation(id = "m", artifactId = "A", utilizedElementId = "B")) shouldBe ("A" to "B")
        }
    })
