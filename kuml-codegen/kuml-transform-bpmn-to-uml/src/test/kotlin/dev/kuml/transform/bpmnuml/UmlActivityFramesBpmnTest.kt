package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.io.bpmn.BpmnXmlExporter
import dev.kuml.io.bpmn.BpmnXmlImporter
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0088: one BPMN process per top-level activity frame, parameters as ioSpecification, and the way back. */
class UmlActivityFramesBpmnTest :
    FunSpec({
        fun param(
            frame: String,
            name: String,
            direction: ParameterDirection = ParameterDirection.IN,
            multiplicity: Multiplicity = Multiplicity(),
        ) = UmlParameter(
            id = "$frame.$name",
            name = name,
            type = UmlTypeRef(name = "T"),
            direction = direction,
            multiplicity = multiplicity,
        )

        fun paramNode(
            frame: String,
            name: String,
            role: UmlParameterNodeRole? = null,
            id: String = "pn_${frame}_${name}_${role ?: "x"}",
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = "$frame.$name",
            parameterRole = role,
        )

        fun action(
            id: String,
            name: String = id,
            owner: String? = null,
        ) = UmlActivityNode(id = id, name = name, kind = UmlActivityNodeKind.ACTION, ownerActivityId = owner)

        fun flow(
            from: String,
            to: String,
            object_: Boolean = false,
        ) = UmlActivityEdge(id = "e_${from}_$to", sourceId = from, targetId = to, isObjectFlow = object_)

        fun diagram(
            vararg elements: KumlElement,
            name: String = "D",
        ) = KumlDiagram(name = name, type = DiagramType.ACTIVITY, elements = elements.toList())

        fun evaluateBpmn(script: String): BpmnModel {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Bpmn).model
        }

        fun evaluateUml(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        val twoFrames =
            diagram(
                UmlActivity(id = "a", name = "Order", parameters = listOf(param("a", "order"))),
                UmlActivity(id = "b", name = "Ship", parameters = listOf(param("b", "parcel", ParameterDirection.OUT))),
                paramNode("a", "order"),
                paramNode("b", "parcel"),
                action("pack", "Pack", owner = "a"),
                action("send", "Send", owner = "b"),
                flow("pn_a_order_x", "pack", object_ = true),
                flow("send", "pn_b_parcel_x", object_ = true),
            )

        test("two top-level frames give two processes in a collaboration without message flows") {
            val model = UmlActivityToBpmnMapper.mapModel(twoFrames)!!
            model.processes.map { it.name } shouldBe listOf("Order", "Ship")
            model.processes
                .map { it.id }
                .distinct()
                .size shouldBe 2
            val collab = model.collaborations.single()
            collab.messageFlows shouldBe emptyList()
            collab.participants.map { it.processRef } shouldBe model.processes.map { it.id }
            model.processes[0]
                .ioSpecification!!
                .dataInputs
                .map { it.name } shouldBe listOf("order")
            model.processes[1]
                .ioSpecification!!
                .dataOutputs
                .map { it.name } shouldBe listOf("parcel")
            model.processes[0].flowNodes.map { it.name } shouldBe listOf("Pack")
            model.processes[1].flowNodes.map { it.name } shouldBe listOf("Send")
            model.processes[0].dataAssociations.size shouldBe 1
            model.processes[1].dataAssociations.size shouldBe 1
        }

        test("the script of two frames evaluates to the same structure") {
            val model = UmlActivityToBpmnMapper.mapModel(twoFrames)!!
            val evaluated = evaluateBpmn(BpmnProcessScriptRenderer.render(model))
            evaluated.processes.map { it.name } shouldBe listOf("Order", "Ship")
            evaluated.processes.map { p ->
                p.ioSpecification
                    ?.dataInputs
                    ?.map { it.name }
                    .orEmpty()
            } shouldBe
                listOf(listOf("order"), emptyList())
            evaluated.processes.map { p ->
                p.ioSpecification
                    ?.dataOutputs
                    ?.map { it.name }
                    .orEmpty()
            } shouldBe
                listOf(emptyList(), listOf("parcel"))
            evaluated.processes.map { it.dataAssociations.size } shouldBe listOf(1, 1)
            evaluated.collaborations
                .single()
                .participants
                .map { it.processRef } shouldBe evaluated.processes.map { it.id }
            evaluated.diagrams.size shouldBe 2
        }

        test("one top-level frame keeps the old process id and has no collaboration") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        UmlActivity(id = "a", name = "Order", parameters = listOf(param("a", "order"))),
                        paramNode("a", "order"),
                        action("pack", "Pack"),
                        flow("pn_a_order_x", "pack", object_ = true),
                    ),
                )!!
            model.collaborations shouldBe emptyList()
            model.processes.single().id shouldBe "D"
            model.processes.single().name shouldBe "D"
        }

        test("a nested frame belongs to the process of its top-level frame") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        UmlActivity(id = "a", name = "Outer"),
                        UmlActivity(id = "in", name = "Inner", ownerActivityId = "a", parameters = listOf(param("in", "p"))),
                        UmlActivity(id = "b", name = "Other"),
                        paramNode("in", "p"),
                        action("x", "X", owner = "in"),
                        action("y", "Y", owner = "b"),
                        flow("pn_in_p_x", "x", object_ = true),
                    ),
                )!!
            model.processes.size shouldBe 2
            model.processes[0].flowNodes.map { it.name } shouldBe listOf("X")
            model.processes[0]
                .ioSpecification!!
                .dataInputs
                .map { it.name } shouldBe listOf("p")
            model.processes[1].flowNodes.map { it.name } shouldBe listOf("Y")
            model.processes.flatMap { it.flowNodes }.none { it is dev.kuml.bpmn.model.BpmnSubProcess } shouldBe true
        }

        test("a cycle in the owner chain falls back to the first frame and terminates") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        UmlActivity(id = "a", name = "A"),
                        UmlActivity(id = "c1", name = "C1", ownerActivityId = "c2"),
                        UmlActivity(id = "c2", name = "C2", ownerActivityId = "c1"),
                        action("x", "X", owner = "c1"),
                    ),
                )!!
            model.processes
                .single()
                .flowNodes
                .map { it.name } shouldBe listOf("X")
        }

        test("a flow across two frames is dropped, noted in metadata and written as a comment") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        UmlActivity(id = "a", name = "A"),
                        UmlActivity(id = "b", name = "B"),
                        action("x", "Ex\nit */ println(1)", owner = "a"),
                        action("y", "Y", owner = "b"),
                        flow("x", "y"),
                    ),
                )!!
            model.processes.flatMap { it.sequenceFlows } shouldBe emptyList()
            val note = model.processes[0].metadata[UmlActivityToBpmnMapper.META_DROPPED_CROSS_FRAME_FLOWS] as KumlMetaValue.Text
            note.value shouldBe "Ex it */ println(1) -> Y"
            val script = BpmnProcessScriptRenderer.render(model)
            script.lines().none { it.trim().startsWith("it */") } shouldBe true
            script shouldContain "UML-0088: flow Ex it */ println(1) -> Y not exported"
            evaluateBpmn(script).processes.size shouldBe 2
        }

        test("frames with the same name get distinct process ids") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(UmlActivity(id = "a b", name = "Same"), UmlActivity(id = "a_b", name = "Same")),
                )!!
            model.processes
                .map { it.id }
                .distinct()
                .size shouldBe 2
            model.collaborations
                .single()
                .participants
                .map { it.id }
                .distinct()
                .size shouldBe 2
        }

        test("INOUT with two nodes gives one data input and one data output and two associations") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        UmlActivity(id = "a", name = "A", parameters = listOf(param("a", "x", ParameterDirection.INOUT))),
                        paramNode("a", "x", UmlParameterNodeRole.INPUT, "in"),
                        paramNode("a", "x", UmlParameterNodeRole.OUTPUT, "out"),
                        action("w", "Work"),
                        flow("in", "w", object_ = true),
                        flow("w", "out", object_ = true),
                    ),
                )!!
            val io = model.processes.single().ioSpecification!!
            io.dataInputs.map { it.name } shouldBe listOf("x")
            io.dataOutputs.map { it.name } shouldBe listOf("x")
            model.processes
                .single()
                .dataAssociations
                .size shouldBe 2
        }

        test("more than the parameter cap are cut and their flows are noted") {
            val params = (1..40).map { param("a", "p$it") }
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        *(
                            listOf<KumlElement>(UmlActivity(id = "a", name = "A", parameters = params)) +
                                (1..40).map { paramNode("a", "p$it") } +
                                action("w", "Work") +
                                flow("pn_a_p40_x", "w", object_ = true)
                        ).toTypedArray(),
                    ),
                )!!
            val process = model.processes.single()
            process.ioSpecification!!.dataInputs.size shouldBe UmlActivity.MAX_PARAMETERS
            process.dataAssociations shouldBe emptyList()
            (process.metadata[UmlActivityToBpmnMapper.META_DROPPED_PARAMETER_FLOWS] as KumlMetaValue.Text).value shouldBe "p40 -> Work"
        }

        test("hostile frame and parameter names stay inside string literals and comments") {
            val evil = "A\"\n\${x} */ // y"
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        UmlActivity(id = "a", name = evil, parameters = listOf(param("a", evil))),
                        UmlActivity(id = "b", name = evil),
                        paramNode("a", evil),
                    ),
                )!!
            val script = BpmnProcessScriptRenderer.render(model)
            val evaluated = evaluateBpmn(script)
            evaluated.processes[0].name shouldBe evil
            evaluated.processes[0]
                .ioSpecification!!
                .dataInputs
                .single()
                .name shouldBe evil
        }

        test("a diagram without frames maps to one process as before") {
            val d = diagram(UmlActivityNode(id = "i", name = "Go", kind = UmlActivityNodeKind.INITIAL), action("w", "Work"), flow("i", "w"))
            val model = UmlActivityToBpmnMapper.mapModel(d)!!
            model.processes shouldBe listOf(UmlActivityToBpmnMapper.map(d)!!)
            model.collaborations shouldBe emptyList()
        }

        test("round trip: frame with parameters through script, XML and back to an activity script") {
            val d =
                diagram(
                    UmlActivity(
                        id = "a",
                        name = "Order",
                        parameters =
                            listOf(
                                param("a", "order"),
                                param("a", "receipts", ParameterDirection.OUT, Multiplicity(lower = 0, upper = null)),
                                param("a", "note", ParameterDirection.INOUT),
                            ),
                    ),
                    paramNode("a", "order"),
                    paramNode("a", "receipts"),
                    paramNode("a", "note", UmlParameterNodeRole.INPUT, "n_in"),
                    paramNode("a", "note", UmlParameterNodeRole.OUTPUT, "n_out"),
                    action("w", "Work"),
                    flow("pn_a_order_x", "w", object_ = true),
                    flow("w", "pn_a_receipts_x", object_ = true),
                    flow("n_in", "w", object_ = true),
                    flow("w", "n_out", object_ = true),
                )
            val model = UmlActivityToBpmnMapper.mapModel(d)!!
            val evaluated = evaluateBpmn(BpmnProcessScriptRenderer.render(model))
            val xml = BpmnXmlExporter().export(evaluated)
            val imported = BpmnXmlImporter().import(xml)
            val process = imported.processes.single()
            process.ioSpecification!!.dataInputs.map { it.name } shouldContainExactlyInAnyOrder listOf("order", "note")
            process.dataAssociations.size shouldBe 4

            val uml = BpmnToUmlActivityMapper.map(process)
            val frame = uml.activities.single()
            frame.parameters.map { it.name to it.direction } shouldContainExactlyInAnyOrder
                listOf(
                    "order" to ParameterDirection.IN,
                    "note" to ParameterDirection.INOUT,
                    "receipts" to ParameterDirection.OUT,
                )
            frame.parameters
                .single { it.name == "receipts" }
                .multiplicity shouldBe Multiplicity(lower = 0, upper = null)
            uml.nodes.filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER }.size shouldBe 4
            uml.edges.count { it.isObjectFlow } shouldBe 4

            val back = evaluateUml(UmlActivityScriptRenderer.render(uml))
            back.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .parameters
                .map { it.name } shouldContainExactlyInAnyOrder listOf("order", "note", "receipts")
            back.elements
                .filterIsInstance<UmlActivityNode>()
                .single { it.kind == UmlActivityNodeKind.ACTION }
                .name shouldBe "Work"
            back.elements.filterIsInstance<UmlActivityEdge>().count { it.isObjectFlow } shouldBe 4
        }

        test("round trip of two frames: each pool maps back to one frame") {
            val model = UmlActivityToBpmnMapper.mapModel(twoFrames)!!
            val imported = BpmnXmlImporter().import(BpmnXmlExporter().export(evaluateBpmn(BpmnProcessScriptRenderer.render(model))))
            imported.processes.size shouldBe 2
            val frames = imported.processes.map { BpmnToUmlActivityMapper.map(it).activities.single() }
            frames.map { f -> f.parameters.map { it.name to it.direction } } shouldBe
                listOf(
                    listOf("order" to ParameterDirection.IN),
                    listOf("parcel" to ParameterDirection.OUT),
                )
        }

        test("return path: a process without data stays frame-less and its script is unchanged") {
            val process =
                dev.kuml.bpmn.model.BpmnProcess(
                    id = "p",
                    name = "P",
                    flowNodes = listOf(BpmnTask(id = "t", name = "T")),
                )
            val uml = BpmnToUmlActivityMapper.map(process)
            uml.activities shouldBe emptyList()
            UmlActivityScriptRenderer.render(uml) shouldNotContain "activity(name"
        }

        test("return path: foreign data objects get a direction from their associations") {
            val process =
                dev.kuml.bpmn.model.BpmnProcess(
                    id = "p",
                    name = "P",
                    flowNodes = listOf(BpmnTask(id = "t", name = "T")),
                    dataObjects =
                        listOf(
                            dev.kuml.bpmn.model
                                .BpmnDataObject(id = "d1", name = "in"),
                            dev.kuml.bpmn.model
                                .BpmnDataObject(id = "d2", name = "out"),
                            dev.kuml.bpmn.model
                                .BpmnDataObject(id = "d3", name = null),
                        ),
                    dataAssociations =
                        listOf(
                            dev.kuml.bpmn.model
                                .DataAssociation(id = "a1", sourceRef = "d1", targetRef = "t"),
                            dev.kuml.bpmn.model
                                .DataAssociation(id = "a2", sourceRef = "t", targetRef = "d2"),
                        ),
                )
            val uml = BpmnToUmlActivityMapper.map(process)
            uml.activities
                .single()
                .parameters
                .map { it.name to it.direction } shouldBe
                listOf("in" to ParameterDirection.IN, "out" to ParameterDirection.OUT, "data" to ParameterDirection.IN)
            uml.edges.count { it.isObjectFlow } shouldBe 2
            evaluateUml(UmlActivityScriptRenderer.render(uml))
        }
    })
