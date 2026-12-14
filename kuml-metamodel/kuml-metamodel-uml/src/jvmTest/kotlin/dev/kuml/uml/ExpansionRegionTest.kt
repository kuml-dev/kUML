package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
import dev.kuml.uml.constraint.ActivityRegionChecks
import dev.kuml.uml.constraint.UmlReferenceFinding
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML 2.5.1 16.12: expansion regions in the metamodel, JSON compatibility and the checks E056-E060, W029. */
class ExpansionRegionTest :
    FunSpec(body = {
        fun expansionNode(
            region: String,
            name: String,
            direction: UmlPinDirection = UmlPinDirection.IN,
        ) = UmlExpansionNode(id = "$region.$name", name = name, direction = direction)

        fun region(
            id: String,
            parent: String? = null,
            nodes: List<UmlExpansionNode> = listOf(expansionNode(id, "in"), expansionNode(id, "out", UmlPinDirection.OUT)),
            mode: UmlExpansionKind? = UmlExpansionKind.PARALLEL,
            structured: Boolean = true,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = structured,
            parentNodeId = parent,
            expansionMode = mode,
            expansionNodes = nodes,
        )

        fun action(
            id: String,
            parent: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, parentNodeId = parent)

        fun edge(
            from: String,
            to: String,
            fromPin: String? = null,
            toPin: String? = null,
        ) = UmlActivityEdge(
            id = "$from-$to-$fromPin-$toPin",
            sourceId = from,
            targetId = to,
            sourcePinId = fromPin,
            targetPinId = toPin,
        )

        fun run(vararg elements: KumlElement): List<UmlReferenceFinding> = ActivityParameterChecks.check(elements.toList())

        fun codes(vararg elements: KumlElement) = run(*elements).map { it.code }

        test("JSON omits the new keys without expansion and round-trips with them") {
            val plain = Json.encodeToString(UmlActivityNode.serializer(), action("a"))
            plain shouldNotContain "expansion"
            val r = region("R")
            val text = Json.encodeToString(UmlActivityNode.serializer(), r)
            Json.decodeFromString(UmlActivityNode.serializer(), text) shouldBe r
        }

        test("a correct nested region with edges on all expansion nodes has no finding") {
            codes(
                action("a"),
                region("R"),
                region("I", parent = "R"),
                action("c", parent = "I"),
                action("z"),
                edge("a", "R", toPin = "R.in"),
                edge("R", "I", fromPin = "R.in", toPin = "I.in"),
                edge("I", "c", fromPin = "I.in"),
                edge("c", "I", toPin = "I.out"),
                edge("I", "R", fromPin = "I.out", toPin = "R.out"),
                edge("R", "z", fromPin = "R.out"),
            ) shouldBe emptyList()
        }

        test("E056, E057, E058, E059, E060") {
            codes(region("R", structured = false)) shouldContain ActivityRegionChecks.EXPANSION_REGION_NOT_STRUCTURED
            codes(region("R", mode = null), action("c", parent = "R")) shouldContain ActivityRegionChecks.EXPANSION_NODES_WITHOUT_REGION
            val outOnly = listOf(expansionNode("R", "out", UmlPinDirection.OUT))
            codes(region("R", nodes = outOnly), action("c", parent = "R")) shouldContain ActivityRegionChecks.EXPANSION_REGION_NO_INPUT
            val twice = listOf(expansionNode("R", "x"), expansionNode("R", "x", UmlPinDirection.OUT))
            codes(region("R", nodes = twice), action("c", parent = "R")) shouldContain ActivityRegionChecks.EXPANSION_NODE_NAME
            val many = (1..9).map { expansionNode("R", "n$it") }
            codes(region("R", nodes = many), action("c", parent = "R")) shouldContain ActivityRegionChecks.EXPANSION_NODES_TOO_MANY
        }

        test("W029 for wrong directions, none for the right ones, and no E037 for expansion pins") {
            val w = ActivityRegionChecks.EXPANSION_NODE_FLOW_DIRECTION
            val base = arrayOf<KumlElement>(region("R"), action("c", parent = "R"), action("a"))
            codes(*base, edge("c", "R", toPin = "R.in")) shouldContain w
            codes(*base, edge("R", "a", fromPin = "R.in")) shouldContain w
            codes(*base, edge("a", "R", toPin = "R.out")) shouldContain w
            codes(*base, edge("R", "c", fromPin = "R.out")) shouldContain w
            codes(*base, edge("R", "R", fromPin = "R.in", toPin = "R.out")) shouldContain w
            codes(*base, edge("a", "R", toPin = "R.in"), edge("R", "c", fromPin = "R.in")) shouldNotContain w
            ActivityPinChecks.check(base.toList() + edge("a", "R", toPin = "R.nope")).map { it.code } shouldContain "KUML-UML-E037"
            ActivityPinChecks.check(base.toList() + edge("a", "R", toPin = "R.in")).map { it.code } shouldNotContain "KUML-UML-E037"
        }
    })
