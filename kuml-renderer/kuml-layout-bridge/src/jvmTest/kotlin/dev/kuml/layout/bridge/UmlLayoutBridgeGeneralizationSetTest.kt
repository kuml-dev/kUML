package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.layout.EdgeHints
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe

class UmlLayoutBridgeGeneralizationSetTest :
    FunSpec(body = {
        fun flag(value: Boolean?) = value?.let { mapOf(LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(it)) } ?: emptyMap()

        fun diagram(
            first: Boolean?,
            second: Boolean?,
            merge: Boolean? = null,
        ): KumlDiagram =
            KumlDiagram(
                name = "Devices",
                type = DiagramType.CLASS,
                elements =
                    listOf(
                        UmlClass(id = "Device", name = "Device"),
                        UmlClass(id = "Phone", name = "Phone"),
                        UmlClass(id = "Tablet", name = "Tablet"),
                        UmlGeneralization(id = "inSet", specificId = "Phone", generalId = "Device"),
                        UmlGeneralization(id = "free", specificId = "Tablet", generalId = "Device"),
                        UmlAssociation(
                            id = "assoc",
                            ends = listOf(UmlAssociationEnd(typeId = "Phone"), UmlAssociationEnd(typeId = "Device")),
                        ),
                        UmlGeneralizationSet(id = "A", generalizationIds = listOf("inSet"), metadata = flag(value = first)),
                        UmlGeneralizationSet(id = "B", generalizationIds = listOf("inSet"), metadata = flag(value = second)),
                    ),
                metadata = merge?.let { mapOf(LayoutMetaKeys.MERGE_EDGES to KumlMetaValue.Flag(it)) } ?: emptyMap(),
            )

        fun hints(d: KumlDiagram): Map<String, EdgeHints> =
            UmlLayoutBridge.toLayoutGraph(diagram = d).edges.associate { it.id.value to it.hints }

        test(name = "a set is no node") {
            val ids = UmlLayoutBridge.toLayoutGraph(diagram = diagram(first = true, second = null)).nodes.map { it.id.value }
            ids shouldNotContain "A"
            ids shouldNotContain "B"
        }

        test(name = "members get the set key, others keep the old key, associations stay alone") {
            val result = hints(d = diagram(first = true, second = null))
            result.getValue("inSet") shouldBe EdgeHints(bundleKey = "gset:A", bundleAlways = true)
            result.getValue("free") shouldBe EdgeHints(bundleKey = EdgeHints.BUNDLE_GENERALIZATION)
            result.getValue("assoc") shouldBe EdgeHints(bundleKey = EdgeHints.BUNDLE_NONE)
        }

        test(name = "without a shared arrowhead the member stays alone, mergeEdges is inherited, a shared set wins") {
            hints(d = diagram(first = false, second = false)).getValue("inSet") shouldBe EdgeHints(bundleKey = EdgeHints.BUNDLE_NONE)
            hints(d = diagram(first = null, second = null)).getValue("inSet") shouldBe EdgeHints(bundleKey = EdgeHints.BUNDLE_NONE)
            hints(d = diagram(first = null, second = null, merge = true)).getValue("inSet").bundleKey shouldBe "gset:A"
            hints(d = diagram(first = false, second = true)).getValue("inSet").bundleKey shouldBe "gset:B"
        }

        test(name = "a per-arrow set never bundles its members, even with mergeEdges or a stray sharedTarget flag") {
            val perArrow =
                diagram(first = true, second = null, merge = true).let { d ->
                    d.copy(
                        elements =
                            d.elements.map {
                                if (it is UmlGeneralizationSet && it.id == "A") {
                                    it.copy(
                                        metadata =
                                            it.metadata + (LayoutMetaKeys.GENERALIZATION_SET_STYLE to KumlMetaValue.Text("perArrow")),
                                    )
                                } else {
                                    it
                                }
                            },
                    )
                }
            // "A" no longer shares; "B" follows mergeEdges and now decides.
            hints(d = perArrow).getValue("inSet").bundleKey shouldBe "gset:B"
        }
    })
