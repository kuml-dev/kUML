package dev.kuml.ai.tools.patch.validation

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0082: E051 and E052 are errors in the AI patch path, W026 only a warning. */
class ActivityPartitionPatchChecksTest :
    FunSpec({
        fun model(
            weight: String?,
            members: List<String>,
        ) = AnyKumlModel.Uml(
            name = "t",
            elements =
                listOf(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        partitions = listOf(UmlActivityPartition(id = "A.P", name = "P"), UmlActivityPartition(id = "A.Q", name = "Q")),
                    ),
                    UmlActivityNode(id = "n", name = "n", kind = UmlActivityNodeKind.ACTION, partitionIds = members),
                ),
            relationships = listOf(UmlActivityEdge(id = "e", sourceId = "n", targetId = "n", weight = weight)),
        )

        test("an unknown partition and a bad weight are errors; an empty partition is a warning") {
            val warnings = mutableListOf<String>()
            val errors = StructuralPatchChecks.run(model = model(weight = "x", members = listOf("A.Nope")), warnings = warnings)
            errors.any { it.code == "KUML-UML-E051" } shouldBe true
            errors.any { it.code == "KUML-UML-E052" } shouldBe true
            errors.none { it.code == "KUML-UML-W026" } shouldBe true
            warnings.any { it.contains("holds no node") } shouldBe true
        }

        test("a valid model gives neither errors nor partition warnings except for the empty partition") {
            val warnings = mutableListOf<String>()
            val errors = StructuralPatchChecks.run(model = model(weight = "2", members = listOf("A.P")), warnings = warnings)
            errors.shouldBeEmpty()
            warnings.size shouldBe 1
        }
    })
