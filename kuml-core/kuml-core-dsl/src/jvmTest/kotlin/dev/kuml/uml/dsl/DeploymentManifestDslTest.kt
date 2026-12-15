package dev.kuml.uml.dsl

import dev.kuml.core.dsl.deploymentDiagram
import dev.kuml.uml.UmlManifestation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave 80: `manifest(artifact, element)` of the deployment diagram builder. */
class DeploymentManifestDslTest :
    FunSpec(body = {
        test("manifest records the artifact, the element and an optional name") {
            val diagram =
                deploymentDiagram(name = "d") {
                    val jar = artifact(name = "app.jar")
                    val svc = component(name = "Service")
                    manifest(artifact = jar, element = svc)
                    manifest(artifact = jar, element = svc, name = "v2")
                }
            val ms = diagram.elements.filterIsInstance<UmlManifestation>()
            ms.size shouldBe 2
            ms[0].artifactId shouldBe "app.jar"
            ms[0].utilizedElementId shouldBe "Service"
            ms[0].name shouldBe null
            ms[1].name shouldBe "v2"
            // the second manifestation of the same pair gets a distinct ID
            (ms[0].id == ms[1].id) shouldBe false
            ms[0].id shouldBe "manifest::app.jar-->Service"
        }

        test("device, executionEnvironment and node set the node kind") {
            val diagram =
                deploymentDiagram(name = "d") {
                    device(name = "D")
                    executionEnvironment(name = "E")
                    node(name = "N")
                }
            diagram.elements.filterIsInstance<dev.kuml.uml.UmlNode>().map { it.nodeKind } shouldBe
                listOf("device", "executionEnvironment", "node")
        }
    })
