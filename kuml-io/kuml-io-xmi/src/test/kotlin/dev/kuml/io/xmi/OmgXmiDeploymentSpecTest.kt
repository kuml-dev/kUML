@file:Suppress("RequireNamedArguments")

package dev.kuml.io.xmi

import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecProperty
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document

private fun Document.node(name: String) = allElements().single { it.getAttribute("name") == name }

private fun checkedDoc(result: OmgXmiResult): Document {
    val doc = parse(result.xml)
    assertWellFormed(doc)
    return doc
}

/** Wave D2: `uml:DeploymentSpecification`, owned by its `Deployment` as `configuration`. */
class OmgXmiDeploymentSpecTest :
    FunSpec({
        val env = UmlNode(id = "env", name = "JVM", nodeKind = "executionEnvironment")
        val jar = UmlArtifact(id = "jar", name = "order.jar")
        val dep = UmlDependency(id = "dep", clientId = "jar", supplierId = "env", name = "«deploy»")
        val spec =
            UmlDeploymentSpecification(
                id = "s",
                name = "order.xml",
                fileName = "order.xml",
                deploymentId = "dep",
                deploymentLocation = "/opt/app",
                executionLocation = "local",
                properties =
                    listOf(
                        UmlDeploymentSpecProperty(name = "execution", type = "execKind", value = "thread"),
                        UmlDeploymentSpecProperty(name = "transaction", value = "true"),
                    ),
            )

        test("the specification is the configuration of its deployment, with attributes and properties in order") {
            val result = export(env, jar, dep, spec, UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "jar"))
            val doc = checkedDoc(result)
            val deployment = doc.node("JVM").childElements("deployment").single()
            val xml = deployment.childElements("configuration").single()
            xml.xmiType() shouldBe "uml:DeploymentSpecification"
            xml.getAttribute("name") shouldBe "order.xml"
            xml.getAttribute("fileName") shouldBe "order.xml"
            xml.getAttribute("deploymentLocation") shouldBe "/opt/app"
            xml.getAttribute("executionLocation") shouldBe "local"
            val attributes = xml.childElements("ownedAttribute")
            attributes.map { it.getAttribute("name") } shouldBe listOf("execution", "transaction")
            attributes[0].childElements("defaultValue").single().getAttribute("value") shouldBe "thread"
            attributes[0].childElements("defaultValue").single().xmiType() shouldBe "uml:LiteralString"
            // the link is derived and not written; the type text is dropped with a warning
            result.warnings.any { it.contains("type text of its properties is not exported") } shouldBe true
            doc.ofType("uml:DeploymentSpecification").size shouldBe 1
        }

        test("a specification without a deployment is a plain packaged element") {
            val doc = checkedDoc(export(UmlDeploymentSpecification(id = "s", name = "free.xml")))
            doc.node("free.xml").tagName shouldBe "packagedElement"
        }

        test("a specification whose deployment is not exported falls back to the package, with a warning") {
            val result = export(spec.copy(deploymentId = "missing"))
            checkedDoc(result).node("order.xml").tagName shouldBe "packagedElement"
            result.warnings.any { it.contains("its deployment is not exported") } shouldBe true
        }

        test("hostile names and values are escaped and no control character survives") {
            val hostile = spec.copy(name = "a<b>&\"'", properties = listOf(UmlDeploymentSpecProperty(name = "p", value = "<x>&\u0001\"")))
            val result = export(env, jar, dep, hostile)
            val doc = checkedDoc(result)
            doc.ofType("uml:DeploymentSpecification").size shouldBe 1
            result.xml.none { it.code < 0x20 && it != '\n' && it != '\t' && it != '\r' } shouldBe true
            result.xml shouldNotContain "<x>&\""
        }

        test("an import of the file does not crash") {
            val xml = export(env, jar, dep, spec).xml
            // the importer reads no deployments: it must answer, not throw
            runCatching {
                dev.kuml.io.xmi.reader
                    .OmgXmiImporter()
                    .import(xml.byteInputStream())
            }.isSuccess shouldBe true
        }
    })
