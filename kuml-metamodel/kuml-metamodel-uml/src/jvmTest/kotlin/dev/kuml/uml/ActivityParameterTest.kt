package dev.kuml.uml

import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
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

        test("the new kind is the last one, so existing ordinals do not move") {
            UmlActivityNodeKind.entries.last() shouldBe UmlActivityNodeKind.ACTIVITY_PARAMETER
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
                .map { it.code } shouldBe List(3) { ActivityParameterChecks.PARAMETER_FLOW_DIRECTION }
            ActivityParameterChecks
                .check(listOf(activity, action) + nodes + listOf(edge("a", "io"), edge("io", "a"), edge("i", "a"), edge("a", "o")))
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
    })
