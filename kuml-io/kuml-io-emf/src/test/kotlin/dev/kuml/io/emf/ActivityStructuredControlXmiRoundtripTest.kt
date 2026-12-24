package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/**
 * Wave D7: conditional, loop and sequence nodes travel through XMI as their own metaclasses (they extend the structured
 * activity node, so the exact class is checked before the generic case); clauses and sections are reported as not exported.
 */
class ActivityStructuredControlXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun model(elements: List<KumlElement>) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            parent: String? = null,
            structured: Boolean = kind != UmlActivityNodeKind.ACTION,
            tweak: (UmlActivityNode) -> UmlActivityNode = { it },
        ) = tweak(UmlActivityNode(id = id, name = id, kind = kind, ownerActivityId = "A", isStructured = structured, parentNodeId = parent))

        fun export(elements: List<KumlElement>): File {
            val file = File.createTempFile("kuml-d7-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model(elements), outputFile = file)
            return file
        }

        fun roundTrip(elements: List<KumlElement>): List<UmlActivityNode> =
            (XmiImporter().import(export(elements)).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()

        val elements =
            listOf(
                UmlActivity(id = "A", name = "A"),
                node("S", UmlActivityNodeKind.SEQUENCE_NODE),
                node("C", UmlActivityNodeKind.CONDITIONAL_NODE, parent = "S") { it.copy(isAssured = true, isDeterminate = true) },
                node("L", UmlActivityNodeKind.LOOP_NODE, parent = "S") { it.copy(isTestedFirst = true) },
                node("x", UmlActivityNodeKind.ACTION, parent = "C"),
                node("y", UmlActivityNodeKind.ACTION, parent = "L"),
            )

        test("the file names the three metaclasses") {
            val xml = export(elements).readText()
            xml shouldContain "uml:SequenceNode"
            xml shouldContain "uml:ConditionalNode"
            xml shouldContain "uml:LoopNode"
        }

        test("kinds, flags, structure and parents survive the round trip") {
            val back = roundTrip(elements).associateBy { it.name }
            back.getValue("S").kind shouldBe UmlActivityNodeKind.SEQUENCE_NODE
            back.getValue("C").kind shouldBe UmlActivityNodeKind.CONDITIONAL_NODE
            back.getValue("L").kind shouldBe UmlActivityNodeKind.LOOP_NODE
            back.getValue("C").isAssured shouldBe true
            back.getValue("C").isDeterminate shouldBe true
            back.getValue("L").isTestedFirst shouldBe true
            back.values.filter { it.kind != UmlActivityNodeKind.ACTION }.all { it.isStructured } shouldBe true
            val byId = back.values.associateBy { it.id }
            byId.getValue(back.getValue("C").parentNodeId!!).name shouldBe "S"
            byId.getValue(back.getValue("x").parentNodeId!!).name shouldBe "C"
            byId.getValue(back.getValue("y").parentNodeId!!).name shouldBe "L"
        }

        test("a plain structured node stays a plain structured action") {
            val back =
                roundTrip(
                    listOf(
                        UmlActivity(id = "A", name = "A"),
                        node("P", UmlActivityNodeKind.ACTION, structured = true),
                        node("k", UmlActivityNodeKind.ACTION, parent = "P"),
                    ),
                ).associateBy { it.name }
            back.getValue("P").kind shouldBe UmlActivityNodeKind.ACTION
            back.getValue("P").isStructured shouldBe true
        }

        test("a foreign conditional node without clauses imports as a conditional node") {
            val file = File.createTempFile("kuml-d7-foreign-", ".xmi")
            file.deleteOnExit()
            file.writeText(
                """<?xml version="1.0" encoding="UTF-8"?>
<uml:Model xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:uml="http://www.eclipse.org/uml2/5.0.0/UML" name="m">
  <packagedElement xsi:type="uml:Activity" xmi:id="act" name="Act">
    <ownedNode xsi:type="uml:ConditionalNode" xmi:id="c" name="Cond" isAssured="true"/>
  </packagedElement>
</uml:Model>""",
            )
            val nodes = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()
            nodes.single().kind shouldBe UmlActivityNodeKind.CONDITIONAL_NODE
            nodes.single().isAssured shouldBe true
        }
    })
