package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlSlot
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** UML-0055: node and artifact instances, nesting and «deploy» in XMI. */
class UmlDeploymentInstanceXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.DEPLOYMENT, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Pair<String, KumlDiagram> {
            val file = File.createTempFile("kuml-wave29-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to XmiImporter().import(file).root as KumlDiagram
        }

        fun instance(
            id: String,
            name: String,
            kind: UmlDeploymentInstanceKind,
            type: String? = null,
            nested: List<UmlInstanceSpecification> = emptyList(),
            slots: List<UmlSlot> = emptyList(),
        ) = UmlInstanceSpecification(
            id = id,
            name = name,
            classifierIds = listOfNotNull(type),
            classifierNames = listOfNotNull(type),
            slots = slots,
            deploymentKind = kind,
            deployedInstances = nested,
        )

        test("Figure 9.27: nested artifact instance, kinds, slots and the deploy dependency survive the round trip") {
            val app = instance("app", "app", UmlDeploymentInstanceKind.ARTIFACT, type = "App.jar")
            val inner = instance("inner", "inner", UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT, type = "JVM")
            val server =
                instance(
                    "server",
                    "server",
                    UmlDeploymentInstanceKind.NODE,
                    type = "Server",
                    nested = listOf(app, inner),
                    slots =
                        listOf(
                            UmlSlot(definingFeatureId = "", featureName = "ip", values = listOf(UmlInstanceValue.Literal("10.0.0.1"))),
                        ),
                )
            val loose = instance("loose", "loose", UmlDeploymentInstanceKind.ARTIFACT)
            val other = instance("other", "", UmlDeploymentInstanceKind.DEVICE, type = "Phone")
            val deploy = UmlDependency(id = "deploy::loose-->other", clientId = "loose", supplierId = "other", name = "«deploy»")
            val (xml, back) = roundTrip(modelOf(server, loose, other, deploy))
            xml shouldContain "kuml:deployment=NODE"
            xml shouldContain "kuml:deployedOn=server"
            back.type shouldBe DiagramType.DEPLOYMENT
            val instances = back.elements.filterIsInstance<UmlInstanceSpecification>()
            instances.map { it.id } shouldBe listOf("server", "loose", "other")
            val s = instances.first()
            s.deploymentKind shouldBe UmlDeploymentInstanceKind.NODE
            s.deployedInstances.map { it.id to it.deploymentKind } shouldBe
                listOf("app" to UmlDeploymentInstanceKind.ARTIFACT, "inner" to UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT)
            s.classifierNames shouldBe listOf("Server")
            s.slots.single().values shouldBe listOf(UmlInstanceValue.Literal("10.0.0.1"))
            instances[2].deploymentKind shouldBe UmlDeploymentInstanceKind.DEVICE
            val dep = back.elements.filterIsInstance<UmlDependency>().single()
            dep.clientId to dep.supplierId shouldBe ("loose" to "other")
            dep.name shouldBe "«deploy»"
        }

        test("an ordinary object-diagram instance keeps no deployment kind and the diagram stays an object diagram") {
            val plain = UmlInstanceSpecification(id = "p", name = "p", classifierIds = listOf("C"), classifierNames = listOf("C"))
            val (xml, back) = roundTrip(modelOf(plain))
            xml.contains("kuml:deployment") shouldBe false
            (back.elements.single() as UmlInstanceSpecification).deploymentKind shouldBe null
            back.type shouldBe DiagramType.OBJECT
        }

        test("a deployment whose end is not an element of the export is reported, not dropped silently") {
            val a = instance("a", "a", UmlDeploymentInstanceKind.ARTIFACT)
            val dep = UmlDependency(id = "d", clientId = "a", supplierId = "ghost", name = "«deploy»")
            val converter = UmlToEmfConverter()
            converter.convert(modelOf(a, dep))
            converter.warnings.any { it.contains("was left out") } shouldBe true
        }

        test("a hostile deep deployedOn chain is capped at 64 levels and no instance is lost") {
            var chain: UmlInstanceSpecification? = null
            for (n in 150 downTo 0) {
                chain = instance("n$n", "n$n", UmlDeploymentInstanceKind.NODE, nested = listOfNotNull(chain))
            }
            val (_, back) = roundTrip(modelOf(chain!!))
            val tops = back.elements.filterIsInstance<UmlInstanceSpecification>()

            fun count(i: UmlInstanceSpecification): Int = 1 + i.deployedInstances.sumOf { count(it) }

            fun depth(i: UmlInstanceSpecification): Int = 1 + (i.deployedInstances.maxOfOrNull { depth(it) } ?: 0)
            tops.sumOf { count(it) } shouldBe 151
            (tops.maxOf { depth(it) } <= 64) shouldBe true
            (tops.size > 1) shouldBe true
        }
    })
