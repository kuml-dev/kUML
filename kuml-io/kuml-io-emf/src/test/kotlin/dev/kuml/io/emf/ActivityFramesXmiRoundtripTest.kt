package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File

/** UML-0077: several and nested activity frames travel through XMI; a node without an owner is left out with a warning. */
class ActivityFramesXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun node(
            id: String,
            owner: String?,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, ownerActivityId = owner)

        test("two activities, one nested: nodes and edges stay with their activity, nesting is kept") {
            val elements: List<KumlElement> =
                listOf(
                    UmlActivity(id = "A", name = "A"),
                    UmlActivity(id = "B", name = "B", ownerActivityId = "A"),
                    UmlActivity(id = "C", name = "C"),
                    node("a1", "A"),
                    node("a2", "A"),
                    node("b1", "B"),
                    node("c1", "C"),
                    node("loose", null),
                    UmlActivityEdge(id = "e1", sourceId = "a1", targetId = "a2"),
                )
            val model =
                KumlModel(
                    root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val file = File.createTempFile("kuml-wave41-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(model = model, outputFile = file)
            exporter.warnings.any { it.contains("loose") } shouldBe true
            val back = XmiImporter().import(file).root as KumlDiagram
            val activities = back.elements.filterIsInstance<UmlActivity>()
            activities.map { it.name }.toSet() shouldBe setOf("A", "B", "C")
            val byName = activities.associateBy { it.name }
            byName.getValue("B").ownerActivityId shouldBe byName.getValue("A").id
            byName.getValue("A").ownerActivityId shouldBe null
            val nodes = back.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.name }.toSet() shouldBe setOf("a1", "a2", "b1", "c1")
            nodes.single { it.name == "b1" }.ownerActivityId shouldBe byName.getValue("B").id
            nodes.single { it.name == "c1" }.ownerActivityId shouldBe byName.getValue("C").id
            back.elements.filterIsInstance<UmlActivityEdge>().size shouldBe 1
        }
    })
