package dev.kuml.transform.bpmnuml

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0090 / UML-0093: the script cannot carry regions and structured nodes; it says so in a comment, nothing else changes. */
class UmlActivityScriptRendererRegionTest :
    FunSpec({
        fun action(
            id: String,
            regions: List<String> = emptyList(),
            structured: Boolean = false,
            parent: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            ownerActivityId = "act",
            regionIds = regions,
            isStructured = structured,
            parentNodeId = parent,
        )

        fun model(
            withNew: Boolean,
            name: String = "Guard",
        ) = UmlActivityModel(
            name = "P",
            nodes =
                listOf(
                    action("s", structured = withNew, regions = if (withNew) listOf("act.region.R") else emptyList()),
                    action("c1", parent = if (withNew) "s" else null),
                    action("c2", parent = if (withNew) "s" else null),
                ),
            edges = listOf(UmlActivityEdge(id = "e", sourceId = "c1", targetId = "c2")),
            activities =
                listOf(
                    UmlActivity(
                        id = "act",
                        name = "Act",
                        regions = if (withNew) listOf(UmlInterruptibleRegion(id = "act.region.R", name = name)) else emptyList(),
                    ),
                ),
        )

        test("a region and a structured node are written as comments") {
            val script = UmlActivityScriptRenderer.render(model(withNew = true))
            script shouldContain "// UML-0093: region 'Guard' omitted (1 node(s))"
            script shouldContain
                "// UML-0093: node 's' is structured; it is written as a plain action and its 2 child node(s) are written flat"
        }

        test("the script of a model with the new fields equals the one without, apart from the UML-0093 comments") {
            val withNew = UmlActivityScriptRenderer.render(model(withNew = true)).lines().filterNot { "UML-0093" in it }
            val without = UmlActivityScriptRenderer.render(model(withNew = false))
            without shouldNotContain "UML-0093"
            withNew shouldBe without.lines()
        }

        test("a line break in a region name cannot leave the comment") {
            val script = UmlActivityScriptRenderer.render(model(withNew = true, name = "x\nprintln(1)" + "y".repeat(500)))
            script.lines().filter { it.trimStart().startsWith("println") }.size shouldBe 0
        }
    })
