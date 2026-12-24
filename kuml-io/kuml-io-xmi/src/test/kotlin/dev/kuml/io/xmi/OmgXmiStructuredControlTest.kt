package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D7: conditional, loop and sequence nodes in the OMG XMI export, as XML structure. */
class OmgXmiStructuredControlTest :
    FunSpec({
        fun control(
            id: String,
            kind: UmlActivityNodeKind,
            parent: String? = null,
            tweak: (UmlActivityNode) -> UmlActivityNode = { it },
        ) = tweak(
            UmlActivityNode(id = id, name = id, kind = kind, ownerActivityId = "A", isStructured = true, parentNodeId = parent),
        )

        fun child(
            id: String,
            parent: String,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, ownerActivityId = "A", parentNodeId = parent)

        test("each kind gets its own metaclass and its flags") {
            val cond = control("C", UmlActivityNodeKind.CONDITIONAL_NODE) { it.copy(isAssured = true, isDeterminate = true) }
            val loop = control("L", UmlActivityNodeKind.LOOP_NODE) { it.copy(isTestedFirst = true) }
            val seq = control("S", UmlActivityNodeKind.SEQUENCE_NODE)
            val result = export(UmlActivity(id = "A", name = "A"), cond, loop, seq)
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val c = doc.byName(xmiType = "uml:ConditionalNode", name = "C")
            c.getAttribute("isAssured") shouldBe "true"
            c.getAttribute("isDeterminate") shouldBe "true"
            doc.byName(xmiType = "uml:LoopNode", name = "L").getAttribute("isTestedFirst") shouldBe "true"
            doc.byName(xmiType = "uml:SequenceNode", name = "S")
        }

        test("children hang in their control node, also in a nested one") {
            val seq = control("S", UmlActivityNodeKind.SEQUENCE_NODE)
            val cond = control("C", UmlActivityNodeKind.CONDITIONAL_NODE, parent = "S")
            val doc = parse(export(UmlActivity(id = "A", name = "A"), seq, cond, child("x", "C")).xml)
            val s = doc.byName(xmiType = "uml:SequenceNode", name = "S")
            val c = s.childElements("node").single { it.xmiType() == "uml:ConditionalNode" }
            c.childElements("node").single().getAttribute("name") shouldBe "x"
        }

        test("clauses of a conditional and loop are reported as not exported, once per kind") {
            val cond = control("C", UmlActivityNodeKind.CONDITIONAL_NODE)
            val cond2 = control("C2", UmlActivityNodeKind.CONDITIONAL_NODE)
            val result = export(UmlActivity(id = "A", name = "A"), cond, cond2)
            result.warnings.count { it.contains("were not exported") } shouldBe 2
        }

        test("a sequence node needs no warning") {
            val result = export(UmlActivity(id = "A", name = "A"), control("S", UmlActivityNodeKind.SEQUENCE_NODE))
            result.warnings.none { it.contains("were not exported") } shouldBe true
        }
    })
