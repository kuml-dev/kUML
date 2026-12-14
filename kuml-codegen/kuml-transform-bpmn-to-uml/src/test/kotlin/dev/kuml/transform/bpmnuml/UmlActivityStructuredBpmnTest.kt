package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.constraint.BpmnConstraintChecker
import dev.kuml.bpmn.constraint.ViolationSeverity
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnFlowNode
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.codegen.m2m.TransformContext
import dev.kuml.codegen.m2m.TransformResult
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.io.bpmn.BpmnXmlExporter
import dev.kuml.io.bpmn.BpmnXmlImporter
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0092: structured activity nodes become sub-processes. */
class UmlActivityStructuredBpmnTest :
    FunSpec({
        fun evaluateBpmn(script: String): BpmnModel {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Bpmn).model
        }

        fun action(
            id: String,
            parent: String? = null,
            structured: Boolean = false,
            owner: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = structured,
            parentNodeId = parent,
            ownerActivityId = owner,
        )

        fun edge(
            from: String,
            to: String,
            guard: String? = null,
        ) = UmlActivityEdge(id = "e_${from}_${to}_$guard", sourceId = from, targetId = to, guard = guard)

        fun diagram(vararg elements: KumlElement) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList())

        fun convert(d: KumlDiagram) = UmlActivityToBpmnMapper.mapModel(d)!!

        fun BpmnModel.notes(): String =
            processes.joinToString("\n") {
                (it.metadata[UmlActivityToBpmnMapper.META_CONVERSION_NOTES] as? KumlMetaValue.Text)?.value.orEmpty()
            }

        /** "Name[children; flows]" of every node, flows by node name. */
        fun shape(
            nodes: List<BpmnFlowNode>,
            flows: List<SequenceFlow>,
        ): String {
            val names = nodes.associate { it.id to it.name }
            val nodeText =
                nodes.joinToString(",") {
                    if (it is BpmnSubProcess) "${it.name}[${shape(it.flowElementNodes, it.innerSequenceFlows)}]" else "${it.name}"
                }
            val flowText =
                flows.joinToString(",") {
                    // every sequence flow connects two nodes of the same container
                    "${names.getValue(it.sourceRef)}>${names.getValue(it.targetRef)}" +
                        it.conditionExpression?.let { c -> "?$c" }.orEmpty()
                }
            return "$nodeText;$flowText"
        }

        fun BpmnModel.shape() = processes.joinToString("|") { shape(it.flowNodes, it.sequenceFlows) }

        fun checked(d: KumlDiagram): BpmnModel {
            val model = convert(d)
            evaluateBpmn(BpmnProcessScriptRenderer.render(model)).shape() shouldBe model.shape()
            return model
        }

        test("simple and nested structured nodes keep their children and inner flows") {
            val model =
                checked(
                    diagram(
                        action("s", structured = true),
                        action("a", parent = "s"),
                        action("t", parent = "s", structured = true),
                        action("b", parent = "t"),
                        action("c", parent = "t"),
                        edge("a", "t"),
                        edge("b", "c"),
                    ),
                )
            model.shape() shouldBe "s[a,t[b,c;b>c];a>t];"
        }

        test("an empty structured node is a collapsed sub-process") {
            val model = checked(diagram(action("s", structured = true)))
            val sub =
                model.processes
                    .single()
                    .flowNodes
                    .single() as BpmnSubProcess
            sub.expanded shouldBe false
        }

        test("flows across the boundary are lifted, loops dropped and duplicates written once, each with a note") {
            val model =
                checked(
                    diagram(
                        action("x"),
                        action("s", structured = true),
                        action("a", parent = "s"),
                        action("b", parent = "s"),
                        action("y"),
                        edge("x", "a", "go"),
                        edge("x", "b", "go"),
                        edge("b", "y"),
                        edge("a", "y"),
                        edge("s", "a"),
                        edge("a", "s"),
                    ),
                )
            model.shape() shouldBe "x,s[a,b;],y;x>s?go,s>y"
            model.notes() shouldContain "crosses a structured node"
            model.notes() shouldContain "written once"
            model.notes() shouldContain "'s' -> 'a' not exported"
            model.notes() shouldContain "'a' -> 's' not exported"
        }

        test("unchanged parallel flows are not merged, and a lifted flow yields to an unchanged one") {
            val model =
                checked(
                    diagram(
                        action("x"),
                        action("s", structured = true),
                        action("a", parent = "s"),
                        edge("x", "a"),
                        edge("x", "s"),
                        edge("x", "s"),
                    ),
                )
            model.shape() shouldBe "x,s[a;];x>s,x>s"
        }

        test("a parameter of an inner task is written inside that task in XML") {
            val model =
                convert(
                    diagram(
                        UmlActivity(
                            id = "f",
                            name = "F",
                            parameters = listOf(UmlParameter(id = "f.order", name = "order", type = UmlTypeRef(name = "T"))),
                        ),
                        UmlActivityNode(
                            id = "p",
                            name = "order",
                            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                            parameterId = "f.order",
                        ),
                        action("s", structured = true),
                        action("a", parent = "s"),
                        UmlActivityEdge(id = "o", sourceId = "p", targetId = "a", isObjectFlow = true),
                    ),
                )
            model.processes
                .single()
                .dataAssociations
                .size shouldBe 1
            val evaluated = evaluateBpmn(BpmnProcessScriptRenderer.render(model))
            evaluated.processes
                .single()
                .dataAssociations
                .size shouldBe 1
            val xml = BpmnXmlExporter().export(evaluated)
            xml shouldNotContain "<dataAssociation "
            val task = xml.substringAfter("<subProcess").substringAfter("<task ").substringBefore("</task>")
            task shouldContain "<ioSpecification"
            task shouldContain "<dataInputAssociation"
            val imported = BpmnXmlImporter().import(xml)
            val sub =
                imported.processes
                    .single()
                    .flowNodes
                    .single() as BpmnSubProcess
            sub.innerDataAssociations.single().targetRef shouldBe
                sub.flowElementNodes
                    .single()
                    .id
            BpmnXmlExporter().export(imported) shouldContain "<dataInputAssociation"
        }

        test("unusable parents end on the top level with a note and terminate") {
            val chain = (1..10).map { action("n$it", parent = if (it == 1) null else "n${it - 1}", structured = true) }
            val model =
                checked(
                    diagram(
                        *(
                            chain +
                                action("unknown", parent = "nope") +
                                action("c1", parent = "c2", structured = true) +
                                action("c2", parent = "c1", structured = true) +
                                action("plain") +
                                action("ofPlain", parent = "plain") +
                                action("self", parent = "self", structured = true) +
                                UmlActivityNode(
                                    id = "m",
                                    name = "",
                                    kind = UmlActivityNodeKind.MERGE,
                                    isStructured = true,
                                )
                        ).toTypedArray(),
                    ),
                )
            val top =
                model.processes
                    .single()
                    .flowNodes
                    .map { it.name }
            top shouldContainAll listOf("n1", "n10", "unknown", "c1", "c2", "plain", "ofPlain", "self")
            model.notes() shouldContain "node 'n10' has no usable structured parent node"
            model.notes() shouldContain "node 'm' is marked structured but is not an action"
        }

        test("a parent in another frame is not used") {
            val model =
                checked(
                    diagram(
                        UmlActivity(id = "a", name = "A"),
                        UmlActivity(id = "b", name = "B"),
                        action("s", structured = true, owner = "a"),
                        action("x", parent = "s", owner = "b"),
                    ),
                )
            model.shape() shouldBe "s[;];|x;"
            model.notes() shouldContain "no usable structured parent node"
        }

        test("an interruptible region only adds a comment") {
            fun render(regions: List<UmlInterruptibleRegion>) =
                BpmnProcessScriptRenderer.render(
                    convert(
                        diagram(
                            UmlActivity(id = "a", name = "A", regions = regions),
                            UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION, regionIds = listOf("a.region.r")),
                        ),
                    ),
                )
            val with = render(listOf(UmlInterruptibleRegion(id = "a.region.r", name = "R")))
            with shouldContain "// UML-0092: interruptible region 'R' (1 node(s)) not exported"
            with.lines().filterNot { it.contains("UML-0092") || it.isBlank() } shouldBe
                render(emptyList()).lines().filterNot { it.isBlank() }
        }

        fun regionDiagram(
            interrupting: List<String>,
            vararg more: KumlElement,
        ) = diagram(
            *(
                listOf<KumlElement>(
                    UmlActivity(
                        id = "a",
                        name = "A",
                        regions = listOf(UmlInterruptibleRegion(id = "a.region.r", name = "R", interruptingEdgeIds = interrupting)),
                    ),
                ) + more
            ).toTypedArray(),
        )

        fun member(
            id: String,
            name: String = id,
        ) = UmlActivityNode(id = id, name = name, kind = UmlActivityNodeKind.ACTION, regionIds = listOf("a.region.r"))

        fun paymentDiagram() =
            regionDiagram(
                listOf("e_b_c_null"),
                member("a"),
                member("b"),
                action("c"),
                edge("a", "b"),
                edge("b", "c"),
            )

        test("an interruptible region names its members and its interrupting edges") {
            val model = checked(paymentDiagram())
            model.shape() shouldBe "a,b,c;a>b,b>c"
            model.notes() shouldContain
                "interruptible region 'R' (2 node(s)) not exported; BPMN cancels only one activity through a boundary " +
                "event with a trigger, and the UML model names no trigger (no accept event action); members: 'a', 'b'"
            model.notes() shouldContain
                "interrupting edge(s) of region 'R' written as plain sequence flows, they cancel nothing: 'b' -> 'c'"
            model.notes() shouldNotContain "not written as a sequence flow"
        }

        test("an interruptible region gives no boundary event, also not after XML") {
            val model = checked(paymentDiagram())
            model.processes
                .single()
                .flowNodes
                .filterIsInstance<BpmnEvent>()
                .filter { it.attachedToRef != null }
                .shouldBeEmpty()
            BpmnConstraintChecker()
                .check(model)
                .filter { it.severity == ViolationSeverity.ERROR }
                .shouldBeEmpty()
            val xml = BpmnXmlExporter().export(model)
            xml shouldNotContain "boundaryEvent"
            val imported = BpmnXmlImporter().import(xml).processes.single()
            imported.flowNodes
                .filterIsInstance<BpmnEvent>()
                .shouldBeEmpty()
            imported.sequenceFlows.size shouldBe 2
        }

        test("interrupting edges without a sequence flow are not called written") {
            val none = checked(regionDiagram(listOf("nope"), member("a"))).notes()
            none shouldContain "interrupting edge(s) of region 'R' not written as a sequence flow: 'nope'"
            none shouldNotContain "written as plain"
            val mixed =
                checked(regionDiagram(listOf("e_a_c_null", "nope"), member("a"), action("c"), edge("a", "c"))).notes()
            mixed shouldContain "they cancel nothing: 'a' -> 'c'; not written as a sequence flow: 'nope'"
        }

        test("a lifted interrupting edge and its duplicate count as written") {
            val notes =
                checked(
                    regionDiagram(
                        listOf("e_a_x_null", "e_a_y_null"),
                        member("a"),
                        action("s", structured = true),
                        action("x", parent = "s"),
                        action("y", parent = "s"),
                        edge("a", "x"),
                        edge("a", "y"),
                    ),
                ).notes()
            notes shouldContain "written once"
            notes shouldContain "they cancel nothing: 'a' -> 'x', 'a' -> 'y'"
            notes shouldNotContain "not written as a sequence flow"
        }

        test("long member and edge lists are cut and hostile names stay in the comment") {
            val targets = (1..10).map { action("t$it") }
            val members = (1..10).map { member(id = "m$it", name = if (it == 1) "x\nval y\u2028 = 1" else "m$it") }
            val edges = (1..10).map { edge("m$it", "t$it") }
            val model = checked(regionDiagram(edges.map { it.id }, *(members + targets + edges).toTypedArray()))
            val notes = model.notes()
            notes shouldContain "(10 node(s))"
            notes shouldContain "members: 'x val y  = 1', 'm2', 'm3', 'm4', 'm5', 'm6', 'm7', 'm8' and 2 more"
            notes shouldContain "'m8' -> 't8' and 2 more"
            notes.lines().size shouldBe 2
        }

        test("more regions than the cap are noted") {
            val regions = (1..40).map { UmlInterruptibleRegion(id = "a.region.r$it", name = "R$it") }
            val notes = convert(diagram(UmlActivity(id = "a", name = "A", regions = regions), action("x"))).notes()
            notes shouldContain "activity 'A' has more than 32 interruptible regions; the further ones are not listed"
            notes shouldContain "region 'R32' (0 node(s))"
            notes shouldNotContain "region 'R33'"
            notes shouldNotContain "members:"
        }

        test("inner lanes that differ from the sub-process are noted and hoisted vals work") {
            val model =
                checked(
                    diagram(
                        UmlActivity(
                            id = "a",
                            name = "A",
                            partitions = listOf(UmlActivityPartition(id = "p", name = "P"), UmlActivityPartition(id = "q", name = "Q")),
                        ),
                        UmlActivityNode(
                            id = "s",
                            name = "s",
                            kind = UmlActivityNodeKind.ACTION,
                            isStructured = true,
                            partitionIds = listOf("p"),
                        ),
                        UmlActivityNode(
                            id = "x",
                            name = "x",
                            kind = UmlActivityNodeKind.ACTION,
                            parentNodeId = "s",
                            partitionIds = listOf("q"),
                        ),
                    ),
                )
            model.collaborations
                .single()
                .participants
                .single()
                .lanes
                .map { it.name } shouldBe listOf("P")
            model.notes() shouldContain "inside a sub-process of another or no lane"
        }

        test("an inner node in a partition of a sub-process without one is noted") {
            val model =
                checked(
                    diagram(
                        UmlActivity(id = "a", name = "A", partitions = listOf(UmlActivityPartition(id = "q", name = "Q"))),
                        action("s", structured = true),
                        UmlActivityNode(
                            id = "x",
                            name = "x",
                            kind = UmlActivityNodeKind.ACTION,
                            parentNodeId = "s",
                            partitionIds = listOf("q"),
                        ),
                    ),
                )
            model.collaborations
                .flatMap { it.participants }
                .flatMap { it.lanes }
                .shouldBeEmpty()
            model.notes() shouldContain "node 'x' is in partition 'Q' but inside a sub-process of another or no lane"
        }

        test("the trace contains the content of sub-processes") {
            val result =
                UmlActivityToBpmnTransformer().transform(
                    source = diagram(action("s", structured = true), action("a", parent = "s"), action("b", parent = "s"), edge("a", "b")),
                    ctx = TransformContext(),
                )
            val ids = (result as TransformResult.Success).trace.links.map { it.sourceElementId }
            ids.size shouldBe 4
        }
    })
