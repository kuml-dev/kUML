@file:Suppress("RequireNamedArguments")

package dev.kuml.io.xmi

import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private fun checked(result: OmgXmiResult): Document {
    val doc = parse(result.xml)
    assertWellFormed(doc)
    result.xml.none { it.code < 0x20 && it != '\n' && it != '\t' && it != '\r' } shouldBe true
    return doc
}

private fun Document.node(name: String): Element = allElements().single { it.getAttribute("name") == name }

private fun Element.refs(tag: String): List<String> = childElements(tag).map { it.idref() }

private fun deploy(
    id: String,
    artifact: String,
    node: String,
) = UmlDependency(id = id, clientId = artifact, supplierId = node, name = "«deploy»")

/** Wave 80: nodes, devices, execution environments, artifacts, deployments, manifestations and communication paths. */
class OmgXmiDeploymentTest :
    FunSpec({
        test("every node kind gets its xmi:type; an unknown kind is a plain node with a warning") {
            val result =
                export(
                    UmlNode(id = "n", name = "N"),
                    UmlNode(id = "e", name = "E", nodeKind = "executionEnvironment"),
                    UmlNode(id = "d", name = "D", nodeKind = "device"),
                    UmlNode(id = "g", name = "G", nodeKind = "gadget"),
                )
            val doc = checked(result)
            doc.node("N").xmiType() shouldBe "uml:Node"
            doc.node("E").xmiType() shouldBe "uml:ExecutionEnvironment"
            doc.node("D").xmiType() shouldBe "uml:Device"
            doc.node("G").xmiType() shouldBe "uml:Node"
            result.warnings.any { it.contains("unknown node kind 'gadget'") } shouldBe true
            result.warnings.none { it.startsWith("OMG XMI export") } shouldBe true
        }

        test("nested nodes become nestedNode of the same xmi:type, classes nestedClassifier") {
            val doc =
                checked(
                    export(
                        UmlNode(
                            id = "n",
                            name = "Cluster",
                            children =
                                listOf(
                                    UmlNode(id = "p", name = "Pod", nodeKind = "executionEnvironment"),
                                    UmlClass(id = "c", name = "Impl"),
                                ),
                        ),
                    ),
                )
            val cluster = doc.node("Cluster")
            cluster.childElements("nestedNode").single().xmiType() shouldBe "uml:ExecutionEnvironment"
            cluster.childElements("nestedClassifier").single().xmiType() shouldBe "uml:Class"
        }

        test("an artifact keeps its file name, an empty one is not written") {
            val doc =
                checked(export(UmlArtifact(id = "a", name = "A", fileName = "a.jar"), UmlArtifact(id = "b", name = "B", fileName = "")))
            doc.node("A").getAttribute("fileName") shouldBe "a.jar"
            doc.node("B").hasAttribute("fileName") shouldBe false
        }

        test("a type-level deploy becomes uml:Deployment with the direction reversed") {
            val doc =
                checked(
                    export(
                        UmlNode(id = "n", name = "N"),
                        UmlArtifact(id = "a", name = "A"),
                        deploy("d", "a", "n"),
                    ),
                )
            val node = doc.node("N")
            val deployment = node.childElements("deployment").single()
            deployment.xmiType() shouldBe "uml:Deployment"
            deployment.child("client").idref() shouldBe node.xmiId()
            deployment.child("supplier").idref() shouldBe doc.node("A").xmiId()
            deployment.child("deployedArtifact").idref() shouldBe doc.node("A").xmiId()
            deployment.hasAttribute("name") shouldBe false
            doc.ofType("uml:Dependency").size shouldBe 0
        }

        test("an artifact nested in a node is deployed by nesting; an explicit deploy is not written twice") {
            val nested = UmlArtifact(id = "a", name = "A")
            val doc =
                checked(
                    export(
                        UmlNode(id = "n", name = "N", artifacts = listOf(nested)),
                        deploy("d", "a", "n"),
                    ),
                )
            doc.ofType("uml:Deployment").size shouldBe 1
            val synthetic =
                checked(export(UmlNode(id = "n", name = "N", artifacts = listOf(nested))))
                    .ofType("uml:Deployment")
                    .single()
            synthetic.xmiId() shouldBe "n.deploy.a"
            doc.ofType("uml:Artifact").single().xmiId() shouldBe "a"
        }

        test("an artifact of a nested node lands in the package of the outermost node") {
            val inner = UmlNode(id = "i", name = "Inner", artifacts = listOf(UmlArtifact(id = "a", name = "A")))
            val doc =
                checked(
                    export(
                        UmlPackage(id = "pkg", name = "pkg", members = listOf(UmlNode(id = "o", name = "Outer", children = listOf(inner)))),
                    ),
                )
            val pkg = doc.node("pkg")
            pkg.childElements("packagedElement").map { it.getAttribute("name") } shouldBe listOf("Outer", "A")
            doc.node("Inner").childElements("deployment").size shouldBe 1
        }

        test("a manifestation sits under its artifact and points to the element") {
            val doc =
                checked(
                    export(
                        UmlArtifact(id = "a", name = "A"),
                        UmlComponent(id = "c", name = "C"),
                        UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c", name = "impl"),
                    ),
                )
            val m = doc.node("A").childElements("manifestation").single()
            m.xmiType() shouldBe "uml:Manifestation"
            m.getAttribute("name") shouldBe "impl"
            m.child("client").idref() shouldBe doc.node("A").xmiId()
            m.child("supplier").idref() shouldBe doc.node("C").xmiId()
            m.child("utilizedElement").idref() shouldBe doc.node("C").xmiId()
        }

        test("a manifestation with a missing end is named in a warning and left out") {
            val result = export(UmlArtifact(id = "a", name = "A"), UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "gone"))
            checked(result).ofType("uml:Manifestation").size shouldBe 0
            result.warnings.any { it.contains("was left out: its element is not exported") } shouldBe true
        }

        test("a communication path has two owned ends typed by the nodes and both member ends") {
            val doc =
                checked(
                    export(
                        UmlNode(id = "a", name = "A"),
                        UmlNode(id = "b", name = "B"),
                        UmlCommunicationPath(id = "p", end1Id = "a", end2Id = "b", name = "lan"),
                    ),
                )
            val path = doc.ofType("uml:CommunicationPath").single()
            path.getAttribute("name") shouldBe "lan"
            val ends = path.childElements("ownedEnd")
            ends.size shouldBe 2
            ends.map { it.child("type").idref() } shouldBe listOf(doc.node("A").xmiId(), doc.node("B").xmiId())
            path.refs("memberEnd") shouldBe ends.map { it.xmiId() }
        }

        test("the old «communicationPath» dependency maps the same way") {
            val doc =
                checked(
                    export(
                        UmlNode(id = "a", name = "A"),
                        UmlNode(id = "b", name = "B"),
                        UmlDependency(id = "p", clientId = "a", supplierId = "b", name = "«communicationPath»"),
                    ),
                )
            doc
                .ofType("uml:CommunicationPath")
                .single()
                .childElements("ownedEnd")
                .size shouldBe 2
            doc.ofType("uml:Dependency").size shouldBe 0
        }

        test("a deploy between instances stays a uml:Dependency, byte for byte as before") {
            fun inst(
                id: String,
                kind: UmlDeploymentInstanceKind,
            ) = UmlInstanceSpecification(id = id, name = id, deploymentKind = kind)
            val result =
                export(
                    inst("art", UmlDeploymentInstanceKind.ARTIFACT),
                    inst("srv", UmlDeploymentInstanceKind.NODE),
                    deploy("d", "art", "srv"),
                )
            val doc = checked(result)
            doc.ofType("uml:Deployment").size shouldBe 0
            doc.ofType("uml:Dependency").single().getAttribute("name") shouldBe "«deploy»"
        }

        test("a deploy with a node that is not exported keeps the warning") {
            val result = export(UmlArtifact(id = "a", name = "A"), deploy("d", "a", "gone"))
            checked(result)
            result.warnings.any { it.contains("was left out: an end is not exported") } shouldBe true
        }

        test("every reference resolves and every xmi:id is unique in a mixed model") {
            val doc =
                checked(
                    export(
                        UmlNode(id = "dev", name = "Dev", nodeKind = "device"),
                        UmlNode(
                            id = "jvm",
                            name = "Jvm",
                            nodeKind = "executionEnvironment",
                            artifacts = listOf(UmlArtifact(id = "x", name = "X")),
                        ),
                        UmlArtifact(id = "a", name = "A", fileName = "a.jar"),
                        UmlComponent(id = "c", name = "C"),
                        deploy("d", "a", "jvm"),
                        UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c"),
                        UmlCommunicationPath(id = "p", end1Id = "dev", end2Id = "jvm"),
                    ),
                )
            doc.ofType("uml:Deployment").size shouldBe 2
        }

        test("caps are enforced with a warning") {
            val nodes = (0 until OmgDeploymentBuilder.MAX_NODES + 3).map { UmlNode(id = "n$it", name = "n$it") }
            val result = export(*nodes.toTypedArray())
            checked(result).ofType("uml:Node").size shouldBe OmgDeploymentBuilder.MAX_NODES
            result.warnings.any { it.contains("more than ${OmgDeploymentBuilder.MAX_NODES} nodes") } shouldBe true
            result.warnings.single { it.startsWith("OMG XMI export") } shouldContain "3 x UmlNode"
        }

        test("a very deep nesting is cut at the limit without a stack overflow") {
            var node = UmlNode(id = "n0", name = "n0")
            for (i in 1..(OmgDeploymentBuilder.MAX_DEPTH + 30)) node = UmlNode(id = "n$i", name = "n$i", children = listOf(node))
            val result = export(node)
            checked(result)
            result.warnings.any { it.contains("nested deeper than ${OmgDeploymentBuilder.MAX_DEPTH} levels") } shouldBe true
        }

        test("hostile names and file names are escaped and shortened in warnings") {
            val evil = "<a&\"'>\u0001" + "x".repeat(200)
            val result =
                export(
                    UmlNode(id = "n", name = evil, nodeKind = evil),
                    UmlArtifact(id = "a", name = evil, fileName = evil),
                    UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "gone", name = evil),
                )
            val doc = checked(result)
            result.xml shouldNotContain "<a&\""
            doc
                .ofType("uml:Artifact")
                .single()
                .getAttribute("fileName")
                .startsWith("<a&\"'>") shouldBe true
            result.warnings.all { it.length < 400 } shouldBe true
            result.warnings.any { it.contains("invalid XML character") } shouldBe true
        }

        test("the output is reproducible") {
            val model =
                arrayOf<dev.kuml.core.model.KumlElement>(
                    UmlNode(id = "n", name = "N", artifacts = listOf(UmlArtifact(id = "a", name = "A"))),
                    UmlComponent(id = "c", name = "C"),
                    UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c"),
                )
            export(*model).xml shouldBe export(*model).xml
        }
    })
