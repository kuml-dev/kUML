package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.isEventAction
import dev.kuml.uml.isSimpleAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isVariableAction
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0080: activity nodes, pins and edges travel through XMI. */
class ActivityNodesXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        class Result(
            val xmi: String,
            val back: KumlDiagram,
            val warnings: List<String>,
        ) {
            val nodes get() = back.elements.filterIsInstance<UmlActivityNode>()
            val edges get() = back.elements.filterIsInstance<UmlActivityEdge>()
        }

        fun roundTrip(model: KumlModel): Result {
            val file = File.createTempFile("kuml-wave40-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(model = model, outputFile = file)
            return Result(file.readText(), XmiImporter().import(file).root as KumlDiagram, exporter.warnings)
        }

        fun importText(text: String): KumlDiagram {
            val file = File.createTempFile("kuml-wave40-in-", ".xmi")
            file.deleteOnExit()
            file.writeText(text)
            return XmiImporter().import(file).root as KumlDiagram
        }

        val activity = UmlActivity(id = "act", name = "Process")

        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            pins: List<UmlPin> = emptyList(),
        ) = UmlActivityNode(id = id, name = id, kind = kind, pins = pins)

        fun edge(
            id: String,
            from: String,
            to: String,
            guard: String? = null,
            obj: Boolean = false,
            fromPin: String? = null,
            toPin: String? = null,
        ) = UmlActivityEdge(
            id = id,
            sourceId = from,
            targetId = to,
            guard = guard,
            isObjectFlow = obj,
            sourcePinId = fromPin,
            targetPinId = toPin,
        )

        test("all nine node kinds round-trip with id, name and kind") {
            val all =
                UmlActivityNodeKind.entries.filter {
                    it != UmlActivityNodeKind.ACTIVITY_PARAMETER &&
                        it != UmlActivityNodeKind.CALL_BEHAVIOR &&
                        !it.isEventAction &&
                        !it.isSimpleAction &&
                        !it.isVariableAction &&
                        !it.isStructuralFeatureAction
                }
            val r = roundTrip(modelOf(activity, *all.map { node("n-${it.name}", it) }.toTypedArray()))
            r.nodes.map { Triple(it.id, it.name, it.kind) } shouldBe all.map { Triple("n-${it.name}", "n-${it.name}", it) }
            for (t in listOf(
                "OpaqueAction",
                "InitialNode",
                "ActivityFinalNode",
                "FlowFinalNode",
                "DecisionNode",
                "MergeNode",
                "ForkNode",
                "JoinNode",
                "CentralBufferNode",
            )) {
                r.xmi shouldContain "uml:$t"
            }
            r.xmi shouldNotContain "UML-0080"
        }

        test("pins with type, multiplicity and flags round-trip; no flags gives no comment") {
            val pins =
                listOf(
                    UmlPin(id = "p1", name = "in1", direction = UmlPinDirection.IN, type = "Int", multiplicity = "0..*"),
                    UmlPin(
                        id = "p2",
                        name = "out1",
                        direction = UmlPinDirection.OUT,
                        type = "Int",
                        effect = ParameterEffectKind.CREATE,
                        isStream = true,
                    ),
                    UmlPin(id = "p3", name = "err", direction = UmlPinDirection.OUT, isException = true),
                    UmlPin(id = "p4", name = "plain", direction = UmlPinDirection.IN),
                )
            val r = roundTrip(modelOf(activity, node("a", UmlActivityNodeKind.ACTION, pins)))
            r.nodes.single().pins shouldBe
                listOf(
                    UmlPin(id = "p1", name = "in1", direction = UmlPinDirection.IN, type = "Int", multiplicity = "0..*"),
                    UmlPin(id = "p4", name = "plain", direction = UmlPinDirection.IN),
                    UmlPin(
                        id = "p2",
                        name = "out1",
                        direction = UmlPinDirection.OUT,
                        type = "Int",
                        effect = ParameterEffectKind.CREATE,
                        isStream = true,
                    ),
                    UmlPin(id = "p3", name = "err", direction = UmlPinDirection.OUT, isException = true),
                )
            r.xmi shouldContain "<inputValue"
            r.xmi shouldContain "<outputValue"
            r.xmi shouldContain "kuml:pin-flags=effect=CREATE;stream"
            r.xmi.split("kuml:pin-flags=").size shouldBe 3
        }

        test("a combined flow with guards, object flow and pin binding round-trips") {
            val a =
                node(
                    "a",
                    UmlActivityNodeKind.ACTION,
                    listOf(UmlPin(id = "a.o", name = "o", direction = UmlPinDirection.OUT, type = "String")),
                )
            val b =
                node(
                    "b",
                    UmlActivityNodeKind.ACTION,
                    listOf(UmlPin(id = "b.i", name = "i", direction = UmlPinDirection.IN, type = "String")),
                )
            val param = UmlParameter(id = "act.x", name = "x", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.IN)
            val act = activity.copy(parameters = listOf(param))
            val pn = UmlActivityNode(id = "px", name = "x", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.x")
            val edges =
                listOf(
                    edge("e1", "init", "a"),
                    edge("e2", "a", "b", obj = true, fromPin = "a.o", toPin = "b.i"),
                    edge("e3", "b", "dec"),
                    edge("e4", "dec", "fin", guard = "x < 3 && \"ok\" & y"),
                    edge("e5", "dec", "fin", guard = ""),
                    edge("e6", "px", "a"),
                )
            val r =
                roundTrip(
                    modelOf(
                        act,
                        pn,
                        node("init", UmlActivityNodeKind.INITIAL),
                        a,
                        b,
                        node("dec", UmlActivityNodeKind.DECISION),
                        node("fin", UmlActivityNodeKind.ACTIVITY_FINAL),
                        *edges.toTypedArray(),
                    ),
                )
            r.edges.map { listOf(it.id, it.sourceId, it.targetId, it.guard, it.isObjectFlow, it.sourcePinId, it.targetPinId) } shouldBe
                listOf(
                    listOf("e1", "init", "a", null, false, null, null),
                    listOf("e2", "a", "b", null, true, "a.o", "b.i"),
                    listOf("e3", "b", "dec", null, false, null, null),
                    listOf("e4", "dec", "fin", "x < 3 && \"ok\" & y", false, null, null),
                    listOf("e5", "dec", "fin", null, false, null, null),
                    listOf("e6", "px", "a", null, false, null, null),
                )
            r.xmi shouldContain "uml:ControlFlow"
            r.xmi shouldContain "uml:ObjectFlow"
            r.xmi shouldNotContain "UML-0080"
            r.warnings.filter { it.contains("does not cover") } shouldBe emptyList()
        }

        test("export: edges with unknown ends or foreign pins are left out with a warning") {
            val a = node("a", UmlActivityNodeKind.ACTION, listOf(UmlPin(id = "a.o", name = "o", direction = UmlPinDirection.OUT)))
            val b = node("b", UmlActivityNodeKind.ACTION)
            val r =
                roundTrip(
                    modelOf(
                        activity,
                        a,
                        b,
                        edge("bad1", "a", "ghost"),
                        edge("bad2", "ghost", "b"),
                        edge("bad3", "b", "a", fromPin = "a.o"),
                        edge("bad4", "a", "b", toPin = "nope"),
                        edge("ok", "a", "b"),
                    ),
                )
            r.edges.map { it.id } shouldBe listOf("ok")
            r.warnings.filter { it.contains("was left out: its") } shouldHaveSize 4
        }

        test("export: pins on a non-action, more than 32 pins and a repeated node id are reported") {
            val pin = UmlPin(id = "p", name = "p", direction = UmlPinDirection.IN)
            val many = (1..(UmlPin.MAX_PER_ACTION + 1)).map { UmlPin(id = "m$it", name = "m$it", direction = UmlPinDirection.IN) }
            val r =
                roundTrip(
                    modelOf(
                        activity,
                        node("fork", UmlActivityNodeKind.FORK, listOf(pin)),
                        node("many", UmlActivityNodeKind.ACTION, many),
                        node("dup", UmlActivityNodeKind.ACTION),
                        node("dup", UmlActivityNodeKind.MERGE),
                    ),
                )
            r.nodes.single { it.id == "many" }.pins shouldHaveSize UmlPin.MAX_PER_ACTION
            r.nodes.map { it.id } shouldBe listOf("fork", "many", "dup")
            r.warnings.any { it.contains("only an action has pins") } shouldBe true
            r.warnings.any { it.contains("more than 32 pins") } shouldBe true
            r.warnings.any { it.contains("repeats an id") } shouldBe true
        }

        test("nodes without an activity are reported as dropped") {
            val r = roundTrip(modelOf(node("a", UmlActivityNodeKind.ACTION)))
            r.warnings.any { it.contains("does not cover") && it.contains("UmlActivityNode") } shouldBe true
        }

        test("an activity without nodes exports as in wave 39") {
            roundTrip(modelOf(activity)).xmi shouldNotContain "uml:OpaqueAction"
        }

        val head =
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<uml:Model xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\" " +
                "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
                "xmlns:uml=\"http://www.eclipse.org/uml2/5.0.0/UML\" xmi:id=\"m\" name=\"m\">"

        fun foreign(body: String) =
            importText("$head<packagedElement xsi:type=\"uml:Activity\" xmi:id=\"act\" name=\"A\">$body</packagedElement></uml:Model>")

        test("import: a dangling edge, an edge without source, a pin without name and duplicate ids are survived") {
            val back =
                foreign(
                    "<ownedNode xsi:type=\"uml:OpaqueAction\" xmi:id=\"n1\" name=\"Same\" outgoing=\"e3\">" +
                        "<inputValue xsi:type=\"uml:InputPin\" xmi:id=\"pp\" incoming=\"e3\"/></ownedNode>" +
                        "<ownedNode xsi:type=\"uml:OpaqueAction\" xmi:id=\"n1\" name=\"Same\"/>" +
                        "<ownedNode xsi:type=\"uml:MergeNode\" name=\"Same\"/><ownedNode xsi:type=\"uml:MergeNode\" name=\"Same\"/>" +
                        "<edge xsi:type=\"uml:ControlFlow\" xmi:id=\"e1\" target=\"missing\"/>" +
                        "<edge xsi:type=\"uml:ControlFlow\" xmi:id=\"e2\"/>" +
                        "<edge xsi:type=\"uml:ControlFlow\" xmi:id=\"e3\"/>",
                )
            val nodes = back.elements.filterIsInstance<UmlActivityNode>()
            nodes shouldHaveSize 4
            nodes.map { it.id }.toSet() shouldHaveSize 4
            back.elements.filterIsInstance<UmlActivityEdge>().map { it.id } shouldBe listOf("e3")
        }

        test("import: an unknown node kind is skipped and the rest stays; a bad flag comment is ignored") {
            val back =
                foreign(
                    "<ownedNode xsi:type=\"uml:ConditionalNode\" xmi:id=\"r\" name=\"R\"/>" +
                        "<ownedNode xsi:type=\"uml:OpaqueAction\" xmi:id=\"n\" name=\"N\">" +
                        "<outputValue xsi:type=\"uml:OutputPin\" xmi:id=\"o\" name=\"o\">" +
                        "<ownedComment xmi:id=\"c\" body=\"kuml:pin-flags=effect=BOGUS;weird\"/></outputValue></ownedNode>" +
                        "<ownedNode xsi:type=\"uml:DataStoreNode\" xmi:id=\"d\" name=\"D\"/>",
                )
            val nodes = back.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.id to it.kind } shouldBe listOf("n" to UmlActivityNodeKind.ACTION, "d" to UmlActivityNodeKind.DATA_STORE)
            nodes
                .first()
                .pins
                .single()
                .effect shouldBe null
        }

        test("import: nodes and long names are capped") {
            val many = (1..(UmlActivity.MAX_NODES + 5)).joinToString("") { "<ownedNode xsi:type=\"uml:MergeNode\" xmi:id=\"m$it\"/>" }
            val back = foreign(many + "<ownedNode xsi:type=\"uml:MergeNode\" xmi:id=\"x\" name=\"${"n".repeat(5000)}\"/>")
            back.elements.filterIsInstance<UmlActivityNode>() shouldHaveSize UmlActivity.MAX_NODES
        }

        test("import: a long guard is shortened") {
            val back =
                foreign(
                    "<ownedNode xsi:type=\"uml:MergeNode\" xmi:id=\"a\" outgoing=\"e\"/>" +
                        "<ownedNode xsi:type=\"uml:MergeNode\" xmi:id=\"b\" incoming=\"e\"/>" +
                        "<edge xsi:type=\"uml:ControlFlow\" xmi:id=\"e\">" +
                        "<guard xsi:type=\"uml:OpaqueExpression\" xmi:id=\"g\">" +
                        "<body>${"g".repeat(5000)}</body></guard></edge>",
                )
            back.elements
                .filterIsInstance<UmlActivityEdge>()
                .single()
                .guard!!
                .length shouldBe 200
        }

        // ── UML-0083: call behavior action ──────────────────────────────────────

        fun call(
            id: String,
            calls: String?,
            owner: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = calls, ownerActivityId = owner)

        test("a call behavior action exports as CallBehaviorAction with behavior and imports with the called ID") {
            val callee = UmlActivity(id = "callee", name = "Callee")
            val caller = UmlActivity(id = "caller", name = "Caller")
            // The call comes before the called activity in the element order: the behavior is set in a second pass.
            val r =
                roundTrip(
                    modelOf(
                        caller,
                        callee,
                        call("c", "callee", owner = "caller"),
                        node("n", UmlActivityNodeKind.ACTION, emptyList()).copy(ownerActivityId = "callee"),
                    ),
                )
            r.xmi shouldContain "uml:CallBehaviorAction"
            r.xmi shouldContain "behavior=\"callee\""
            val back = r.nodes.single { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR }
            back.calledActivityId shouldBe "callee"
            back.name shouldBe "c"
            r.back.elements
                .filterIsInstance<UmlActivity>()
                .map { it.id } shouldBe listOf("caller", "callee")
            r.warnings.none { it.contains("Call behavior") } shouldBe true
        }

        test("a call to an activity listed before it, and a recursive call, round-trip") {
            val a = UmlActivity(id = "a", name = "A")
            val b = UmlActivity(id = "b", name = "B")
            val r =
                roundTrip(modelOf(a, b, call("c1", "b", owner = "a"), call("c2", "b", owner = "b"), call("c3", "a", owner = "a")))
            r.nodes.associate { it.id to it.calledActivityId } shouldBe mapOf("c1" to "b", "c2" to "b", "c3" to "a")
        }

        test("a call behavior action naming no exported activity warns and imports as action") {
            val r = roundTrip(modelOf(activity, call("c", "gone")))
            r.warnings.any { it.contains("names no exported activity") } shouldBe true
            r.nodes.single().kind shouldBe UmlActivityNodeKind.ACTION
            roundTrip(modelOf(activity, call("c2", null))).warnings.any { it.contains("names no activity") } shouldBe true
        }

        test("import: a call behavior action without behavior, and one that calls a state machine, become actions") {
            val back =
                importText(
                    "$head<packagedElement xsi:type=\"uml:StateMachine\" xmi:id=\"sm\" name=\"SM\"/>" +
                        "<packagedElement xsi:type=\"uml:Activity\" xmi:id=\"act\" name=\"A\">" +
                        "<ownedNode xsi:type=\"uml:CallBehaviorAction\" xmi:id=\"c1\" name=\"NoBehavior\"/>" +
                        "<ownedNode xsi:type=\"uml:CallBehaviorAction\" xmi:id=\"c2\" name=\"ToMachine\" behavior=\"sm\"/>" +
                        "<ownedNode xsi:type=\"uml:CallBehaviorAction\" xmi:id=\"c3\" name=\"ToActivity\" behavior=\"act\"/>" +
                        "</packagedElement></uml:Model>",
                )
            val nodes = back.elements.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes.getValue("NoBehavior").kind shouldBe UmlActivityNodeKind.ACTION
            nodes.getValue("ToMachine").kind shouldBe UmlActivityNodeKind.ACTION
            nodes.getValue("ToActivity").kind shouldBe UmlActivityNodeKind.CALL_BEHAVIOR
            nodes.getValue("ToActivity").calledActivityId shouldBe "act"
        }

        test("import: a hostile, very long node name and ID are shortened and do not fail") {
            val big = "x".repeat(20000)
            val back =
                foreign("<ownedNode xsi:type=\"uml:CallBehaviorAction\" xmi:id=\"$big\" name=\"$big\" behavior=\"act\"/>")
            val n = back.elements.filterIsInstance<UmlActivityNode>().single()
            (n.name.length <= 1000) shouldBe true
            n.kind shouldBe UmlActivityNodeKind.CALL_BEHAVIOR
        }

        // ── UML-0089: pins on the call behavior action (argument / result) ──────

        val callPins =
            listOf(
                UmlPin(id = "cp1", name = "order", direction = UmlPinDirection.IN, type = "Order", multiplicity = "0..*"),
                UmlPin(id = "cp2", name = "extra", direction = UmlPinDirection.IN, effect = ParameterEffectKind.READ),
                UmlPin(id = "cp3", name = "score", direction = UmlPinDirection.OUT, type = "Int", isStream = true),
                UmlPin(id = "cp4", name = "err", direction = UmlPinDirection.OUT, isException = true),
            )

        test("UML-0089: pins of a call behavior action export as argument and result and round-trip") {
            val callee = UmlActivity(id = "callee", name = "Callee")
            val withPins = call("c", "callee").copy(pins = callPins)
            val r = roundTrip(modelOf(callee, withPins))
            r.xmi shouldContain "<argument"
            r.xmi shouldContain "<result"
            r.xmi shouldNotContain "inputValue"
            r.xmi shouldNotContain "outputValue"
            r.warnings.none { it.contains("left out") } shouldBe true
            val back = r.nodes.single { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR }
            back.calledActivityId shouldBe "callee"
            back.pins shouldBe callPins
        }

        test("UML-0089: an edge bound to a pin of a call behavior action survives the round trip") {
            val callee = UmlActivity(id = "callee", name = "Callee")
            val withPins = call("c", "callee").copy(pins = callPins)
            val src = node("s", UmlActivityNodeKind.ACTION)
            val r = roundTrip(modelOf(callee, src, withPins, edge("e", "s", "c", toPin = "cp1")))
            r.edges.single().targetPinId shouldBe "cp1"
        }

        test("UML-0089: a call without pins exports exactly as before (no argument, no result)") {
            val r = roundTrip(modelOf(UmlActivity(id = "callee", name = "Callee"), call("c", "callee")))
            r.xmi shouldNotContain "<argument"
            r.xmi shouldNotContain "<result"
        }

        test("UML-0089: import reads argument and result of a call without activity behavior; it becomes an action with pins") {
            val back =
                importText(
                    "$head<packagedElement xsi:type=\"uml:Activity\" xmi:id=\"act\" name=\"A\">" +
                        "<ownedNode xsi:type=\"uml:CallBehaviorAction\" xmi:id=\"c1\" name=\"NoBehavior\">" +
                        "<argument xsi:type=\"uml:InputPin\" xmi:id=\"i1\" name=\"x\"/>" +
                        "<result xsi:type=\"uml:OutputPin\" xmi:id=\"o1\" name=\"y\"/>" +
                        "</ownedNode></packagedElement></uml:Model>",
                )
            val n = back.elements.filterIsInstance<UmlActivityNode>().single()
            n.kind shouldBe UmlActivityNodeKind.ACTION
            n.pins.map { it.id to it.direction } shouldBe listOf("i1" to UmlPinDirection.IN, "o1" to UmlPinDirection.OUT)
        }

        test("UML-0089: hostile pins on a call behavior action are capped and do not fail") {
            val many = (0 until 40).map { UmlPin(id = "p$it", name = "n".repeat(3000) + it, direction = UmlPinDirection.IN) }
            val dup =
                listOf(
                    UmlPin(id = "d", name = "a", direction = UmlPinDirection.IN),
                    UmlPin(id = "d", name = "b", direction = UmlPinDirection.IN),
                )
            val r = roundTrip(modelOf(UmlActivity(id = "callee", name = "Callee"), call("c", "callee").copy(pins = many + dup)))
            (
                r.nodes
                    .single { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR }
                    .pins.size <= UmlPin.MAX_PER_ACTION
            ) shouldBe true
            r.warnings.any { it.contains("more than") } shouldBe true
        }
    })
