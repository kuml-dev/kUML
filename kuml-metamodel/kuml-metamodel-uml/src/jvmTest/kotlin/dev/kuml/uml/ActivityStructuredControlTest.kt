package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityStructuredControlChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** Wave D7: conditional, loop and sequence node, their JSON and `KUML-UML-E084` to `E093`, `W043` to `W045`. */
class ActivityStructuredControlTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }
        val activity = UmlActivity(id = "A", name = "A")

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
            type: String? = null,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type)

        fun child(
            id: String,
            parent: String,
            pins: List<UmlPin> = emptyList(),
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            pins = pins,
            ownerActivityId = "A",
            parentNodeId = parent,
        )

        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            pins: List<UmlPin> = emptyList(),
            structured: Boolean = true,
            clauses: List<UmlClause> = emptyList(),
            assured: Boolean = true,
            setup: List<String> = emptyList(),
            test: List<String> = emptyList(),
            body: List<String> = emptyList(),
            decider: String? = null,
            bodyOut: List<String> = emptyList(),
            vars: List<String> = emptyList(),
            order: List<String> = emptyList(),
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            pins = pins,
            ownerActivityId = "A",
            isStructured = structured,
            clauses = clauses,
            isAssured = assured && kind == UmlActivityNodeKind.CONDITIONAL_NODE,
            setupNodeIds = setup,
            testNodeIds = test,
            bodyNodeIds = body,
            deciderPinId = decider,
            bodyOutputPinIds = bodyOut,
            loopVariablePinIds = vars,
            executableNodeIds = order,
        )

        fun clause(
            id: String = "c#c1",
            test: List<String> = listOf("t1"),
            body: List<String> = listOf("b1"),
            decider: String = "t1.ok",
            out: List<String> = listOf("b1.out"),
            pred: List<String> = emptyList(),
        ) = UmlClause(
            id = id,
            testNodeIds = test,
            bodyNodeIds = body,
            deciderPinId = decider,
            bodyOutputPinIds = out,
            predecessorClauseIds = pred,
        )

        fun testNode(type: String? = "Boolean") = child("t1", "c", listOf(pin("t1", "ok", UmlPinDirection.OUT, type)))

        fun bodyNode() = child("b1", "c", listOf(pin("b1", "out", UmlPinDirection.OUT)))

        fun conditional(
            clauses: List<UmlClause> = listOf(clause()),
            assured: Boolean = true,
            pins: List<UmlPin> = listOf(pin("c", "res", UmlPinDirection.OUT)),
        ) = node("c", UmlActivityNodeKind.CONDITIONAL_NODE, pins = pins, clauses = clauses, assured = assured)

        fun validConditional(): List<KumlElement> = listOf(conditional(), testNode(), bodyNode())

        fun loop(
            decider: String? = "lt.ok",
            vars: List<String> = listOf("lp.v"),
            bodyOut: List<String> = listOf("lb.out"),
            test: List<String> = listOf("lt"),
            pins: List<UmlPin> =
                listOf(
                    pin("lp", "in", UmlPinDirection.IN),
                    pin("lp", "v", UmlPinDirection.OUT),
                    pin("lp", "res", UmlPinDirection.OUT),
                ),
        ): List<KumlElement> =
            listOf(
                node(
                    "lp",
                    UmlActivityNodeKind.LOOP_NODE,
                    pins = pins,
                    setup = listOf("ls"),
                    test = test,
                    body = listOf("lb"),
                    decider = decider,
                    bodyOut = bodyOut,
                    vars = vars,
                ),
                child("ls", "lp"),
                child("lt", "lp", listOf(pin("lt", "ok", UmlPinDirection.OUT, "Boolean"))),
                child("lb", "lp", listOf(pin("lb", "out", UmlPinDirection.OUT))),
            )

        fun validLoop(): List<KumlElement> = loop()

        fun validSequence(order: List<String> = listOf("s1", "s2")): List<KumlElement> =
            listOf(node("sq", UmlActivityNodeKind.SEQUENCE_NODE, order = order), child("s1", "sq"), child("s2", "sq"))

        fun codes(
            code: String,
            elements: List<KumlElement>,
        ) = ActivityParameterChecks.check(listOf(activity) + elements).filter { it.code == code }

        fun all(elements: List<KumlElement>) = ActivityStructuredControlChecks.check(listOf(activity) + elements)

        test("the ordinals of the existing kinds stay; the three new kinds are appended") {
            val entries = UmlActivityNodeKind.entries
            entries.takeLast(3) shouldBe
                listOf(
                    UmlActivityNodeKind.CONDITIONAL_NODE,
                    UmlActivityNodeKind.LOOP_NODE,
                    UmlActivityNodeKind.SEQUENCE_NODE,
                )
            UmlActivityNodeKind.CONDITIONAL_NODE.ordinal shouldBe UmlActivityNodeKind.CLEAR_ASSOCIATION.ordinal + 1
            UmlActivityNodeKind.READ_LINK.ordinal shouldBe UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE.ordinal + 1
        }

        test("the predicates group the three kinds; only structured owners can own children") {
            UmlActivityNodeKind.entries.filter { it.isStructuredControlKind }.size shouldBe 3
            UmlActivityNodeKind.ACTION.isStructuredControlKind shouldBe false
            conditional().canOwnChildren shouldBe true
            node("x", UmlActivityNodeKind.ACTION, structured = false).canOwnChildren shouldBe false
            node("x", UmlActivityNodeKind.ACTION, structured = true).canOwnChildren shouldBe true
            node("x", UmlActivityNodeKind.SEQUENCE_NODE, structured = false).canOwnChildren shouldBe false
        }

        test("a well-formed node of each kind has no finding and E054 stays quiet") {
            all(validConditional()) shouldBe emptyList()
            all(validLoop()) shouldBe emptyList()
            all(validSequence()) shouldBe emptyList()
            val findings = ActivityParameterChecks.check(listOf(activity) + validConditional() + validLoop() + validSequence())
            findings.filter { it.code == "KUML-UML-E054" || it.code == "KUML-UML-E030" } shouldBe emptyList()
        }

        test("JSON round trip keeps the new fields; defaults are not written; an old document loads") {
            val n = conditional()
            val text = json.encodeToString(UmlActivityNode.serializer(), n)
            json.decodeFromString(UmlActivityNode.serializer(), text) shouldBe n
            val plain =
                json.encodeToString(
                    UmlActivityNode.serializer(),
                    UmlActivityNode(id = "p", name = "p", kind = UmlActivityNodeKind.ACTION),
                )
            listOf("clauses", "isDeterminate", "isAssured", "setupNodeIds", "testNodeIds", "bodyNodeIds", "isTestedFirst", "deciderPinId")
                .none { plain.contains(it) } shouldBe true
            listOf("bodyOutputPinIds", "loopVariablePinIds", "executableNodeIds").none { plain.contains(it) } shouldBe true
            json.decodeFromString(UmlActivityNode.serializer(), """{"id":"o","name":"o","kind":"ACTION"}""").clauses shouldBe emptyList()
        }

        test("E084: a control node must be structured; fields of the wrong kind are rejected") {
            codes("KUML-UML-E084", listOf(node("sq", UmlActivityNodeKind.SEQUENCE_NODE, structured = false)))
                .map { it.subjectId } shouldBe listOf("sq")
            codes(
                "KUML-UML-E084",
                listOf(UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, executableNodeIds = listOf("x"))),
            ).map { it.subjectId } shouldBe listOf("a")
            val withClauses = validSequence().map { if (it.id == "sq") (it as UmlActivityNode).copy(clauses = listOf(clause())) else it }
            codes("KUML-UML-E084", withClauses).map { it.subjectId } shouldBe listOf("sq")
            val expansion =
                validSequence().map {
                    if (it.id ==
                        "sq"
                    ) {
                        (it as UmlActivityNode).copy(expansionMode = UmlExpansionKind.PARALLEL)
                    } else {
                        it
                    }
                }
            codes("KUML-UML-E084", expansion).map { it.subjectId } shouldBe listOf("sq")
        }

        test("E085: conditional without clause, clause without test or body, repeated clause ID") {
            codes("KUML-UML-E085", listOf(conditional(clauses = emptyList()), testNode(), bodyNode())).size shouldBe 1
            codes("KUML-UML-E085", listOf(conditional(clauses = listOf(clause(test = emptyList()))), testNode(), bodyNode())).size shouldBe
                1
            codes("KUML-UML-E085", listOf(conditional(clauses = listOf(clause(body = emptyList()))), testNode(), bodyNode())).size shouldBe
                1
            val repeated = codes("KUML-UML-E085", listOf(conditional(clauses = listOf(clause(), clause())), testNode(), bodyNode()))
            repeated.any { it.message.contains("repeated") } shouldBe true
        }

        test("E086: the decider must be an output pin of a test node of the same clause") {
            val badClause = clause(decider = "b1.out")
            codes("KUML-UML-E086", listOf(conditional(clauses = listOf(badClause)), testNode(), bodyNode())).map { it.subjectId } shouldBe
                listOf("c")
            codes("KUML-UML-E086", listOf(conditional(clauses = listOf(clause(decider = "nope"))), testNode(), bodyNode())).size shouldBe 1
            codes("KUML-UML-E086", loop(decider = "lb.out")).size shouldBe 1
        }

        test("E087: section nodes must exist, be direct children and sit in one section") {
            codes(
                "KUML-UML-E087",
                listOf(conditional(clauses = listOf(clause(test = listOf("t1", "ghost")))), testNode(), bodyNode()),
            ).size shouldBe
                1
            val stray = child("t1", "other", listOf(pin("t1", "ok", UmlPinDirection.OUT, "Boolean")))
            codes("KUML-UML-E087", listOf(conditional(), stray, bodyNode())).size shouldBe 1
            val twice = clause(id = "c#c2", test = listOf("t1"), body = listOf("b1"))
            codes("KUML-UML-E087", listOf(conditional(clauses = listOf(clause(), twice)), testNode(), bodyNode())).isNotEmpty() shouldBe
                true
        }

        test("E088: body outputs match the result pins and belong to body nodes") {
            codes("KUML-UML-E088", listOf(conditional(clauses = listOf(clause(out = emptyList()))), testNode(), bodyNode())).size shouldBe 1
            codes(
                "KUML-UML-E088",
                listOf(conditional(clauses = listOf(clause(out = listOf("t1.ok")))), testNode(), bodyNode()),
            ).size shouldBe
                1
            codes("KUML-UML-E088", loop(bodyOut = emptyList())).size shouldBe 1
        }

        test("E089: a loop needs a test section and a decider") {
            codes("KUML-UML-E089", loop(test = emptyList(), decider = null)).size shouldBe 1
            codes("KUML-UML-E089", loop(decider = null)).size shouldBe 1
        }

        test("E090: input pins and loop variables correspond; variables are output pins of the loop") {
            codes("KUML-UML-E090", loop(vars = emptyList(), bodyOut = emptyList())).size shouldBe 1
            codes("KUML-UML-E090", loop(vars = listOf("lp.ghost"))).size shouldBe 1
        }

        test("E091: unknown predecessor, self predecessor and a cycle are found and terminate") {
            val unknown = clause(pred = listOf("zzz"))
            codes("KUML-UML-E091", listOf(conditional(clauses = listOf(unknown)), testNode(), bodyNode())).size shouldBe 1
            val self = clause(pred = listOf("c#c1"))
            codes("KUML-UML-E091", listOf(conditional(clauses = listOf(self)), testNode(), bodyNode())).size shouldBe 1
            val a = clause(id = "A", pred = listOf("B"), test = listOf("t1"), body = listOf("b1"))
            val b =
                clause(id = "B", pred = listOf("A"), test = listOf("t2"), body = listOf("b2"), decider = "t2.ok", out = listOf("b2.out"))
            val t2 = child("t2", "c", listOf(pin("t2", "ok", UmlPinDirection.OUT, "Boolean")))
            val b2 = child("b2", "c", listOf(pin("b2", "out", UmlPinDirection.OUT)))
            codes("KUML-UML-E091", listOf(conditional(clauses = listOf(a, b)), testNode(), bodyNode(), t2, b2)).size shouldBe 1
        }

        test("E092: the execution order names every child once and only children") {
            codes("KUML-UML-E092", validSequence(order = listOf("s1", "ghost"))).size shouldBe 2
            codes("KUML-UML-E092", validSequence(order = listOf("s1", "s1", "s2"))).size shouldBe 1
            codes("KUML-UML-E092", validSequence(order = listOf("s1"))).size shouldBe 1
        }

        test("E093: limits are enforced") {
            val many = (1..17).map { clause(id = "k$it") }
            codes("KUML-UML-E093", listOf(conditional(clauses = many), testNode(), bodyNode())).isNotEmpty() shouldBe true
            val ids = (1..65).map { "n$it" }
            val seq = listOf(node("sq", UmlActivityNodeKind.SEQUENCE_NODE, order = ids)) + ids.map { child(it, "sq") }
            codes("KUML-UML-E093", seq).isNotEmpty() shouldBe true
        }

        test("W043 to W045: untyped or wrong decider type, not assured, redundant flow") {
            codes("KUML-UML-W043", listOf(conditional(), testNode(type = "String"), bodyNode())).size shouldBe 1
            codes("KUML-UML-W043", listOf(conditional(), testNode(type = null), bodyNode())).size shouldBe 0
            codes("KUML-UML-W044", listOf(conditional(assured = false), testNode(), bodyNode())).size shouldBe 1
            codes("KUML-UML-W044", validConditional()).size shouldBe 0
            val edge = UmlActivityEdge(id = "e", sourceId = "s1", targetId = "s2")
            codes("KUML-UML-W045", validSequence() + edge).size shouldBe 1
        }

        test("hostile input: a long predecessor chain and long IDs finish quickly and messages stay short") {
            val longId = "x".repeat(5000)
            val chain = (1..16).map { clause(id = "k$it", pred = if (it > 1) listOf("k${it - 1}") else listOf("k16")) }
            val start = System.nanoTime()
            val found = codes("KUML-UML-E091", listOf(conditional(clauses = chain), testNode(), bodyNode()))
            (((System.nanoTime() - start) / 1_000_000) < 2_000) shouldBe true
            found.size shouldBe 1
            val findings = all(listOf(node(longId, UmlActivityNodeKind.SEQUENCE_NODE, order = listOf("a"))))
            findings.all { it.message.length < 300 } shouldBe true
            val big = (1..10_000).map { UmlActivityNode(id = "m$it", name = "m", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "A") }
            (((System.nanoTime() - start) / 1_000_000) < 10_000) shouldBe true
            all(big + validSequence()) shouldBe emptyList()
        }
    })
