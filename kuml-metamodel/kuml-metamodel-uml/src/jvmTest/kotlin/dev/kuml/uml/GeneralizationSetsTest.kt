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

        fun withMeta(
            vararg meta: Pair<String, String>,
            name: String = "kind",
            covering: Boolean = false,
            disjoint: Boolean = false,
        ) = UmlGeneralizationSet(
            id = "m",
            name = name,
            isCovering = covering,
            isDisjoint = disjoint,
            generalizationIds = listOf("g1"),
            metadata = meta.associate { it.first to KumlMetaValue.Text(it.second) },
        )
        val constraints = LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS

        test(name = "own constraint text is put in braces, kept when braced, and replaces the flags") {
            fun line(
                text: String?,
                covering: Boolean = false,
            ) = GeneralizationSets.labelLines(
                set = if (text == null) withMeta(covering = covering) else withMeta(constraints to text, covering = covering),
                powertypeName = null,
            )
            line(null) shouldBe listOf("kind")
            line("incomplete") shouldBe listOf("{incomplete}", "kind")
            line("disjoint, incomplete") shouldBe listOf("{disjoint, incomplete}", "kind")
            line("{incomplete}") shouldBe listOf("{incomplete}", "kind")
            line("{a} {b}") shouldBe listOf("{a} {b}", "kind")
            line("  x\u0007y ") shouldBe listOf("{x y}", "kind")
            line("", covering = true) shouldBe listOf("kind")
            line("{}") shouldBe listOf("kind")
            line("incomplete", covering = true) shouldBe listOf("{incomplete}", "kind")
        }

        test(name = "a long constraint text is shortened without losing the closing brace") {
            val line = GeneralizationSets.constraintLine(set = withMeta(constraints to "x".repeat(200)))!!
            line.length shouldBe GeneralizationSets.MAX_LABEL_NAME_CHARS
            line.first() shouldBe '{'
            line.last() shouldBe '}'
        }

        test(name = "power type text is joined without spaces and replaces the class name") {
            val text = LayoutMetaKeys.GENERALIZATION_SET_POWERTYPE_TEXT
            GeneralizationSets.labelLines(set = withMeta(text to "TreeSpecies"), powertypeName = "Other") shouldBe
                listOf("kind:TreeSpecies")
            GeneralizationSets.labelLines(set = withMeta(text to "TreeSpecies", name = ""), powertypeName = null) shouldBe
                listOf(":TreeSpecies")
            GeneralizationSets.labelLines(set = withMeta(text to "  "), powertypeName = "Cat") shouldBe listOf("kind : Cat")
        }

        test(name = "style perArrow never shares an arrowhead and member labels are cleaned") {
            val style = LayoutMetaKeys.GENERALIZATION_SET_STYLE
            val perArrow =
                withMeta(style to "perArrow").copy(
                    metadata =
                        withMeta(style to "perArrow").metadata + (LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(true)),
                )
            GeneralizationSets.isPerArrow(perArrow) shouldBe true
            GeneralizationSets.effectiveSharedTarget(set = perArrow, diagramMergeEdges = true) shouldBe false
            GeneralizationSets.isPerArrow(withMeta(style to "crossLine")) shouldBe false

            fun labelled(text: String?) =
                UmlGeneralization(
                    id = "g",
                    specificId = "a",
                    generalId = "b",
                    metadata = text?.let { mapOf(LayoutMetaKeys.GENERALIZATION_LABEL to KumlMetaValue.Text(it)) } ?: emptyMap(),
                )
            GeneralizationSets.memberLabel(labelled("x\ny")) shouldBe "x y"
            GeneralizationSets.memberLabel(labelled("  ")) shouldBe null
            GeneralizationSets.memberLabel(labelled(null)) shouldBe null
        }

        test(name = "UML-0036 style firstArrow is drawn per arrow but never shares an arrowhead") {
            val style = LayoutMetaKeys.GENERALIZATION_SET_STYLE
            val first =
                withMeta(style to "firstArrow").copy(
                    metadata = withMeta(style to "firstArrow").metadata + (LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(true)),
                )
            GeneralizationSets.isFirstArrow(first) shouldBe true
            GeneralizationSets.isPerArrow(first) shouldBe false
            GeneralizationSets.drawsPerArrow(first) shouldBe true
            GeneralizationSets.effectiveSharedTarget(set = first, diagramMergeEdges = true) shouldBe false
            GeneralizationSets.isFirstArrow(withMeta(style to "perArrow")) shouldBe false
        }

        test(name = "UML-0035 the constraint line comes first, the name line second") {
            GeneralizationSets.labelLines(set = set(id = "a", name = "n", covering = true, disjoint = true), powertypeName = null) shouldBe
                listOf("{complete, disjoint}", "n")
        }
    })
