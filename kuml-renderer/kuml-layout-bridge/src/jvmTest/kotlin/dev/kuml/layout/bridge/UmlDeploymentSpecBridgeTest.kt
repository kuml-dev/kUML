package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.NodeId
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecProperty
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** Wave D2: size and edge of a deployment specification in the layout bridge. */
class UmlDeploymentSpecBridgeTest :
    FunSpec(body = {
        fun diagram(
            spec: UmlDeploymentSpecification,
            withLink: Boolean = true,
        ) = KumlDiagram(
            name = "d",
            elements =
                listOfNotNull(
                    UmlNode(id = "env", name = "JVM", nodeKind = "executionEnvironment"),
                    UmlArtifact(id = "jar", name = "a.jar"),
                    UmlDependency(id = "dep", clientId = "jar", supplierId = "env", name = "«deploy»"),
                    spec,
                    if (withLink) UmlDeploymentSpecLink(id = "l", specId = spec.id, clientId = "jar") else null,
                ),
        )

        test("the link runs from the specification to the artifact") {
            EndpointResolver.resolve(UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "a")) shouldBe ("s" to "a")
        }

        test("the box grows with the number of lines and with the longest line") {
            val few = UmlDeploymentSpecification(id = "s", name = "n", deploymentId = "dep")
            val many =
                few.copy(properties = (1..6).map { UmlDeploymentSpecProperty(name = "p$it", value = "v") })
            val wide = few.copy(properties = listOf(UmlDeploymentSpecProperty(name = "p", value = "x".repeat(80))))

            fun size(s: UmlDeploymentSpecification) =
                UmlContentSizeProvider(diagram = diagram(s)).sizeOf(elementId = "s", elementKind = "UmlDeploymentSpecification")
            size(many).height shouldBeGreaterThan size(few).height
            size(wide).width shouldBeGreaterThan size(few).width
        }

        test("the graph has a node for the specification and an edge to the artifact; no edge without a link") {
            val spec = UmlDeploymentSpecification(id = "s", name = "n", deploymentId = "dep")
            val withLink = UmlLayoutBridge.toLayoutGraph(diagram = diagram(spec))
            withLink.nodes.any { it.id == NodeId("s") } shouldBe true
            withLink.edges.count { it.source.nodeId == NodeId("s") && it.target.nodeId == NodeId("jar") } shouldBe 1
            val without = UmlLayoutBridge.toLayoutGraph(diagram = diagram(spec = spec.copy(deploymentId = null), withLink = false))
            without.edges.none { it.source.nodeId == NodeId("s") || it.target.nodeId == NodeId("s") } shouldBe true
        }
    })
