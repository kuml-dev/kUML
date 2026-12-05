package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class GeneralizationSetsTest :
    FunSpec(body = {
        fun set(
            id: String,
            members: List<String> = listOf("g1"),
            shared: Boolean? = null,
            name: String = "",
            covering: Boolean = false,
            disjoint: Boolean = false,
        ) = UmlGeneralizationSet(
            id = id,
            name = name,
            isCovering = covering,
            isDisjoint = disjoint,
            generalizationIds = members,
            metadata = shared?.let { mapOf(LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(it)) } ?: emptyMap(),
        )
        val generalizations = mapOf("g1" to UmlGeneralization(id = "g1", specificId = "Phone", generalId = "Device"))

        test(name = "shared target inherits mergeEdges and an own flag wins") {
            GeneralizationSets.effectiveSharedTarget(set = set(id = "a"), diagramMergeEdges = true) shouldBe true
            GeneralizationSets.effectiveSharedTarget(set = set(id = "a"), diagramMergeEdges = false) shouldBe false
            GeneralizationSets.effectiveSharedTarget(set = set(id = "a", shared = false), diagramMergeEdges = true) shouldBe false
            GeneralizationSets.effectiveSharedTarget(set = set(id = "a", shared = true), diagramMergeEdges = false) shouldBe true
        }

        test(name = "the first shared set decides, otherwise the first set; unknown members are skipped") {
            val mixed =
                GeneralizationSets.decidingSetByGeneralization(
                    sets = listOf(set(id = "a", shared = false), set(id = "b", shared = true), set(id = "c", shared = true)),
                    generalizations = generalizations,
                    diagramMergeEdges = false,
                )
            mixed.getValue("g1").first.id shouldBe "b"
            mixed.getValue("g1").second shouldBe true
            val separate =
                GeneralizationSets.decidingSetByGeneralization(
                    sets = listOf(set(id = "a", members = listOf("g1", "nope")), set(id = "b")),
                    generalizations = generalizations,
                    diagramMergeEdges = false,
                )
            separate.keys shouldBe setOf("g1")
            separate.getValue("g1").first.id shouldBe "a"
        }

        test(name = "label lines cover name, power type and the four constraint pairs") {
            GeneralizationSets.labelLines(set = set(id = "a"), powertypeName = null) shouldBe emptyList()
            GeneralizationSets.labelLines(set = set(id = "a", name = "category"), powertypeName = null) shouldBe listOf("category")
            GeneralizationSets.labelLines(set = set(id = "a"), powertypeName = "DeviceCategory") shouldBe listOf(": DeviceCategory")
            GeneralizationSets.labelLines(set = set(id = "a", name = "category"), powertypeName = "DeviceCategory") shouldBe
                listOf("category : DeviceCategory")
            GeneralizationSets.labelLines(set = set(id = "a", covering = true, disjoint = true), powertypeName = null) shouldBe
                listOf("{complete, disjoint}")
            GeneralizationSets.labelLines(set = set(id = "a", covering = true), powertypeName = null) shouldBe
                listOf("{complete, overlapping}")
            GeneralizationSets.labelLines(set = set(id = "a", disjoint = true), powertypeName = null) shouldBe
                listOf("{incomplete, disjoint}")
        }

        test(name = "label names are cut and control characters removed") {
            GeneralizationSets.labelLines(set = set(id = "a", name = "x".repeat(500)), powertypeName = null).single().length shouldBe 120
            GeneralizationSets.labelLines(set = set(id = "a", name = "a\nb"), powertypeName = null) shouldBe listOf("a b")
        }

        test(name = "generalizations inside packages are found") {
            val inside = UmlGeneralization(id = "g2", specificId = "Tablet", generalId = "Device")
            GeneralizationSets.generalizationsById(listOf(inside)).keys shouldBe setOf("g2")
        }
    })
