package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class GeneralizationSetDslTest :
    FunSpec(body = {
        fun KumlDiagram.sets() = elements.filterIsInstance<UmlGeneralizationSet>()

        test(name = "block declares members once and include dedupes in first-mention order") {
            val diagram =
                classDiagram(name = "Devices") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    val category = classOf(name = "DeviceCategory")
                    val earlier = generalization(specific = tablet, general = device)
                    generalizationSet(name = "category", isCovering = true, powertype = category, sharedTarget = true) {
                        val phoneGen = generalization(specific = phone, general = device)
                        include(generalization = earlier)
                        include(generalizationId = phoneGen.id)
                    }
                }
            val set = diagram.sets().single()
            set.id shouldBe "gset::Device::category"
            set.powertypeId shouldBe "DeviceCategory"
            set.generalizationIds shouldContainExactly listOf("gen::Phone-|>Device", "gen::Tablet-|>Device")
            set.metadata[LayoutMetaKeys.SHARED_TARGET] shouldBe KumlMetaValue.Flag(true)
            diagram.elements.filterIsInstance<UmlGeneralization>().size shouldBe 2
        }

        test(name = "same names are disambiguated, unnamed sets use the index, no sharedTarget means no metadata") {
            val diagram =
                classDiagram(name = "Devices") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val gen = generalization(specific = phone, general = device)
                    generalizationSet(name = "x") { include(generalization = gen) }
                    generalizationSet(name = "x") { include(generalization = gen) }
                    generalizationSet { include(generalization = gen) }
                    generalizationSet(name = "free", powertypeId = "Missing")
                }
            diagram.sets().map { it.id } shouldContainExactly
                listOf("gset::Device::x", "gset::Device::x~2", "gset::Device::3", "gset::_::free")
            diagram.sets().first().metadata shouldBe emptyMap()
            diagram.sets().last().powertypeId shouldBe "Missing"
        }

        test(name = "sets work in a model scope") {
            val model =
                umlModel(name = "Devices") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalizationSet(name = "kind") { generalization(specific = phone, general = device) }
                }
            (model.root as KumlDiagram)
                .sets()
                .single()
                .generalizationIds.size shouldBe 1
        }

        test(name = "compiler printer writes members into the first set and include everywhere else") {
            val diagram =
                classDiagram(name = "Devices") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val laptop = classOf(name = "Laptop")
                    generalization(specific = laptop, general = device)
                    val first =
                        generalizationSet(name = "a", isDisjoint = true, sharedTarget = false) {
                            generalization(specific = phone, general = device)
                        }
                    generalizationSet(name = "b") {
                        include(generalizationId = first.generalizationIds.single())
                        include(generalizationId = "unknown")
                    }
                }
            val printed = UmlModelDslPrinter.print(diagram)
            printed shouldContain "generalization(specificId = \"Laptop\", generalId = \"Device\")"
            printed shouldContain "generalizationSet(name = \"a\", isDisjoint = true, sharedTarget = false, id = \"gset::Device::a\")"
            printed shouldContain
                "        generalization(specificId = \"Phone\", generalId = \"Device\", id = \"gen::Phone-|>Device\")"
            printed shouldContain "include(generalizationId = \"gen::Phone-|>Device\")"
            printed shouldContain "include(generalizationId = \"unknown\")"
            printed.lines().count { "specificId = \"Phone\"" in it } shouldBe 1
        }
    })
