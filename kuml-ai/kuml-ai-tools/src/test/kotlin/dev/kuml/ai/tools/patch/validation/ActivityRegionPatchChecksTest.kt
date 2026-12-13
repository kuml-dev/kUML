package dev.kuml.ai.tools.patch.validation

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0090: E053-E055 are errors in the AI patch path, W027 and W028 only warnings. */
class ActivityRegionPatchChecksTest :
    FunSpec({
        fun model(
            regionOfNode: String,
            parent: String?,
        ) = AnyKumlModel.Uml(
            name = "t",
            elements =
                listOf(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        regions =
                            listOf(
                                UmlInterruptibleRegion(id = "A.region.R", name = "R"),
                                UmlInterruptibleRegion(id = "A.region.Q", name = "Q"),
                            ),
                    ),
                    UmlActivityNode(
                        id = "n",
                        name = "n",
                        kind = UmlActivityNodeKind.ACTION,
                        regionIds = listOf(regionOfNode),
                        parentNodeId = parent,
                    ),
                    UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.ACTION, isStructured = true),
                ),
            relationships = listOf(UmlActivityEdge(id = "e", sourceId = "n", targetId = "s")),
        )

        test("an unknown region and an unknown parent are errors; an empty region and an empty structured node are warnings") {
            val warnings = mutableListOf<String>()
            val errors = StructuralPatchChecks.run(model = model(regionOfNode = "A.region.Nope", parent = "ghost"), warnings = warnings)
            errors.any { it.code == "KUML-UML-E053" } shouldBe true
            errors.any { it.code == "KUML-UML-E054" } shouldBe true
            errors.none { it.code == "KUML-UML-W027" || it.code == "KUML-UML-W028" } shouldBe true
            warnings.any { it.contains("holds no node") } shouldBe true
            warnings.any { it.contains("has no child node") } shouldBe true
        }

        test("a valid model gives only the warnings") {
            val warnings = mutableListOf<String>()
            val errors = StructuralPatchChecks.run(model = model(regionOfNode = "A.region.R", parent = "s"), warnings = warnings)
            errors.shouldBeEmpty()
            warnings.size shouldBe 1 // region Q holds no node
        }
    })
