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
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML 2.5.1 16.12: expansion regions travel through XMI; hostile and foreign input is handled. */
class ExpansionRegionXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun model(elements: List<KumlElement>) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun export(elements: List<KumlElement>): File {
            val file = File.createTempFile("kuml-wave61-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model(elements), outputFile = file)
            return file
        }

        fun import(file: File) = (XmiImporter().import(file).root as KumlDiagram).elements

        fun foreign(body: String): File {
            val file = File.createTempFile("kuml-wave61-foreign-", ".xmi")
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

        fun region(
            id: String,
            mode: UmlExpansionKind,
            parent: String? = null,
            name: String = id,
            expansion: List<UmlExpansionNode> =
                listOf(
                    UmlExpansionNode(id = "$id.lines", name = "lines", direction = UmlPinDirection.IN, type = "OrderLine"),
                    UmlExpansionNode(id = "$id.checked", name = "checked", direction = UmlPinDirection.OUT),
                ),
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = true,
            parentNodeId = parent,
            expansionMode = mode,
            expansionNodes = expansion,
        )

        fun action(
            id: String,
            parent: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, parentNodeId = parent)

        for (mode in UmlExpansionKind.entries) {
            test("mode $mode, nested region, expansion edges and type round-trip") {
                val elements =
                    listOf<KumlElement>(
                        UmlActivity(id = "A", name = "A"),
                        action("before"),
                        region("R", mode),
                        region("Inner", UmlExpansionKind.PARALLEL, parent = "R", name = ""),
                        action("c", parent = "Inner"),
                        action("after"),
                        UmlActivityEdge(id = "e1", sourceId = "before", targetId = "R", targetPinId = "R.lines"),
                        UmlActivityEdge(
                            id = "e2",
                            sourceId = "R",
                            targetId = "Inner",
                            sourcePinId = "R.lines",
                            targetPinId = "Inner.lines",
                        ),
                        UmlActivityEdge(id = "e3", sourceId = "Inner", targetId = "c", sourcePinId = "Inner.lines"),
                        UmlActivityEdge(id = "e4", sourceId = "c", targetId = "Inner", targetPinId = "Inner.checked"),
                        UmlActivityEdge(
                            id = "e5",
                            sourceId = "Inner",
                            targetId = "R",
                            sourcePinId = "Inner.checked",
                            targetPinId = "R.checked",
                        ),
                        UmlActivityEdge(id = "e6", sourceId = "R", targetId = "after", sourcePinId = "R.checked"),
                    )
                val file = export(elements)
                val text = file.readText()
                text shouldContain "uml:ExpansionRegion"
                text shouldContain "uml:ExpansionNode"
                // EMF omits the default mode (iterative) in the file; the import reads it back.
                if (mode == UmlExpansionKind.ITERATIVE) text shouldNotContain "mode=\"iterative\""
                val back = import(file)
                val nodes = back.filterIsInstance<UmlActivityNode>()
                val r = nodes.single { it.name == "R" }
                val inner = nodes.single { it.name == "" }
                r.expansionMode shouldBe mode
                r.isStructured shouldBe true
                r.expansionNodes.map { Triple(it.name, it.direction, it.type) } shouldBe
                    listOf(Triple("lines", UmlPinDirection.IN, "OrderLine"), Triple("checked", UmlPinDirection.OUT, null))
                inner.expansionMode shouldBe UmlExpansionKind.PARALLEL
                inner.parentNodeId shouldBe r.id
                nodes.single { it.name == "c" }.parentNodeId shouldBe inner.id
                val edges = back.filterIsInstance<UmlActivityEdge>()
                edges.size shouldBe 6
                val into = edges.single { it.targetId == r.id && it.targetPinId == r.expansionNodes[0].id }
                nodes.single { it.id == into.sourceId }.name shouldBe "before"
                edges.any { it.sourcePinId == r.expansionNodes[0].id && it.targetPinId == inner.expansionNodes[0].id } shouldBe true
                edges.any { it.sourcePinId == inner.expansionNodes[1].id && it.targetPinId == r.expansionNodes[1].id } shouldBe true
                edges.any { it.sourcePinId == r.expansionNodes[1].id && nodes.single { n -> n.id == it.targetId }.name == "after" } shouldBe
                    true
            }
        }

        test("an unknown mode literal loads as iterative and a missing mode too") {
            val back =
                import(
                    foreign(
                        """<ownedNode xsi:type="uml:ExpansionRegion" xmi:id="x" name="bogus" mode="bogus" inputElement="i"/>
                           <ownedNode xsi:type="uml:ExpansionRegion" xmi:id="y" name="none"/>
                           <ownedNode xsi:type="uml:ExpansionNode" xmi:id="i" name="in" regionAsInput="x"/>""",
                    ),
                )
            val nodes = back.filterIsInstance<UmlActivityNode>()
            nodes.map { it.name to it.expansionMode } shouldBe
                listOf("bogus" to UmlExpansionKind.ITERATIVE, "none" to UmlExpansionKind.ITERATIVE)
            nodes.first().expansionNodes.map { it.name } shouldBe listOf("in")
        }

        test("hostile file: more than eight expansion nodes, dangling reference, expansion node without region") {
            val ids = (1..20).joinToString(" ") { "i$it" }
            val elements =
                (1..20).joinToString(
                    "",
                ) { """<ownedNode xsi:type="uml:ExpansionNode" xmi:id="i$it" name="n$it" regionAsInput="x"/>""" }
            val back =
                import(
                    foreign(
                        """<ownedNode xsi:type="uml:ExpansionRegion" xmi:id="x" name="X" inputElement="$ids"/>
                           $elements
                           <ownedNode xsi:type="uml:ExpansionNode" xmi:id="orphan" name="orphan" outgoing="e"/>
                           <ownedNode xsi:type="uml:OpaqueAction" xmi:id="a" name="a" incoming="e"/>
                           <edge xsi:type="uml:ObjectFlow" xmi:id="e" source="orphan" target="a"/>
                           <edge xsi:type="uml:ObjectFlow" xmi:id="e2" source="a" target="missing"/>""",
                    ),
                )
            val region = back.filterIsInstance<UmlActivityNode>().single { it.name == "X" }
            region.expansionNodes.size shouldBe UmlExpansionNode.MAX_EXPANSION_NODES
            back.filterIsInstance<UmlActivityEdge>().size shouldBe 0
        }
    })
