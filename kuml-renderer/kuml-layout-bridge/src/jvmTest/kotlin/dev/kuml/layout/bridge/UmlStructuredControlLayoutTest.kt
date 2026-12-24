package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.bridge.uml.UmlStructuredControlGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClause
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe

/** Wave D7: sections, ordering edges and frame details of conditional, loop and sequence nodes through the real pipeline. */
class UmlStructuredControlLayoutTest :
    FunSpec({
        fun node(
            id: String,
            parent: String? = null,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            block: (UmlActivityNode) -> UmlActivityNode = { it },
        ) = block(
            UmlActivityNode(id = id, name = id, kind = kind, parentNodeId = parent, isStructured = kind != UmlActivityNodeKind.ACTION),
        )

        fun edge(
            a: String,
            b: String,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b)

        // The frame needs a flow around it, like in the cluster tests: an entry node and an exit node.
        fun diagram(vararg elements: KumlElement): KumlDiagram {
            val container = elements.filterIsInstance<UmlActivityNode>().first { it.kind != UmlActivityNodeKind.ACTION }
            return KumlDiagram(
                name = "D",
                type = DiagramType.ACTIVITY,
                elements = elements.toList() + node("in") + node("out") + edge("in", container.id) + edge(container.id, "out"),
            )
        }

        fun fit(d: KumlDiagram): UmlActivityFrameGeometry.FitGrouped {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d)
            val raw: LayoutResult =
                LayoutSpecRunner
                    .layout(
                        engine = ElkLayoutEngine(),
                        graph = graph,
                        hints = LayoutHints.DEFAULT,
                        spec = d.layout,
                        kind = SpecDiagramKind.UML_ACTIVITY,
                    ).result
            return UmlActivityFrameGeometry.fitAuto(
                layout = raw,
                elements = d.elements,
                padding = 0f,
                frameInsetPx = 0f,
                layoutSpec = d.layout,
            )!!
        }

        fun LayoutResult.rect(id: String): Rect = nodes.getValue(NodeId(id)).bounds

        val loop =
            node("L", kind = UmlActivityNodeKind.LOOP_NODE) {
                it.copy(setupNodeIds = listOf("su"), testNodeIds = listOf("t"), bodyNodeIds = listOf("b"), isTestedFirst = true)
            }
        val loopDiagram =
            diagram(
                UmlActivity(id = "A", name = "A"),
                loop,
                node("b", parent = "L"),
                node("t", parent = "L"),
                node("su", parent = "L"),
            )

        test("the sections of a tested-first loop are setup, test, body and of a tested-last loop setup, body, test") {
            UmlStructuredControlGeometry.sections(loop).map { it.label } shouldBe listOf("setup", "test", "body")
            UmlStructuredControlGeometry.sections(loop.copy(isTestedFirst = false)).map { it.label } shouldBe
                listOf("setup", "body", "test")
        }

        test("the loop sections stand in that order along the flow although the nodes are declared in another order") {
            val f = fit(loopDiagram)
            val ys =
                listOf("su", "t", "b").map {
                    f.layout
                        .rect(it)
                        .origin.y
                }
            (ys[0] < ys[1] && ys[1] < ys[2]) shouldBe true
        }

        test("a loop frame has a keyword with the flag, section labels and as many dividers as sections minus one") {
            val band =
                fit(loopDiagram)
                    .plans
                    .single()
                    .structured
                    .single()
            band.keyword shouldBe "«loop» {test first}"
            val control = band.control!!
            control.labels.map { it.text } shouldBe listOf("setup", "test", "body")
            control.lines shouldHaveSize 2
            control.lines.forEach { it.from.y shouldBe it.to.y }
        }

        test("a conditional frame draws a heavier divider between two clauses than inside a clause") {
            val cond =
                node("C", kind = UmlActivityNodeKind.CONDITIONAL_NODE) {
                    it.copy(
                        clauses =
                            listOf(
                                UmlClause(id = "C#c1", testNodeIds = listOf("t1"), bodyNodeIds = listOf("b1"), deciderPinId = "t1.ok"),
                                UmlClause(id = "C#c2", testNodeIds = listOf("t2"), bodyNodeIds = listOf("b2"), deciderPinId = "t2.ok"),
                            ),
                    )
                }
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    cond,
                    node("t1", parent = "C"),
                    node("b1", parent = "C"),
                    node("t2", parent = "C"),
                    node("b2", parent = "C"),
                )
            val control =
                fit(d)
                    .plans
                    .single()
                    .structured
                    .single()
                    .control!!
            control.labels.map { it.text } shouldBe listOf("[1] test", "[1] body", "[2] test", "[2] body")
            control.lines.map { it.strokeWidth } shouldBe
                listOf(
                    UmlStructuredControlGeometry.SECTION_DIVIDER,
                    UmlStructuredControlGeometry.CLAUSE_DIVIDER,
                    UmlStructuredControlGeometry.SECTION_DIVIDER,
                )
        }

        test("the children of a sequence node follow executableNodeIds and get ordinals 1..n") {
            val seq = node("S", kind = UmlActivityNodeKind.SEQUENCE_NODE) { it.copy(executableNodeIds = listOf("x", "y", "z")) }
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    seq,
                    node("z", parent = "S"),
                    node("x", parent = "S"),
                    node("y", parent = "S"),
                )
            val f = fit(d)
            val ys =
                listOf("x", "y", "z").map {
                    f.layout
                        .rect(it)
                        .origin.y
                }
            (ys[0] < ys[1] && ys[1] < ys[2]) shouldBe true
            val badges =
                f.plans
                    .single()
                    .structured
                    .single()
                    .control!!
                    .badges
            badges.map { it.childId } shouldBe listOf("x", "y", "z")
            badges.map { it.ordinal } shouldBe listOf(1, 2, 3)
        }

        test("a sequence node without sections has no section labels and no dividers") {
            val seq = node("S", kind = UmlActivityNodeKind.SEQUENCE_NODE) { it.copy(executableNodeIds = listOf("x")) }
            val control =
                fit(
                    diagram(UmlActivity(id = "A", name = "A"), seq, node("x", parent = "S")),
                ).plans.single().structured.single().control!!
            control.labels.shouldBeEmpty()
            control.lines.shouldBeEmpty()
        }

        test("the ordering edges never reach the output edges of the layout") {
            val f = fit(loopDiagram)
            f.layout.edges.keys
                .none { it.value.startsWith("kuml-order") } shouldBe true
        }

        test("a hostile node with 17 clauses and absurd child lists still lays out") {
            val clauses =
                (1..17).map {
                    UmlClause(
                        id = "C#c$it",
                        testNodeIds = listOf("n$it"),
                        bodyNodeIds = emptyList(),
                        deciderPinId = "n$it.ok",
                    )
                }
            val cond = node("C", kind = UmlActivityNodeKind.CONDITIONAL_NODE) { it.copy(clauses = clauses) }
            val kids = (1..17).map { node("n$it", parent = "C") }
            val f = fit(diagram(UmlActivity(id = "A", name = "A"), cond, *kids.toTypedArray()))
            f.plans
                .single()
                .structured
                .single()
                .control!!
                .labels.size shouldBe 16
        }

        test("the layout error code constants of the spec runner stay reachable") {
            LayoutCodes.toString().isNotEmpty() shouldBe true
        }
    })
