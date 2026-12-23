package dev.kuml.uml

import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0076: the activity with parameters, JSON compatibility, labels and the checks `KUML-UML-E039` to `E043`. */
class ActivityParameterTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }

        fun param(
            name: String,
            direction: ParameterDirection = ParameterDirection.IN,
            stream: Boolean = false,
            exception: Boolean = false,
        ) = UmlParameter(
            id = "act.$name",
            name = name,
            type = UmlTypeRef(name = "Order"),
            direction = direction,
            isStream = stream,
            isException = exception,
        )

        fun node(
            name: String,
            parameterId: String? = "act.$name",
        ) = UmlActivityNode(id = name, name = name, kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = parameterId)

        fun edge(
            from: String,
            to: String,
        ) = UmlActivityEdge(id = "$from-$to", sourceId = from, targetId = to, isObjectFlow = true)

        val action = UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION)

        fun codes(vararg elements: dev.kuml.core.model.KumlElement) = ActivityParameterChecks.check(elements.toList()).map { it.code }

        fun errorCodes(vararg elements: dev.kuml.core.model.KumlElement) =
            ActivityParameterChecks.check(elements.toList()).filter { it.isError }.map { it.code }

        test("the new kinds are appended, so existing ordinals do not move") {
            // Wave 79 appended SEND_SIGNAL, ACCEPT_EVENT and ACCEPT_TIME_EVENT after CALL_BEHAVIOR.
            // Wave D1 appended DATA_STORE after ACCEPT_TIME_EVENT; wave D3 appended six simple actions after DATA_STORE.
            UmlActivityNodeKind.DATA_STORE.ordinal shouldBe 14
            // Wave D4 appended four variable actions after BROADCAST_SIGNAL.
            UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal shouldBe 20
            UmlActivityNodeKind.CLEAR_VARIABLE.ordinal shouldBe 24
            // Wave D5 appended four structural feature actions after CLEAR_VARIABLE.
            UmlActivityNodeKind.entries.last() shouldBe UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE
            UmlActivityNodeKind.ACCEPT_TIME_EVENT.ordinal shouldBe 13
            UmlActivityNodeKind.CALL_BEHAVIOR.ordinal shouldBe 10
            UmlActivityNodeKind.ACTIVITY_PARAMETER.ordinal shouldBe 9
            UmlActivityNodeKind.OBJECT.ordinal shouldBe 8
        }

        test("an activity round-trips as UmlElement and as package member") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "Process",
                    parameters = listOf(param("o", stream = true), param("r", ParameterDirection.OUT)),
                )
            val n = node("o")
            for (element in listOf<dev.kuml.core.model.KumlElement>(activity, n)) {
                json.decodeFromString<dev.kuml.core.model.KumlElement>(json.encodeToString(element)) shouldBe element
            }
            val pkg = UmlPackage(id = "p", name = "p", members = listOf(activity))
            json.decodeFromString<dev.kuml.core.model.KumlElement>(json.encodeToString<dev.kuml.core.model.KumlElement>(pkg)) shouldBe pkg
        }

        test("old JSON without the new fields loads and a plain node writes none of them") {
            val old = """{"id":"a","name":"a","kind":"ACTION"}"""
            val loaded = Json.decodeFromString<UmlActivityNode>(old)
            loaded.parameterId shouldBe null
            val plain = Json.encodeToString(UmlActivityNode.serializer(), loaded)
            plain shouldNotContain "parameterId"
            Json.encodeToString(UmlActivityNode.serializer(), action) shouldBe plain
            val bare = Json.encodeToString(UmlActivity.serializer(), UmlActivity(id = "x", name = "x"))
            bare shouldNotContain "parameters"
        }

        test("the parameter label shows type, effect and stream, and is shortened") {
            param("o", stream = true).copy(effect = ParameterEffectKind.READ).activityLabelText() shouldBe "o : Order {read, stream}"
            param("o").activityLabelText() shouldBe "o : Order"
            val long = param("x".repeat(100))
            long.displayLabel().length shouldBe UmlPin.MAX_LABEL_CHARS
            long.displayLabel().endsWith("…") shouldBe true
            // pin labels keep their format
            UmlPin(id = "i", name = "n", direction = UmlPinDirection.IN, type = "T", multiplicity = "0..*").labelText() shouldBe
                "n : T [0..*]"
        }

        test("a valid activity has no findings; an empty model has none") {
            val activity = UmlActivity(id = "act", name = "P", parameters = listOf(param("o"), param("r", ParameterDirection.OUT)))
            ActivityParameterChecks
                .check(listOf(activity, node("o"), node("r"), action, edge("o", "a"), edge("a", "r")))
                .shouldBeEmpty()
            ActivityParameterChecks.check(emptyList()).shouldBeEmpty()
        }

        test("E039 node without parameter ID, unknown parameter, no activity at all") {
            val activity = UmlActivity(id = "act", name = "P", parameters = listOf(param("o")))
            codes(activity, node("o", parameterId = null)) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_UNKNOWN)
            codes(activity, node("o", parameterId = "act.nope")) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_UNKNOWN)
            codes(node("o")) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_UNKNOWN)
        }

        test("E040 IN with incoming edge, OUT and RETURN with outgoing edge; INOUT allows both") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "P",
                    parameters =
                        listOf(
                            param("i"),
                            param("o", ParameterDirection.OUT),
                            param("r", ParameterDirection.RETURN),
                            param("io", ParameterDirection.INOUT),
                        ),
                )
            val nodes = listOf(node("i"), node("o"), node("r"), node("io"))
            val wrong = listOf(edge("a", "i"), edge("o", "a"), edge("r", "a"))
            ActivityParameterChecks
                .check(listOf(activity, action) + nodes + wrong)
                .filter { it.isError }
                .map { it.code } shouldBe List(3) { ActivityParameterChecks.PARAMETER_FLOW_DIRECTION }
            ActivityParameterChecks
                .check(listOf(activity, action) + nodes + listOf(edge("a", "io"), edge("io", "a"), edge("i", "a"), edge("a", "o")))
                .filter { it.isError }
                .shouldBeEmpty()
        }

        test("E041 too many activities, E042 stream and exception, E043 duplicate parameter node") {
            val one = UmlActivity(id = "act", name = "P", parameters = listOf(param("o")))
            codes(one, UmlActivity(id = "act2", name = "Q")) shouldBe emptyList()
            val many = List(UmlActivity.MAX_PER_DIAGRAM + 1) { UmlActivity(id = "x$it", name = "X$it") }
            codes(*many.toTypedArray()) shouldBe listOf(ActivityParameterChecks.ACTIVITY_LIMIT)
            val both = UmlActivity(id = "act", name = "P", parameters = listOf(param("o", stream = true, exception = true)))
            codes(both) shouldBe listOf(ActivityParameterChecks.PARAMETER_STREAM_AND_EXCEPTION)
            codes(one, node("o"), node("o").copy(id = "o2")) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_DUPLICATE)
        }

        test("a pin ID on an edge at a parameter node is reported by the pin checks (E037)") {
            val activity = UmlActivity(id = "act", name = "P", parameters = listOf(param("o")))
            val pinned = edge("o", "a").copy(sourcePinId = "o.x")
            ActivityPinChecks.check(listOf(activity, node("o"), action, pinned)).map { it.code } shouldBe
                listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN)
        }

        test("long IDs in messages are shortened") {
            val longId = "n".repeat(300)
            val message = ActivityParameterChecks.check(listOf(node(longId, parameterId = null))).single().message
            message shouldContain "n".repeat(80)
            message shouldNotContain "n".repeat(81)
        }

        test("UML-0078: parameterRole null is not serialised, old JSON stays byte-identical") {
            val legacy = UmlActivityNode(id = "n", name = "n", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.n")
            json.encodeToString(UmlActivityNode.serializer(), legacy) shouldNotContain "parameterRole"
            val withRole = legacy.copy(parameterRole = UmlParameterNodeRole.OUTPUT)
            val text = json.encodeToString(UmlActivityNode.serializer(), withRole)
            text shouldContain "parameterRole"
            json.decodeFromString(UmlActivityNode.serializer(), text) shouldBe withRole
        }

        test("UML-0078: effectiveParameterRole for 4 directions x 3 role values") {
            val expectedDerived =
                mapOf(
                    ParameterDirection.IN to UmlParameterNodeRole.INPUT,
                    ParameterDirection.INOUT to UmlParameterNodeRole.INPUT,
                    ParameterDirection.OUT to UmlParameterNodeRole.OUTPUT,
                    ParameterDirection.RETURN to UmlParameterNodeRole.OUTPUT,
                )
            for ((direction, derived) in expectedDerived) {
                val p = param("x", direction)
                node("x").effectiveParameterRole(p) shouldBe derived
                node("x").copy(parameterRole = UmlParameterNodeRole.INPUT).effectiveParameterRole(p) shouldBe UmlParameterNodeRole.INPUT
                node("x").copy(parameterRole = UmlParameterNodeRole.OUTPUT).effectiveParameterRole(p) shouldBe UmlParameterNodeRole.OUTPUT
            }
            node("x").effectiveParameterRole(null) shouldBe UmlParameterNodeRole.INPUT
        }

        test("UML-0078: E043 is per parameter and role; a legacy INOUT node plus an OUTPUT node is valid") {
            val activity = UmlActivity(id = "act", name = "P", parameters = listOf(param("io", ParameterDirection.INOUT)))
            val legacy = node("io")
            val input = node("io").copy(id = "in", parameterRole = UmlParameterNodeRole.INPUT)
            val output = node("io").copy(id = "out", parameterRole = UmlParameterNodeRole.OUTPUT)
            codes(activity, input, output).shouldBeEmpty()
            codes(activity, legacy, output).shouldBeEmpty()
            codes(activity, legacy, input) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_DUPLICATE)
            codes(activity, input, input.copy(id = "in2")) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_DUPLICATE)
            codes(activity, input, output, output.copy(id = "out2")) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_DUPLICATE)
        }

        test("UML-0078: E040 follows the explicit role; a legacy INOUT node keeps both directions") {
            val activity = UmlActivity(id = "act", name = "P", parameters = listOf(param("io", ParameterDirection.INOUT)))
            val input = node("io").copy(id = "in", parameterRole = UmlParameterNodeRole.INPUT)
            val output = node("io").copy(id = "out", parameterRole = UmlParameterNodeRole.OUTPUT)
            codes(activity, action, input, output, edge("in", "a"), edge("a", "out")).shouldBeEmpty()
            codes(activity, action, input, output, edge("a", "in")) shouldBe listOf(ActivityParameterChecks.PARAMETER_FLOW_DIRECTION)
            codes(activity, action, input, output, edge("out", "a")) shouldBe listOf(ActivityParameterChecks.PARAMETER_FLOW_DIRECTION)
            errorCodes(activity, action, node("io"), edge("a", "io"), edge("io", "a")).shouldBeEmpty()
        }

        test("UML-0078: E048 role contradicts the parameter direction, E049 role on a non-parameter node") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "P",
                    parameters = listOf(param("i"), param("o", ParameterDirection.OUT), param("io", ParameterDirection.INOUT)),
                )
            val mismatch = ActivityParameterChecks.PARAMETER_NODE_ROLE_MISMATCH
            codes(activity, node("i").copy(parameterRole = UmlParameterNodeRole.OUTPUT)) shouldBe listOf(mismatch)
            codes(activity, node("o").copy(parameterRole = UmlParameterNodeRole.INPUT)) shouldBe listOf(mismatch)
            codes(activity, node("i").copy(parameterRole = UmlParameterNodeRole.INPUT)).shouldBeEmpty()
            codes(activity, node("o").copy(parameterRole = UmlParameterNodeRole.OUTPUT)).shouldBeEmpty()
            errorCodes(activity, node("io").copy(parameterRole = UmlParameterNodeRole.INPUT)).shouldBeEmpty()
            errorCodes(activity, node("io").copy(parameterRole = UmlParameterNodeRole.OUTPUT)).shouldBeEmpty()
            codes(activity, action.copy(parameterRole = UmlParameterNodeRole.INPUT)) shouldBe
                listOf(ActivityParameterChecks.PARAMETER_ROLE_ON_NON_PARAMETER_NODE)
            codes(action.copy(parameterRole = UmlParameterNodeRole.OUTPUT)) shouldBe
                listOf(ActivityParameterChecks.PARAMETER_ROLE_ON_NON_PARAMETER_NODE)
        }

        // UML-0084: W024 / W025
        fun roleNode(
            id: String,
            name: String,
            role: UmlParameterNodeRole?,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = "act.$name",
            parameterRole = role,
        )

        val inoutActivity = UmlActivity(id = "act", name = "P", parameters = listOf(param("io", ParameterDirection.INOUT)))

        test("W024 INOUT shown by an input node only, or an output node only") {
            for (role in listOf(UmlParameterNodeRole.INPUT, UmlParameterNodeRole.OUTPUT)) {
                val findings = ActivityParameterChecks.check(listOf(inoutActivity, roleNode("n", "io", role)))
                findings.size shouldBe 1
                val f = findings.single()
                f.code shouldBe ActivityParameterChecks.PARAMETER_INOUT_SINGLE_ROLE_NODE
                f.isError shouldBe false
                f.subjectId shouldBe "n"
                f.message shouldContain if (role == UmlParameterNodeRole.INPUT) "input node only" else "output node only"
            }
        }

        test("W025 combined INOUT node without role is a warning, not an error") {
            val findings = ActivityParameterChecks.check(listOf(inoutActivity, roleNode("n", "io", null)))
            findings.map { it.code } shouldBe listOf(ActivityParameterChecks.PARAMETER_INOUT_COMBINED_NODE)
            findings.single().isError shouldBe false
            findings.single().message shouldContain "deprecated"
        }

        test("no W024/W025 for split pair, no node, legacy node plus output node, IN/OUT/RETURN, or two nodes with one role") {
            codes(inoutActivity, roleNode("a", "io", UmlParameterNodeRole.INPUT), roleNode("b", "io", UmlParameterNodeRole.OUTPUT))
                .shouldBeEmpty()
            codes(inoutActivity).shouldBeEmpty()
            codes(inoutActivity, roleNode("a", "io", null), roleNode("b", "io", UmlParameterNodeRole.OUTPUT)).shouldBeEmpty()
            val others =
                UmlActivity(
                    id = "act",
                    name = "P",
                    parameters = listOf(param("i"), param("o", ParameterDirection.OUT), param("r", ParameterDirection.RETURN)),
                )
            codes(others, node("i"), node("o"), node("r")).shouldBeEmpty()
            codes(inoutActivity, roleNode("a", "io", UmlParameterNodeRole.INPUT), roleNode("b", "io", UmlParameterNodeRole.INPUT)) shouldBe
                listOf(ActivityParameterChecks.PARAMETER_NODE_DUPLICATE)
        }

        test("unknown parameter gives E039 only, long IDs are shortened, hostile count is capped") {
            codes(inoutActivity, roleNode("n", "nope", UmlParameterNodeRole.INPUT)) shouldBe
                listOf(ActivityParameterChecks.PARAMETER_NODE_UNKNOWN)
            val longName = "p".repeat(300)
            val longActivity = UmlActivity(id = "act", name = "P", parameters = listOf(param(longName, ParameterDirection.INOUT)))
            val long = ActivityParameterChecks.check(listOf(longActivity, roleNode("n", longName, null))).single()
            long.message.length shouldBe long.message.length.coerceAtMost(400)
            long.message shouldNotContain "p".repeat(100)

            val many = (1..250).map { param("m$it", ParameterDirection.INOUT) }
            val manyActivity = UmlActivity(id = "act", name = "P", parameters = many)
            val manyFindings = ActivityParameterChecks.check(listOf(manyActivity) + many.map { roleNode("n${it.name}", it.name, null) })
            manyFindings.size shouldBe UmlReferenceChecks.MAX_FINDINGS + 1
            manyFindings.all { it.code == ActivityParameterChecks.PARAMETER_INOUT_COMBINED_NODE } shouldBe true
        }
    })
