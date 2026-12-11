package dev.kuml.uml

import dev.kuml.uml.constraint.ActivityOwnershipChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** UML-0077: several and nested activity frames, owner references and the checks `E044` to `E047`, `W022`. */
class ActivityOwnershipTest :
    FunSpec(body = {
        fun codes(vararg elements: dev.kuml.core.model.KumlElement) = ActivityParameterChecks.check(elements.toList()).map { it.code }

        fun act(
            id: String,
            owner: String? = null,
        ) = UmlActivity(id = id, name = id, ownerActivityId = owner)

        fun node(
            id: String,
            owner: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, ownerActivityId = owner)

        fun edge(
            from: String,
            to: String,
        ) = UmlActivityEdge(id = "$from-$to", sourceId = from, targetId = to)

        test("old JSON without owner fields is unchanged and the new fields round-trip") {
            val old = """{"id":"a","name":"a","kind":"ACTION"}"""
            val loaded = Json.decodeFromString<UmlActivityNode>(old)
            loaded.ownerActivityId shouldBe null
            Json.encodeToString(UmlActivityNode.serializer(), loaded) shouldBe Json.encodeToString(UmlActivityNode.serializer(), node("a"))
            val owned = node("a", "act")
            Json.decodeFromString<UmlActivityNode>(Json.encodeToString(UmlActivityNode.serializer(), owned)) shouldBe owned
            val inner = act("in", "out")
            Json.decodeFromString<UmlActivity>(Json.encodeToString(UmlActivity.serializer(), inner)) shouldBe inner
            Json.encodeToString(UmlActivity.serializer(), act("x")).contains("ownerActivityId") shouldBe false
        }

        test("legacy model with one activity and no owner has no new findings") {
            codes(act("act"), node("a"), node("b"), edge("a", "b")).shouldBeEmpty()
        }

        test("E044 unknown owner") {
            codes(act("act"), node("a", "nope")) shouldBe listOf(ActivityOwnershipChecks.OWNER_UNKNOWN)
            codes(act("act", "nope")) shouldBe listOf(ActivityOwnershipChecks.OWNER_UNKNOWN)
        }

        test("E045 self ownership and a two-activity cycle") {
            codes(act("a", "a")).contains(ActivityOwnershipChecks.OWNER_CYCLE) shouldBe true
            val c = codes(act("a", "b"), act("b", "a"))
            c.all { it == ActivityOwnershipChecks.OWNER_CYCLE } shouldBe true
            c.size shouldBe 2
        }

        test("E047 nesting deeper than four levels") {
            val ok = listOf(act("a1"), act("a2", "a1"), act("a3", "a2"), act("a4", "a3"))
            codes(*ok.toTypedArray()).shouldBeEmpty()
            codes(*(ok + act("a5", "a4")).toTypedArray()) shouldBe listOf(ActivityOwnershipChecks.NESTING_TOO_DEEP)
        }

        test("E046 an edge across two activities, W022 for nodes without owner") {
            val base = arrayOf<dev.kuml.core.model.KumlElement>(act("p"), act("q"), node("a", "p"), node("b", "q"))
            codes(*base, edge("a", "b")) shouldBe listOf(ActivityOwnershipChecks.EDGE_ACROSS_ACTIVITIES)
            val loose = codes(*base, node("c"), edge("a", "c"))
            loose shouldBe listOf(ActivityOwnershipChecks.NODE_WITHOUT_OWNER)
            ActivityParameterChecks.check(listOf(*base, node("c"))).single().isError shouldBe false
        }

        test("E039 a parameter node whose explicit owner differs from the derived owner") {
            val p = UmlParameter(id = "p.in", name = "in", type = UmlTypeRef(name = "T"), direction = ParameterDirection.IN)
            val n =
                UmlActivityNode(
                    id = "in",
                    name = "in",
                    kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    parameterId = "p.in",
                    ownerActivityId = "q",
                )
            val owner: dev.kuml.core.model.KumlElement = UmlActivity(id = "p", name = "p", parameters = listOf(p))
            codes(owner, act("q"), n) shouldBe listOf(ActivityParameterChecks.PARAMETER_NODE_UNKNOWN)
        }

        test("depth and mode helpers survive a cycle") {
            val a = act("a", "b")
            val b = act("b", "a")
            (ActivityFrames.depth(activity = a, byId = mapOf("a" to a, "b" to b)) > UmlActivity.MAX_NESTING_DEPTH) shouldBe true
            ActivityFrames.mode(listOf(act("x"))) shouldBe ActivityFrames.Mode.LEGACY
            ActivityFrames.mode(listOf(act("x"), act("y"))) shouldBe ActivityFrames.Mode.GROUPED
        }
    })
