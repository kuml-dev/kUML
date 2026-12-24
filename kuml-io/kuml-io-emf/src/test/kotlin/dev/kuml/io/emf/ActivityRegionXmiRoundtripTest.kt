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
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** UML-0090: interruptible regions and structured activity nodes travel through XMI; hostile and foreign input is handled. */
class ActivityRegionXmiRoundtripTest :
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
            regions: List<String> = emptyList(),
            structured: Boolean = false,
            parent: String? = null,
            partitions: List<String> = emptyList(),
            owner: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            ownerActivityId = owner,
            regionIds = regions,
            isStructured = structured,
            parentNodeId = parent,
            partitionIds = partitions,
        )

        fun export(elements: List<KumlElement>): File {
            val file = File.createTempFile("kuml-wave54-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model(elements), outputFile = file)
            return file
        }

        fun roundTrip(elements: List<KumlElement>): List<KumlElement> =
            (XmiImporter().import(export(elements)).root as KumlDiagram).elements

        fun region(
            activity: String,
            name: String,
            edges: List<String> = emptyList(),
        ) = UmlInterruptibleRegion(id = "$activity.region.$name", name = name, interruptingEdgeIds = edges)

        fun foreign(body: String): File {
            val file = File.createTempFile("kuml-wave54-foreign-", ".xmi")
            file.deleteOnExit()
            file.writeText(
                """<?xml version="1.0" encoding="UTF-8"?>
<uml:Model xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:uml="http://www.eclipse.org/uml2/5.0.0/UML" name="m">
  <packagedElement xsi:type="uml:Activity" xmi:id="act" name="Act">
    $body
  </packagedElement>
</uml:Model>""",
            )
            return file
        }

        fun import(file: File) = (XmiImporter().import(file).root as KumlDiagram).elements

        val full =
            listOf<KumlElement>(
                UmlActivity(
                    id = "A",
                    name = "A",
                    partitions = listOf(UmlActivityPartition(id = "A.Lane", name = "Lane")),
                    regions = listOf(region("A", "Guard", listOf("eOut")), region("A", "Other")),
                ),
                node("start"),
                node("S", structured = true, regions = listOf("A.region.Guard"), partitions = listOf("A.Lane")),
                node("c1", parent = "S", regions = listOf("A.region.Guard", "A.region.Other")),
                node("c2", parent = "S"),
                node("T", structured = true, parent = "S"),
                node("deep", parent = "T"),
                node("end", regions = listOf("A.region.Other")),
                UmlActivityEdge(id = "eIn", sourceId = "start", targetId = "S"),
                UmlActivityEdge(id = "eInside", sourceId = "c1", targetId = "c2"),
                UmlActivityEdge(id = "eCross", sourceId = "c2", targetId = "end"),
                UmlActivityEdge(id = "eDeep", sourceId = "T", targetId = "deep"),
                UmlActivityEdge(id = "eOut", sourceId = "c1", targetId = "start"),
            )

        test("structured nodes, regions, interrupting edge and a partition round-trip") {
            val file = export(full)
            val text = file.readText()
            text shouldContain "uml:StructuredActivityNode"
            text shouldContain "uml:InterruptibleActivityRegion"
            val back = import(file)
            val activity = back.filterIsInstance<UmlActivity>().single()
            activity.regions.map { it.name } shouldBe listOf("Guard", "Other")
            val nodes = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            val edges = back.filterIsInstance<UmlActivityEdge>()
            nodes.getValue("S").isStructured shouldBe true
            nodes.getValue("T").isStructured shouldBe true
            nodes.getValue("c1").isStructured shouldBe false
            nodes.getValue("S").parentNodeId shouldBe null
            nodes.getValue("c1").parentNodeId shouldBe nodes.getValue("S").id
            nodes.getValue("c2").parentNodeId shouldBe nodes.getValue("S").id
            nodes.getValue("T").parentNodeId shouldBe nodes.getValue("S").id
            nodes.getValue("deep").parentNodeId shouldBe nodes.getValue("T").id
            val regionId = activity.regions.associate { it.name to it.id }
            nodes.getValue("c1").regionIds.toSet() shouldBe setOf(regionId.getValue("Guard"), regionId.getValue("Other"))
            nodes.getValue("S").regionIds shouldBe listOf(regionId.getValue("Guard"))
            nodes.getValue("S").partitionIds.size shouldBe 1
            edges.size shouldBe 5
            val outEdge = edges.single { it.sourceId == nodes.getValue("c1").id && it.targetId == nodes.getValue("start").id }
            activity.regions.single { it.name == "Guard" }.interruptingEdgeIds shouldBe listOf(outEdge.id)
        }

        test("edges with both ends in a structured node are nested in it, crossing edges stay in the activity") {
            val text = export(full).readText()
            // the nested edge lives in the structured node element: `<node ...StructuredActivityNode ...> ... <edge`
            val sIndex = text.indexOf("uml:StructuredActivityNode")
            val firstEdge = text.indexOf("<edge", sIndex)
            val closeS = text.indexOf("</ownedNode>", sIndex)
            (firstEdge in (sIndex + 1) until closeS) shouldBe true
        }

        test("a model without regions and structured nodes exports no such element") {
            val text = export(listOf(UmlActivity(id = "A", name = "A"), node("n"))).readText()
            (text.contains("StructuredActivityNode")) shouldBe false
            (text.contains("InterruptibleActivityRegion")) shouldBe false
        }

        test("a child whose parent is not a structured node is exported flat with the data kept") {
            val back = roundTrip(listOf(UmlActivity(id = "A", name = "A"), node("p"), node("c", parent = "p")))
            val nodes = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes.keys shouldBe setOf("p", "c")
            nodes.getValue("c").parentNodeId shouldBe null
        }

        test("a parent cycle does not hang and does not lose nodes") {
            val back =
                roundTrip(
                    listOf(
                        UmlActivity(id = "A", name = "A"),
                        node("a", structured = true, parent = "b"),
                        node("b", structured = true, parent = "a"),
                    ),
                )
            back.filterIsInstance<UmlActivityNode>().map { it.name }.toSet() shouldBe setOf("a", "b")
        }

        test("an unknown region ID at a node is left out with a warning, the node stays") {
            val back = roundTrip(listOf(UmlActivity(id = "A", name = "A"), node("n", regions = listOf("nope"))))
            back.filterIsInstance<UmlActivityNode>().single().regionIds shouldBe emptyList()
        }

        test("more regions than the cap are cut on export") {
            val regions = (1..40).map { region("A", "R$it") }
            val back = roundTrip(listOf(UmlActivity(id = "A", name = "A", regions = regions), node("n")))
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .regions.size shouldBe UmlActivity.MAX_REGIONS
        }

        test("foreign file with a conditional node imports it with its content (wave D7), next to an expansion region") {
            val back =
                import(
                    foreign(
                        """<ownedNode xsi:type="uml:OpaqueAction" xmi:id="n1" name="one"/>
                           <ownedNode xsi:type="uml:ConditionalNode" xmi:id="c" name="cond"><node xsi:type="uml:OpaqueAction" xmi:id="cc" name="inside"/></ownedNode>
                           <ownedNode xsi:type="uml:ExpansionRegion" xmi:id="x" name="expand"/>""",
                    ),
                )
            back.filterIsInstance<UmlActivityNode>().map { it.name } shouldBe listOf("one", "cond", "inside", "expand")
            back.filterIsInstance<UmlActivityNode>().first { it.name == "cond" }.kind shouldBe UmlActivityNodeKind.CONDITIONAL_NODE
        }

        test("foreign file with a node of a kind kUML does not model is skipped") {
            val back =
                import(
                    foreign(
                        """<ownedNode xsi:type="uml:OpaqueAction" xmi:id="n1" name="one"/>
                           <ownedNode xsi:type="uml:InputPin" xmi:id="p" name="pin"/>""",
                    ),
                )
            back.filterIsInstance<UmlActivityNode>().map { it.name } shouldBe listOf("one")
        }

        test("foreign file with a structured node, children and a region imports") {
            val back =
                import(
                    foreign(
                        """<edge xsi:type="uml:ControlFlow" xmi:id="x1" interrupts="r" target="o" source="k2"/>
                           <ownedNode xsi:type="uml:StructuredActivityNode" xmi:id="s" name="S">
                             <edge xsi:type="uml:ControlFlow" xmi:id="ke" target="k2" source="k1"/>
                             <node xsi:type="uml:OpaqueAction" xmi:id="k1" name="kid1" outgoing="ke"/>
                             <node xsi:type="uml:OpaqueAction" xmi:id="k2" name="kid2" incoming="ke" outgoing="x1"/>
                           </ownedNode>
                           <ownedNode xsi:type="uml:OpaqueAction" xmi:id="o" name="outside" incoming="x1"/>
                           <ownedGroup xsi:type="uml:InterruptibleActivityRegion" xmi:id="r" name="Reg" node="k1 k2" interruptingEdge="x1"/>""",
                    ),
                )
            val nodes = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes.keys shouldBe setOf("S", "kid1", "kid2", "outside")
            nodes.getValue("kid1").parentNodeId shouldBe nodes.getValue("S").id
            val activity = back.filterIsInstance<UmlActivity>().single()
            val reg = activity.regions.single()
            nodes.getValue("kid1").regionIds shouldBe listOf(reg.id)
            reg.interruptingEdgeIds.size shouldBe 1
            back.filterIsInstance<UmlActivityEdge>().size shouldBe 2
        }

        test("foreign file with a very long region name is shortened") {
            val long = "n".repeat(100_000)
            val back = import(foreign("""<ownedGroup xsi:type="uml:InterruptibleActivityRegion" xmi:id="g" name="$long"/>"""))
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .regions
                .single()
                .name.length shouldBe UmlInterruptibleRegion.MAX_NAME_CHARS
        }

        test("foreign file with more regions than the cap is cut") {
            val groups =
                (1..50).joinToString(
                    "\n",
                ) { """<ownedGroup xsi:type="uml:InterruptibleActivityRegion" xmi:id="g$it" name="G$it"/>""" }
            import(foreign(groups))
                .filterIsInstance<UmlActivity>()
                .single()
                .regions.size shouldBe UmlActivity.MAX_REGIONS
        }

        test("foreign file with structured nodes nested deeper than the limit does not crash and is cut") {
            val levels = 20
            val open = (1..levels).joinToString("") { """<node xsi:type="uml:StructuredActivityNode" xmi:id="s$it" name="s$it">""" }
            val close = "</node>".repeat(levels)
            val back = import(foreign("""<ownedNode xsi:type="uml:StructuredActivityNode" xmi:id="s0" name="s0">$open$close</ownedNode>"""))
            val count = back.filterIsInstance<UmlActivityNode>().size
            (count <= UmlActivityNode.MAX_STRUCTURE_DEPTH + 1) shouldBe true
            (count >= 2) shouldBe true
        }
    })
