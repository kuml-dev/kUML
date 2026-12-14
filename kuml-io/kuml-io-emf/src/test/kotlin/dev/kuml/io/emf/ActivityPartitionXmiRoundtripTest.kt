package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationRole
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0082: activity partitions and edge weight travel through XMI; hostile and foreign input is handled. */
class ActivityPartitionXmiRoundtripTest :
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
            partitions: List<String> = emptyList(),
            owner: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, ownerActivityId = owner, partitionIds = partitions)

        fun export(
            elements: List<KumlElement>,
            exporter: XmiExporter = XmiExporter(),
        ): File {
            val file = File.createTempFile("kuml-wave52-", ".xmi")
            file.deleteOnExit()
            exporter.export(model = model(elements), outputFile = file)
            return file
        }

        fun roundTrip(elements: List<KumlElement>): List<KumlElement> =
            (XmiImporter().import(export(elements)).root as KumlDiagram).elements

        fun partition(
            activity: String,
            name: String,
        ) = UmlActivityPartition(id = "$activity.$name", name = name)

        test("two partitions, nodes in zero, one and two partitions") {
            val elements =
                listOf(
                    UmlActivity(id = "A", name = "A", partitions = listOf(partition("A", "Kunde"), partition("A", "Shop"))),
                    node("n0"),
                    node("n1", listOf("A.Kunde")),
                    node("n2", listOf("A.Kunde", "A.Shop")),
                    UmlActivityEdge(id = "e", sourceId = "n1", targetId = "n2"),
                )
            val file = export(elements)
            file.readText() shouldContain "uml:ActivityPartition"
            val back = (XmiImporter().import(file).root as KumlDiagram).elements
            val activity = back.filterIsInstance<UmlActivity>().single()
            activity.partitions.map { it.name } shouldBe listOf("Kunde", "Shop")
            val byName = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            val idOf = activity.partitions.associate { it.name to it.id }
            byName.getValue("n0").partitionIds shouldBe emptyList()
            byName.getValue("n1").partitionIds shouldBe listOf(idOf.getValue("Kunde"))
            byName.getValue("n2").partitionIds.toSet() shouldBe setOf(idOf.getValue("Kunde"), idOf.getValue("Shop"))
        }

        test("a parameter node can be in a partition") {
            val param = UmlParameter(id = "A.p", name = "p", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.IN)
            val pn =
                UmlActivityNode(
                    id = "pn",
                    name = "p",
                    kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    parameterId = "A.p",
                    partitionIds = listOf("A.Lane"),
                )
            val back =
                roundTrip(
                    listOf(UmlActivity(id = "A", name = "A", parameters = listOf(param), partitions = listOf(partition("A", "Lane"))), pn),
                )
            val activity = back.filterIsInstance<UmlActivity>().single()
            back.filterIsInstance<UmlActivityNode>().single().partitionIds shouldBe listOf(activity.partitions.single().id)
        }

        test("weight 3, star and no weight") {
            val elements =
                listOf(
                    UmlActivity(id = "A", name = "A"),
                    node("a"),
                    node("b"),
                    UmlActivityEdge(id = "e1", sourceId = "a", targetId = "b", weight = "3"),
                    UmlActivityEdge(id = "e2", sourceId = "b", targetId = "a", weight = "*"),
                    UmlActivityEdge(id = "e3", sourceId = "a", targetId = "a"),
                )
            val edges = roundTrip(elements).filterIsInstance<UmlActivityEdge>()
            edges.map { it.weight } shouldBe listOf("3", "*", null)
        }

        test("an invalid weight is left out of the export with a warning") {
            val exporter = XmiExporter()
            val file =
                export(
                    listOf(
                        UmlActivity(id = "A", name = "A"),
                        node("a"),
                        UmlActivityEdge(id = "e1", sourceId = "a", targetId = "a", weight = "-4"),
                    ),
                    exporter,
                )
            exporter.warnings.any { it.contains("invalid weight") } shouldBe true
            (XmiImporter().import(file).root as KumlDiagram)
                .elements
                .filterIsInstance<UmlActivityEdge>()
                .single()
                .weight shouldBe null
        }

        test("several frames keep the partitions of their own activity") {
            val elements =
                listOf(
                    UmlActivity(id = "A", name = "A", partitions = listOf(partition("A", "P"))),
                    UmlActivity(id = "B", name = "B", ownerActivityId = "A", partitions = listOf(partition("B", "Q"))),
                    node("a1", listOf("A.P"), owner = "A"),
                    node("b1", listOf("B.Q"), owner = "B"),
                )
            val back = roundTrip(elements)
            val activities = back.filterIsInstance<UmlActivity>().associateBy { it.name }
            activities.getValue("A").partitions.map { it.name } shouldBe listOf("P")
            activities.getValue("B").partitions.map { it.name } shouldBe listOf("Q")
            val nodes = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes.getValue("a1").partitionIds shouldBe
                listOf(
                    activities
                        .getValue("A")
                        .partitions
                        .single()
                        .id,
                )
            nodes.getValue("b1").partitionIds shouldBe
                listOf(
                    activities
                        .getValue("B")
                        .partitions
                        .single()
                        .id,
                )
        }

        test("an unknown or foreign partition ID gives a warning and no membership") {
            val exporter = XmiExporter()
            val file =
                export(
                    listOf(
                        UmlActivity(id = "A", name = "A", partitions = listOf(partition("A", "P"))),
                        node("n", listOf("nowhere")),
                    ),
                    exporter,
                )
            exporter.warnings.any { it.contains("of no exported partition") } shouldBe true
            (XmiImporter().import(file).root as KumlDiagram)
                .elements
                .filterIsInstance<UmlActivityNode>()
                .single()
                .partitionIds shouldBe
                emptyList()
        }

        test("export honours the partition cap") {
            val many = (1..40).map { partition("A", "P$it") }
            val exporter = XmiExporter()
            val file = export(listOf(UmlActivity(id = "A", name = "A", partitions = many)), exporter)
            exporter.warnings.any { it.contains("beyond the limit") } shouldBe true
            (XmiImporter().import(file).root as KumlDiagram)
                .elements
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions.size shouldBe
                UmlActivity.MAX_PARTITIONS
        }

        fun foreign(
            partitions: String,
            partitionRefs: String = "",
            edgeExtra: String = "",
        ): File {
            val file = File.createTempFile("kuml-wave52-foreign-", ".xmi")
            file.deleteOnExit()
            file.writeText(
                """<?xml version="1.0" encoding="UTF-8"?>
<uml:Model xmi:version="2.1" xmlns:xmi="http://schema.omg.org/spec/XMI/2.1" xmlns:uml="http://www.eclipse.org/uml2/5.0.0/UML" xmi:id="m" name="m">
  <packagedElement xmi:type="uml:Activity" xmi:id="act" name="Act"${if (partitionRefs.isEmpty()) "" else " partition=\"$partitionRefs\""}>
    <ownedNode xmi:type="uml:OpaqueAction" xmi:id="n1" name="one"/>
    <ownedNode xmi:type="uml:OpaqueAction" xmi:id="n2" name="two"/>
    <ownedNode xmi:type="uml:StructuredActivityNode" xmi:id="sn" name="struct"/>
    <edge xmi:type="uml:ControlFlow" xmi:id="e1" source="n1" target="n2"$edgeExtra/>
    $partitions
  </packagedElement>
</uml:Model>""",
            )
            return file
        }

        test("foreign file with sub-partitions, represents and a structured node member imports without a crash") {
            val file =
                foreign(
                    """<ownedGroup xmi:type="uml:ActivityPartition" xmi:id="p1" name="Lane" node="n1 sn" isDimension="true">
                         <subpartition xmi:type="uml:ActivityPartition" xmi:id="p2" name="Sub"/>
                       </ownedGroup>""",
                    partitionRefs = "p1",
                )
            val back = (XmiImporter().import(file).root as KumlDiagram).elements
            val activity = back.filterIsInstance<UmlActivity>().single()
            activity.partitions.map { it.name } shouldBe listOf("Lane", "Sub")
            val nodes = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes.keys shouldBe setOf("one", "two", "struct") // a plain structured node is imported since wave 54 (UML-0090)
            nodes.getValue("struct").partitionIds.size shouldBe 1
            nodes.getValue("one").partitionIds.size shouldBe 1
            nodes.getValue("two").partitionIds shouldBe emptyList()
        }

        test("foreign file with more than the cap of partitions is cut") {
            val groups = (1..50).joinToString("\n") { """<ownedGroup xmi:type="uml:ActivityPartition" xmi:id="g$it" name="G$it"/>""" }
            val refs = (1..50).joinToString(" ") { "g$it" }
            val back = (XmiImporter().import(foreign(groups, partitionRefs = refs)).root as KumlDiagram).elements
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions.size shouldBe UmlActivity.MAX_PARTITIONS
        }

        test("foreign file with a very long partition name is shortened") {
            val long = "n".repeat(100_000)
            val back =
                (
                    XmiImporter()
                        .import(
                            foreign("""<ownedGroup xmi:type="uml:ActivityPartition" xmi:id="g" name="$long"/>""", partitionRefs = "g"),
                        ).root as KumlDiagram
                ).elements
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions
                .single()
                .name.length shouldBe UmlActivityPartition.MAX_NAME_CHARS
        }

        test("foreign weights: huge number and text are dropped, a plain integer is kept") {
            fun weightOf(spec: String): String? {
                val file =
                    export(
                        listOf(
                            UmlActivity(id = "A", name = "A"),
                            node("a"),
                            UmlActivityEdge(id = "e", sourceId = "a", targetId = "a", weight = "3"),
                        ),
                    )
                val text = file.readText()
                val replaced = text.replace(Regex("<weight [^>]*/>"), spec)
                check(replaced != text) { "the exported file has no weight element" }
                file.writeText(replaced)
                return (XmiImporter().import(file).root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlActivityEdge>()
                    .single()
                    .weight
            }
            weightOf("""<weight xsi:type="uml:LiteralInteger" value="7"/>""") shouldBe "7"
            weightOf("""<weight xsi:type="uml:LiteralInteger" value="2000000"/>""") shouldBe null
            weightOf("""<weight xsi:type="uml:LiteralUnlimitedNatural" value="-1"/>""") shouldBe "*"
            weightOf("""<weight xsi:type="uml:LiteralString" value="lots"/>""") shouldBe null
            weightOf("""<weight xsi:type="uml:LiteralUnlimitedNatural" value="9"/>""") shouldBe "9"
        }
        // ── UML-0090: sub-partitions ────────────────────────────────────────────────────────

        test("three levels and a node in the super partition survive the round trip") {
            val partitions =
                listOf(
                    partition("A", "Company"),
                    UmlActivityPartition(id = "A.Sales", name = "Sales", superPartitionId = "A.Company"),
                    UmlActivityPartition(id = "A.Inside", name = "Inside", superPartitionId = "A.Sales"),
                    partition("A", "Ship"),
                )
            val file =
                export(
                    listOf(
                        UmlActivity(id = "A", name = "A", partitions = partitions),
                        node("top", listOf("A.Company")),
                        node("low", listOf("A.Inside")),
                    ),
                )
            file.readText() shouldContain "<subpartition"
            val back = (XmiImporter().import(file).root as KumlDiagram).elements
            val result = back.filterIsInstance<UmlActivity>().single().partitions
            result.map { it.name } shouldBe listOf("Company", "Sales", "Inside", "Ship")
            val byName = result.associateBy { it.name }
            byName.getValue("Company").superPartitionId shouldBe null
            byName.getValue("Sales").superPartitionId shouldBe byName.getValue("Company").id
            byName.getValue("Inside").superPartitionId shouldBe byName.getValue("Sales").id
            byName.getValue("Ship").superPartitionId shouldBe null
            val nodes = back.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes.getValue("top").partitionIds shouldBe listOf(byName.getValue("Company").id)
            nodes.getValue("low").partitionIds shouldBe listOf(byName.getValue("Inside").id)
        }

        test("an unusable super partition is exported at the top level with a warning") {
            val exporter = XmiExporter()
            val file =
                export(
                    listOf(
                        UmlActivity(
                            id = "A",
                            name = "A",
                            partitions = listOf(UmlActivityPartition(id = "A.P", name = "P", superPartitionId = "A.P")),
                        ),
                    ),
                    exporter,
                )
            exporter.warnings.any { it.contains("unusable super partition") } shouldBe true
            (XmiImporter().import(file).root as KumlDiagram)
                .elements
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions
                .single()
                .superPartitionId shouldBe null
        }

        fun chain(levels: Int): String {
            var xml = ""
            for (i in levels downTo 1) {
                val tag = if (i == 1) "ownedGroup" else "subpartition"
                xml = """<$tag xmi:type="uml:ActivityPartition" xmi:id="c$i" name="C$i">$xml</$tag>"""
            }
            return xml
        }

        fun importedChain(levels: Int): List<KumlElement> =
            (XmiImporter().import(foreign(chain(levels), partitionRefs = "c1")).root as KumlDiagram).elements

        test("a foreign hierarchy of four levels keeps the hierarchy and is reported by validation") {
            val back = importedChain(4)
            val partitions = back.filterIsInstance<UmlActivity>().single().partitions
            partitions.map { it.name } shouldBe listOf("C1", "C2", "C3", "C4")
            partitions.drop(1).map { it.superPartitionId } shouldBe partitions.dropLast(1).map { it.id }
            ActivityParameterChecks
                .check(back)
                .filter { it.code == "KUML-UML-E051" }
                .map { it.subjectId } shouldBe listOf(partitions.last().id)
        }

        test("a very deep foreign hierarchy is cut without a stack overflow") {
            val partitions = importedChain(60).filterIsInstance<UmlActivity>().single().partitions
            partitions.size shouldBe 17
        }

        test("foreign sub-partitions count against the cap") {
            val subs = (1..50).joinToString("") { """<subpartition xmi:type="uml:ActivityPartition" xmi:id="s$it" name="S$it"/>""" }
            val xml = """<ownedGroup xmi:type="uml:ActivityPartition" xmi:id="g" name="G">$subs</ownedGroup>"""
            val back = (XmiImporter().import(foreign(xml, partitionRefs = "g")).root as KumlDiagram).elements
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions.size shouldBe UmlActivity.MAX_PARTITIONS
        }

        // ── UML-0090: isDimension, isExternal, represents, edge ────────────────────────

        test("the four properties survive the round trip") {
            val order = UmlClass(id = "Order", name = "Order")
            val partitions =
                listOf(
                    UmlActivityPartition(id = "A.D", name = "D", isDimension = true),
                    UmlActivityPartition(
                        id = "A.S",
                        name = "S",
                        superPartitionId = "A.D",
                        isExternal = true,
                        representsId = "Order",
                        edgeIds = listOf("e"),
                    ),
                )
            val back =
                roundTrip(
                    listOf(
                        order,
                        UmlActivity(id = "A", name = "A", partitions = partitions),
                        node("a", listOf("A.S")),
                        node("b", listOf("A.S")),
                        UmlActivityEdge(id = "e", sourceId = "a", targetId = "b"),
                    ),
                )
            val result =
                back
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
                    .associateBy { it.name }
            result.getValue("D").isDimension shouldBe true
            result.getValue("D").isExternal shouldBe false
            result.getValue("S").isExternal shouldBe true
            result.getValue("S").representsId shouldBe back.filterIsInstance<UmlClass>().single().id
            result.getValue("S").edgeIds shouldBe listOf(back.filterIsInstance<UmlActivityEdge>().single().id)
        }

        test("an attribute as represented element survives the round trip") {
            val cls =
                UmlClass(
                    id = "Order",
                    name = "Order",
                    attributes = listOf(UmlProperty(id = "Order.shop", name = "shop", type = UmlTypeRef(name = "Int"))),
                )
            val partition = UmlActivityPartition(id = "A.P", name = "P", representsId = "Order.shop")
            val back = roundTrip(listOf(cls, UmlActivity(id = "A", name = "A", partitions = listOf(partition))))
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions
                .single()
                .representsId shouldBe "Order.shop"
        }

        test("a collaboration role as represented element survives the round trip") {
            val auth =
                UmlCollaboration(
                    id = "Auth",
                    name = "Auth",
                    roles = listOf(UmlCollaborationRole(id = "Auth::client", name = "client", type = UmlTypeRef(name = "User"))),
                )
            val partition = UmlActivityPartition(id = "A.P", name = "P", representsId = "Auth::client")
            val back = roundTrip(listOf(auth, UmlActivity(id = "A", name = "A", partitions = listOf(partition))))
            back
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions
                .single()
                .representsId shouldBe
                back
                    .filterIsInstance<UmlCollaboration>()
                    .single()
                    .roles
                    .single()
                    .id
        }

        test("a plain partition writes none of the new XMI features") {
            val text = export(listOf(UmlActivity(id = "A", name = "A", partitions = listOf(partition("A", "P"))), node("n"))).readText()
            text shouldNotContain "isDimension"
            text shouldNotContain "isExternal"
            text shouldNotContain "represents="
            text.lines().filter { "uml:ActivityPartition" in it }.forEach { it shouldNotContain "edge=" }
        }

        test("export warns for an unresolved represents and an unknown edge and still saves") {
            val exporter = XmiExporter()
            val partition = UmlActivityPartition(id = "A.P", name = "P", representsId = "nothing", edgeIds = listOf("none"))
            val file = export(listOf(UmlActivity(id = "A", name = "A", partitions = listOf(partition))), exporter)
            exporter.warnings.any { it.contains("represents 'nothing'") } shouldBe true
            exporter.warnings.any { it.contains("names edge 'none'") } shouldBe true
            file.readText() shouldNotContain "represents="
        }

        fun importedPartition(
            xml: String,
            extra: String = "",
        ): UmlActivityPartition {
            val file = foreign(extra + xml, partitionRefs = "p")
            return (XmiImporter().import(file).root as KumlDiagram)
                .elements
                .filterIsInstance<UmlActivity>()
                .single()
                .partitions
                .single()
        }

        test("import drops represents of an element that is not imported and edges of skipped nodes") {
            // Edge ends are only set when the nodes list `incoming` / `outgoing`.
            val extra =
                """<ownedNode xmi:type="uml:OpaqueAction" xmi:id="a" name="a" outgoing="ok bad"/>
                   <ownedNode xmi:type="uml:OpaqueAction" xmi:id="b" name="b" incoming="ok"/>
                   <ownedNode xmi:type="uml:LoopNode" xmi:id="loop" name="loop" incoming="bad"/>
                   <edge xmi:type="uml:ControlFlow" xmi:id="ok" source="a" target="b"/>
                   <edge xmi:type="uml:ControlFlow" xmi:id="bad" source="a" target="loop"/>
                   <ownedComment xmi:type="uml:Comment" xmi:id="c"/>"""
            val result =
                importedPartition(
                    """<ownedGroup xmi:type="uml:ActivityPartition" xmi:id="p" name="P" represents="c" edge="ok bad"/>""",
                    extra = extra,
                )
            result.representsId shouldBe null
            result.edgeIds shouldBe listOf("ok")
        }

        test("references to another file are dropped and never followed") {
            val outside = File.createTempFile("kuml-wave64-outside-", ".xmi")
            outside.deleteOnExit()
            outside.writeText("not xml at all")
            val href = outside.toURI().toString()
            val file =
                foreign(
                    """<ownedGroup xmi:type="uml:ActivityPartition" xmi:id="p" name="P">
                         <represents xmi:type="uml:Class" href="$href#x"/>
                         <edge xmi:type="uml:ControlFlow" href="$href#y"/>
                       </ownedGroup>""",
                    partitionRefs = "p",
                )
            val emf = XmiReader().read(file)
            val back = (EmfToUmlConverter().convert(emf).root as KumlDiagram).elements
            val result =
                back
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
                    .single()
            result.representsId shouldBe null
            result.edgeIds shouldBe emptyList()
            // Neither reading nor converting loaded the other file.
            emf
                .eResource()
                .resourceSet.resources.size shouldBe 1
        }
    })
