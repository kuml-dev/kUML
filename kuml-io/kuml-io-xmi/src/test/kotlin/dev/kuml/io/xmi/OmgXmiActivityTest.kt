@file:Suppress("RequireNamedArguments")

package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTypeRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private class ActApplied(
    override val stereotypeName: String,
    override val profileNamespace: String = "kuml.act",
    override val tags: Map<String, TagValue> = emptyMap(),
) : AppliedStereotype

private fun node(
    id: String,
    kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
    name: String = id,
) = UmlActivityNode(id = id, name = name, kind = kind)

private fun flow(
    id: String,
    from: String,
    to: String,
) = UmlActivityEdge(id = id, sourceId = from, targetId = to)

private fun act(
    id: String = "A",
    name: String = "A",
) = UmlActivity(id = id, name = name)

private fun Document.activity(name: String = "A"): Element = byName(xmiType = "uml:Activity", name = name)

private fun Element.nodes(): List<Element> = childElements("node")

class OmgXmiActivityTest :
    FunSpec({
        test("a simple activity has one node per kind and flows between them") {
            val result =
                export(
                    act(),
                    node("i", UmlActivityNodeKind.INITIAL),
                    node("a"),
                    node("d", UmlActivityNodeKind.DECISION),
                    node("m", UmlActivityNodeKind.MERGE),
                    node("f", UmlActivityNodeKind.ACTIVITY_FINAL),
                    node("ff", UmlActivityNodeKind.FLOW_FINAL),
                    flow("e1", "i", "a"),
                    flow("e2", "a", "d"),
                    UmlActivityEdge(id = "e3", sourceId = "d", targetId = "m", guard = "x < 1 & \"y\""),
                    flow("e4", "m", "f"),
                    flow("e5", "d", "ff"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val activity = doc.activity()
            activity.nodes().map { it.xmiType() } shouldBe
                listOf(
                    "uml:InitialNode",
                    "uml:OpaqueAction",
                    "uml:DecisionNode",
                    "uml:MergeNode",
                    "uml:ActivityFinalNode",
                    "uml:FlowFinalNode",
                )
            activity.childElements("edge").map { it.xmiType() }.toSet() shouldBe setOf("uml:ControlFlow")
            activity.childElements("edge").size shouldBe 5
            val e1 = activity.childElements("edge").first()
            e1.child("source").idref() shouldBe activity.nodes()[0].xmiId()
            e1.child("target").idref() shouldBe activity.nodes()[1].xmiId()
            activity.nodes()[0].getAttribute("visibility") shouldBe "public"
            val guard = activity.childElements("edge")[2].child("guard")
            guard.xmiType() shouldBe "uml:OpaqueExpression"
            guard.child("body").textContent shouldBe "x < 1 & \"y\""
            result.xml shouldNotContain "ownedNode"
            result.warnings.none { it.contains("left out") } shouldBe true
        }

        test("fork, join, object node and object flow") {
            val doc =
                parse(
                    export(
                        act(),
                        node("fk", UmlActivityNodeKind.FORK),
                        node("jn", UmlActivityNodeKind.JOIN),
                        node("o", UmlActivityNodeKind.OBJECT),
                        UmlActivityEdge(id = "e1", sourceId = "fk", targetId = "o", isObjectFlow = true),
                        flow("e2", "o", "jn"),
                    ).xml,
                )
            assertWellFormed(doc)
            doc.ofType("uml:ForkNode").size shouldBe 1
            doc.ofType("uml:JoinNode").size shouldBe 1
            doc.ofType("uml:CentralBufferNode").size shouldBe 1
            doc.ofType("uml:ObjectFlow").size shouldBe 1
        }

        test("a call behavior action refers to an activity that comes later; an unknown target is a warning") {
            val result =
                export(
                    act(id = "A", name = "A"),
                    UmlActivityNode(
                        id = "c",
                        name = "c",
                        kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                        calledActivityId = "B",
                        ownerActivityId = "A",
                    ),
                    UmlActivityNode(
                        id = "c2",
                        name = "c2",
                        kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                        calledActivityId = "Z",
                        ownerActivityId = "A",
                    ),
                    UmlActivityNode(id = "c3", name = "c3", kind = UmlActivityNodeKind.CALL_BEHAVIOR, ownerActivityId = "A"),
                    act(id = "B", name = "B"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.byName("uml:CallBehaviorAction", "c").child("behavior").idref() shouldBe doc.activity("B").xmiId()
            doc.byName("uml:CallBehaviorAction", "c2").childElements("behavior").size shouldBe 0
            result.warnings.any { it.contains("names no exported activity") } shouldBe true
            result.warnings.any { it.contains("names no activity") } shouldBe true
        }

        test("parameters and parameter nodes") {
            val param = UmlParameter(id = "p1", name = "in1", type = UmlTypeRef(name = "Integer"), direction = ParameterDirection.IN)
            val result =
                export(
                    UmlActivity(id = "A", name = "A", parameters = listOf(param)),
                    UmlActivityNode(id = "pn", name = "in1", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "p1"),
                    UmlActivityNode(id = "pn2", name = "x", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "nope"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val activity = doc.activity()
            val parameter = activity.child("ownedParameter")
            parameter.xmiType() shouldBe "uml:Parameter"
            val parameterNode = activity.nodes().single()
            parameterNode.xmiType() shouldBe "uml:ActivityParameterNode"
            parameterNode.child("parameter").idref() shouldBe parameter.xmiId()
            result.warnings.any { it.contains("pn2") && it.contains("names no exported parameter") } shouldBe true
        }

        test("pins of opaque and call behavior actions, types, multiplicity and flags") {
            val pins =
                listOf(
                    UmlPin(id = "p1", name = "in", direction = UmlPinDirection.IN, type = "Integer", multiplicity = "0..*"),
                    UmlPin(id = "p2", name = "out", direction = UmlPinDirection.OUT, type = "Order"),
                    UmlPin(id = "p3", name = "bad", direction = UmlPinDirection.IN, type = "Nowhere", multiplicity = "x..y..z"),
                    UmlPin(id = "p4", name = "s", direction = UmlPinDirection.OUT, isStream = true),
                )
            val result =
                export(
                    UmlClass(id = "Order", name = "Order"),
                    act(),
                    UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, pins = pins),
                    UmlActivityNode(
                        id = "c",
                        name = "c",
                        kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                        calledActivityId = "A",
                        pins =
                            listOf(
                                UmlPin(id = "q1", name = "qin", direction = UmlPinDirection.IN),
                                UmlPin(id = "q2", name = "qout", direction = UmlPinDirection.OUT),
                            ),
                    ),
                    UmlActivityNode(id = "d", name = "d", kind = UmlActivityNodeKind.DECISION, pins = pins.take(1)),
                    UmlActivityEdge(id = "e1", sourceId = "a", targetId = "c", sourcePinId = "p2", targetPinId = "q1", isObjectFlow = true),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val action = doc.byName("uml:OpaqueAction", "a")
            action.childElements("inputValue").map { it.xmiType() } shouldBe listOf("uml:InputPin", "uml:InputPin")
            action.childElements("outputValue").map { it.xmiType() } shouldBe listOf("uml:OutputPin", "uml:OutputPin")
            val input = action.childElements("inputValue").first()
            input.child("type").getAttribute("href") shouldContain "Integer"
            input.child("lowerValue").getAttribute("value") shouldBe "0"
            input.child("upperValue").getAttribute("value") shouldBe "*"
            action
                .childElements("outputValue")
                .first()
                .child("type")
                .idref() shouldBe doc.byName("uml:Class", "Order").xmiId()
            val call = doc.byName("uml:CallBehaviorAction", "c")
            call.childElements("argument").size shouldBe 1
            call.childElements("result").size shouldBe 1
            result.warnings.any { it.contains("Nowhere") } shouldBe true
            result.warnings.any { it.contains("Multiplicity of pin 'bad' is not valid") } shouldBe true
            result.warnings.any { it.contains("effect, stream and exception flags are not written") } shouldBe true
            result.warnings.any { it.contains("only an action has pins") } shouldBe true
            // The edge ends at pins.
            val edge = doc.activity().child("edge")
            edge.child("source").idref() shouldBe action.childElements("outputValue").first().xmiId()
            edge.child("target").idref() shouldBe call.child("argument").xmiId()
        }

        test("an edge to a pin of another node is left out") {
            val result =
                export(
                    act(),
                    UmlActivityNode(
                        id = "a",
                        name = "a",
                        kind = UmlActivityNodeKind.ACTION,
                        pins = listOf(UmlPin(id = "p", name = "p", direction = UmlPinDirection.OUT)),
                    ),
                    node("b"),
                    UmlActivityEdge(id = "e", sourceId = "b", targetId = "a", sourcePinId = "p"),
                    flow("e2", "a", "missing"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.activity().childElements("edge").size shouldBe 0
            result.warnings.count { it.contains("was left out: its") } shouldBe 2
        }

        test("weight and guard are written; escaping and control characters are handled") {
            val result =
                export(
                    act(),
                    node("a"),
                    node("b"),
                    UmlActivityEdge(id = "e1", sourceId = "a", targetId = "b", weight = "3"),
                    UmlActivityEdge(id = "e2", sourceId = "a", targetId = "b", weight = "*"),
                    UmlActivityEdge(id = "e3", sourceId = "a", targetId = "b", weight = "-1"),
                    UmlActivityEdge(id = "e4", sourceId = "a", targetId = "b", guard = "g<&>\"'\u0001"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val edges = doc.activity().childElements("edge")
            edges[0].child("weight").xmiType() shouldBe "uml:LiteralInteger"
            edges[0].child("weight").getAttribute("value") shouldBe "3"
            edges[1].child("weight").xmiType() shouldBe "uml:LiteralUnlimitedNatural"
            edges[1].child("weight").getAttribute("value") shouldBe "*"
            edges[2].childElements("weight").size shouldBe 0
            edges[3].child("guard").child("body").textContent shouldBe "g<&>\"'�"
            result.warnings.any { it.contains("invalid weight") } shouldBe true
            result.warnings.any { it.contains("invalid XML character") } shouldBe true
        }

        test("partitions: flat, nested, flags, members, edges, represents") {
            val partitions =
                listOf(
                    UmlActivityPartition(id = "P1", name = "Dim", isDimension = true),
                    UmlActivityPartition(id = "P2", name = "Sub", superPartitionId = "P1", isExternal = true, representsId = "Order"),
                    UmlActivityPartition(id = "P3", name = "Flat", edgeIds = listOf("e1", "unknown"), representsId = "nowhere"),
                    UmlActivityPartition(id = "P4", name = "Loop", superPartitionId = "P5"),
                    UmlActivityPartition(id = "P5", name = "Loop2", superPartitionId = "P4"),
                )
            val result =
                export(
                    UmlClass(id = "Order", name = "Order"),
                    UmlActivity(id = "A", name = "A", partitions = partitions),
                    UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, partitionIds = listOf("P2", "P3", "zz")),
                    node("b"),
                    flow("e1", "a", "b"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val activity = doc.activity()
            val tops = activity.childElements("partition")
            tops.map { it.getAttribute("name") } shouldBe listOf("Dim", "Flat", "Loop", "Loop2")
            val dim = tops[0]
            dim.getAttribute("isDimension") shouldBe "true"
            val sub = dim.child("subpartition")
            sub.xmiType() shouldBe "uml:ActivityPartition"
            sub.getAttribute("isExternal") shouldBe "true"
            sub.child("represents").idref() shouldBe doc.byName("uml:Class", "Order").xmiId()
            sub.child("node").idref() shouldBe doc.byName("uml:OpaqueAction", "a").xmiId()
            tops[1].child("edge").idref() shouldBe activity.child("edge").xmiId()
            tops[1].childElements("represents").size shouldBe 0
            result.warnings.any { it.contains("unusable super partition") } shouldBe true
            result.warnings.any { it.contains("names edge 'unknown'") } shouldBe true
            result.warnings.any { it.contains("represents 'nowhere'") } shouldBe true
            result.warnings.any { it.contains("names partition 'zz'") } shouldBe true
        }

        test("partitions beyond the cap are left out with a warning") {
            val partitions = (1..40).map { UmlActivityPartition(id = "P$it", name = "P$it") }
            val result = export(UmlActivity(id = "A", name = "A", partitions = partitions))
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.activity().childElements("partition").size shouldBe 32
            result.warnings.any { it.contains("8 activity partition(s) beyond the limit of 32") } shouldBe true
        }

        test("an interruptible region is a group with node and interruptingEdge references") {
            val result =
                export(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        regions = listOf(UmlInterruptibleRegion(id = "R", name = "R", interruptingEdgeIds = listOf("e1", "zz"))),
                    ),
                    UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, regionIds = listOf("R", "none")),
                    node("b"),
                    flow("e1", "a", "b"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val group = doc.activity().child("group")
            group.xmiType() shouldBe "uml:InterruptibleActivityRegion"
            group.child("interruptingEdge").idref() shouldBe doc.activity().child("edge").xmiId()
            group.child("node").idref() shouldBe doc.byName("uml:OpaqueAction", "a").xmiId()
            result.warnings.any { it.contains("names interrupting edge 'zz'") } shouldBe true
            result.warnings.any { it.contains("names region 'none'") } shouldBe true
        }

        test("a structured node owns its children and the edges inside it") {
            val result =
                export(
                    act(),
                    UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.ACTION, isStructured = true),
                    UmlActivityNode(id = "c1", name = "c1", kind = UmlActivityNodeKind.ACTION, parentNodeId = "s"),
                    UmlActivityNode(id = "c2", name = "c2", kind = UmlActivityNodeKind.ACTION, parentNodeId = "s"),
                    node("out"),
                    flow("in", "c1", "c2"),
                    flow("cross", "c2", "out"),
                    UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION, parentNodeId = "x"),
                    UmlActivityNode(id = "y", name = "y", kind = UmlActivityNodeKind.ACTION, parentNodeId = "y2"),
                    UmlActivityNode(id = "y2", name = "y2", kind = UmlActivityNodeKind.ACTION, parentNodeId = "y"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val structured = doc.byName("uml:StructuredActivityNode", "s")
            structured.nodes().map { it.getAttribute("name") } shouldBe listOf("c1", "c2")
            structured.childElements("edge").size shouldBe 1
            doc.activity().childElements("edge").size shouldBe 1
            doc.activity().nodes().map { it.getAttribute("name") } shouldContain "x"
            doc.activity().nodes().map { it.getAttribute("name") } shouldContain "y"
            result.warnings.any { it.contains("'x' names parent 'x'") } shouldBe true
        }

        test("an expansion region has its mode and refers to expansion nodes of the activity") {
            val region =
                UmlActivityNode(
                    id = "r",
                    name = "r",
                    kind = UmlActivityNodeKind.ACTION,
                    isStructured = true,
                    expansionMode = UmlExpansionKind.PARALLEL,
                    expansionNodes =
                        listOf(
                            UmlExpansionNode(id = "r.in", name = "in", direction = UmlPinDirection.IN, type = "Integer"),
                            UmlExpansionNode(id = "r.out", name = "out", direction = UmlPinDirection.OUT),
                        ),
                )
            val result =
                export(
                    act(),
                    region,
                    node("a"),
                    UmlActivityEdge(id = "e", sourceId = "a", targetId = "r", targetPinId = "r.in", isObjectFlow = true),
                    UmlActivityNode(
                        id = "plain",
                        name = "plain",
                        kind = UmlActivityNodeKind.ACTION,
                        expansionMode = UmlExpansionKind.STREAM,
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val xmlRegion = doc.byName("uml:ExpansionRegion", "r")
            xmlRegion.getAttribute("mode") shouldBe "parallel"
            val input = doc.byName("uml:ExpansionNode", "in")
            val output = doc.byName("uml:ExpansionNode", "out")
            xmlRegion.child("inputElement").idref() shouldBe input.xmiId()
            xmlRegion.child("outputElement").idref() shouldBe output.xmiId()
            input.parentNode shouldBe doc.activity()
            input.child("type").getAttribute("href") shouldContain "Integer"
            doc
                .activity()
                .child("edge")
                .child("target")
                .idref() shouldBe input.xmiId()
            result.warnings.any { it.contains("it is no expansion region") } shouldBe true
        }

        test("several activities: each owns its nodes, an edge follows its source, a nested one is an ownedBehavior") {
            val result =
                export(
                    act(id = "A", name = "A"),
                    UmlActivity(id = "B", name = "B", ownerActivityId = "A"),
                    UmlActivityNode(id = "a1", name = "a1", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "A"),
                    UmlActivityNode(id = "b1", name = "b1", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "B"),
                    UmlActivityNode(id = "b2", name = "b2", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "B"),
                    node("orphan"),
                    flow("eb", "b1", "b2"),
                    flow("ea", "a1", "b1"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val a = doc.activity("A")
            val b = doc.activity("B")
            b.parentNode shouldBe a
            b.tagName shouldBe "ownedBehavior"
            a.nodes().map { it.getAttribute("name") } shouldBe listOf("a1")
            b.nodes().map { it.getAttribute("name") } shouldBe listOf("b1", "b2")
            a
                .childElements("edge")
                .single()
                .child("target")
                .idref() shouldBe doc.byName("uml:OpaqueAction", "b1").xmiId()
            b.childElements("edge").size shouldBe 1
            result.warnings.any { it.contains("'orphan' belongs to no activity frame") } shouldBe true
        }

        test("grouped mode names an edge that starts at a node without a frame, or at an unknown node") {
            val framed = UmlActivityNode(id = "f1", name = "f1", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "A")
            val framedTarget = UmlActivityNode(id = "f2", name = "f2", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "A")
            val result =
                export(
                    act("A"),
                    act("B"),
                    framed,
                    framedTarget,
                    node("orphan"),
                    flow("fromOrphan", "orphan", "f1"),
                    flow("fromUnknown", "nowhere", "f1"),
                    flow("ok", "f1", "f2"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            result.warnings.any { it.contains("edge 'fromOrphan' starts at a node that belongs to no activity frame") } shouldBe true
            result.warnings.any { it.contains("edge 'fromUnknown' starts at a node that belongs to no activity frame") } shouldBe true
            result.warnings.none { it.contains("edge 'ok' starts at") } shouldBe true
            result.warnings.any { it.contains("'orphan' belongs to no activity frame") } shouldBe true
            doc.allElements().filter { it.tagName == "edge" }.map { it.xmiId() } shouldBe listOf("ok")
        }

        test("a nesting cycle or a chain that is too deep stays at the top") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A", ownerActivityId = "B"),
                    UmlActivity(id = "B", name = "B", ownerActivityId = "A"),
                    UmlActivity(id = "S", name = "S", ownerActivityId = "S"),
                    UmlActivity(id = "U", name = "U", ownerActivityId = "none"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.ofType("uml:Activity").size shouldBe 4
            doc.ofType("uml:Activity").all { it.tagName == "packagedElement" } shouldBe true
            result.warnings.count { it.contains("exported at the top level") } shouldBe 4

            val chain =
                (1..7).map { UmlActivity(id = "L$it", name = "L$it", ownerActivityId = if (it == 1) null else "L${it - 1}") }
            val deep = parse(export(*chain.toTypedArray()).xml)
            assertWellFormed(deep)
            deep.activity("L1").tagName shouldBe "packagedElement"
            deep.activity("L4").tagName shouldBe "ownedBehavior"
            deep.activity("L5").tagName shouldBe "packagedElement"
        }

        test("repeated ids of nodes, pins and edges are left out") {
            val pin = UmlPin(id = "p", name = "p", direction = UmlPinDirection.IN)
            val result =
                export(
                    act(),
                    UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, pins = listOf(pin, pin)),
                    node("a", name = "again"),
                    node("b"),
                    flow("e", "a", "b"),
                    flow("e", "b", "a"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.activity().nodes().size shouldBe 2
            doc.activity().childElements("edge").size shouldBe 1
            result.warnings.any { it.contains("Activity node 'a' repeats an id") } shouldBe true
            result.warnings.any { it.contains("Pin 'p' repeats an id") } shouldBe true
            result.warnings.any { it.contains("Activity edge 'e' repeats an id") } shouldBe true
        }

        test("more nodes and edges than the caps are left out; the output stays well formed") {
            val nodes = (1..2001).map { node("n$it") }
            val edges = (1..4001).map { flow("e$it", "n1", "n2") }
            val result = export(act(), *nodes.toTypedArray(), *edges.toTypedArray())
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.activity().nodes().size shouldBe 2000
            doc.activity().childElements("edge").size shouldBe 4000
            result.warnings.any { it.contains("1 activity node(s) beyond the limit of 2000") } shouldBe true
            result.warnings.any { it.contains("1 activity edge(s) beyond the limit of 4000") } shouldBe true
        }

        test("an activity alone is exportable; nodes without an activity are only counted") {
            assertWellFormed(parse(export(act()).xml))
            val error = shouldThrow<OmgXmiUnsupportedModelException> { export(node("a"), flow("e", "a", "a")) }
            error.unsupported shouldBe mapOf("UmlActivityNode" to 1, "UmlActivityEdge" to 1)
            val result = export(UmlClass(id = "C", name = "C"), node("a"), flow("e", "a", "a"))
            result.warnings.single { it.startsWith("OMG XMI export") } shouldBe
                "OMG XMI export (static structure, instances, state machines, activities and interactions) left out 2 element(s): " +
                "1 x UmlActivityNode, 1 x UmlActivityEdge"
        }

        test("activities in a package are exported there; nodes in the diagram belong to the first activity") {
            val doc =
                parse(
                    export(
                        UmlPackage(id = "pk", name = "pk", members = listOf(act())),
                        node("a"),
                        node("b"),
                        flow("e", "a", "b"),
                    ).xml,
                )
            assertWellFormed(doc)
            doc.byName("uml:Package", "pk").child("packagedElement").xmiType() shouldBe "uml:Activity"
            doc.activity().nodes().size shouldBe 2
        }

        test("stereotypes on an activity and a node are applied") {
            val applied = listOf<AppliedStereotype>(ActApplied(stereotypeName = "st"))
            val definition = UmlStereotype(id = "s", name = "st", metaclasses = listOf("Activity", "OpaqueAction", "Class"))
            val result =
                export(
                    definition,
                    UmlActivity(id = "A", name = "A", appliedStereotypes = applied),
                    UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, appliedStereotypes = applied),
                    UmlActivityNode(id = "i", name = "i", kind = UmlActivityNodeKind.INITIAL, appliedStereotypes = applied),
                )
            result.xml shouldContain "base_Activity"
            result.xml shouldContain "base_OpaqueAction"
            result.xml shouldNotContain "base_InitialNode"
        }

        test("output is reproducible and the class subtree is unchanged by an activity") {
            val cls = UmlClass(id = "C", name = "C")
            val first = export(cls, act(), node("a")).xml
            first shouldBe export(cls, act(), node("a")).xml
            val without = parse(export(cls).xml).byName(xmiType = "uml:Class", name = "C")
            val with = parse(first).byName(xmiType = "uml:Class", name = "C")
            with.childElements().map { it.tagName } shouldBe without.childElements().map { it.tagName }
        }

        test("partition names are cut at 80 characters without splitting a surrogate pair") {
            val name = "x".repeat(79) + "😀"
            val doc =
                parse(
                    export(UmlActivity(id = "A", name = "A", partitions = listOf(UmlActivityPartition(id = "P", name = name)))).xml,
                )
            assertWellFormed(doc)
            doc.activity().child("partition").getAttribute("name") shouldBe "x".repeat(79)
        }
    })
