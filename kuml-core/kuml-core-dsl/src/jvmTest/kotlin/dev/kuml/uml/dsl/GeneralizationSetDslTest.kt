package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.assertions.throwables.shouldThrow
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

        fun gen(
            device: String = "Device",
            body: UmlGeneralizationSetHost.(general: UmlClassifier, phone: UmlClassifier, tablet: UmlClassifier) -> Unit,
        ): KumlDiagram =
            classDiagram(name = "Devices") {
                val general = classOf(name = device)
                val phone = classOf(name = "Phone")
                val tablet = classOf(name = "Tablet")
                body(general, phone, tablet)
            }

        test(name = "style, constraints and powertypeText are written only when set") {
            val plain =
                gen {
                    general,
                    phone,
                    tablet,
                    ->
                    generalizationSet(name = "k") { generalization(specific = phone, general = general) }
                }
            plain.sets().single().metadata shouldBe emptyMap()
            val full =
                gen { general, phone, tablet ->
                    generalizationSet(
                        name = "k",
                        style = GeneralizationSetStyle.PER_ARROW,
                        constraints = "incomplete",
                        powertypeText = "TreeSpecies",
                    ) { generalization(specific = phone, general = general) }
                }
            val meta = full.sets().single().metadata
            meta[LayoutMetaKeys.GENERALIZATION_SET_STYLE] shouldBe KumlMetaValue.Text("perArrow")
            meta[LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS] shouldBe KumlMetaValue.Text("incomplete")
            meta[LayoutMetaKeys.GENERALIZATION_SET_POWERTYPE_TEXT] shouldBe KumlMetaValue.Text("TreeSpecies")
            meta.containsKey(LayoutMetaKeys.SHARED_TARGET) shouldBe false
        }

        test(name = "CROSS_LINE spells out separate arrowheads") {
            val meta =
                gen { general, phone, tablet ->
                    generalizationSet(name = "k", style = GeneralizationSetStyle.CROSS_LINE) {
                        generalization(specific = phone, general = general)
                    }
                }.sets().single().metadata
            meta[LayoutMetaKeys.GENERALIZATION_SET_STYLE] shouldBe KumlMetaValue.Text("crossLine")
            meta[LayoutMetaKeys.SHARED_TARGET] shouldBe KumlMetaValue.Flag(false)
        }

        test(name = "a style together with sharedTarget = true is rejected") {
            val perArrow =
                shouldThrow<IllegalArgumentException> {
                    gen { _, _, _ -> generalizationSet(name = "k", style = GeneralizationSetStyle.PER_ARROW, sharedTarget = true) }
                }
            perArrow.message shouldBe
                "generalizationSet 'k': style = PER_ARROW needs separate arrowheads; remove sharedTarget = true"
            val crossLine =
                shouldThrow<IllegalArgumentException> {
                    gen { _, _, _ -> generalizationSet(name = "k", style = GeneralizationSetStyle.CROSS_LINE, sharedTarget = true) }
                }
            crossLine.message shouldBe
                "generalizationSet 'k': style = CROSS_LINE draws a cross line and needs separate arrowheads; remove sharedTarget = true"
        }

        test(name = "a generalization label is written with and without a set, blank is ignored") {
            val diagram =
                gen { general, phone, tablet ->
                    val free = generalization(specific = phone, general = general, label = "is a")
                    free.metadata[LayoutMetaKeys.GENERALIZATION_LABEL] shouldBe KumlMetaValue.Text("is a")
                    generalizationSet(name = "k") {
                        generalization(specific = tablet, general = general, label = "x")
                        generalization(specific = phone, general = general, label = "  ", id = "blank")
                    }
                }
            val gens = diagram.elements.filterIsInstance<UmlGeneralization>()
            gens.map { it.metadata[LayoutMetaKeys.GENERALIZATION_LABEL] } shouldBe
                listOf(KumlMetaValue.Text("is a"), KumlMetaValue.Text("x"), null)
        }

        test(name = "the compiler printer writes the new arguments and the label") {
            val diagram =
                gen { general, phone, tablet ->
                    generalization(specific = phone, general = general, label = "free")
                    generalizationSet(
                        name = "k",
                        style = GeneralizationSetStyle.PER_ARROW,
                        constraints = "incomplete",
                        powertypeText = "T",
                    ) {
                        generalization(specific = tablet, general = general, label = "x")
                    }
                }
            val printed = UmlModelDslPrinter.print(diagram)
            printed shouldContain "generalization(specificId = \"Phone\", generalId = \"Device\", label = \"free\")"
            printed shouldContain
                "style = GeneralizationSetStyle.PER_ARROW, constraints = \"incomplete\", powertypeText = \"T\", id = "
            printed shouldContain "id = \"gen::Tablet-|>Device\", label = \"x\")"
        }

        test(name = "UML-0036 FIRST_ARROW is written as firstArrow, without shared target, and rejects sharedTarget = true") {
            val meta =
                gen { general, phone, _ ->
                    generalizationSet(name = "k", style = GeneralizationSetStyle.FIRST_ARROW) {
                        generalization(specific = phone, general = general, label = "own")
                    }
                }.sets().single().metadata
            meta[LayoutMetaKeys.GENERALIZATION_SET_STYLE] shouldBe KumlMetaValue.Text("firstArrow")
            meta.containsKey(LayoutMetaKeys.SHARED_TARGET) shouldBe false
            val error =
                shouldThrow<IllegalArgumentException> {
                    gen { _, _, _ -> generalizationSet(name = "k", style = GeneralizationSetStyle.FIRST_ARROW, sharedTarget = true) }
                }
            error.message shouldBe
                "generalizationSet 'k': style = FIRST_ARROW needs separate arrowheads; remove sharedTarget = true"
        }

        test(name = "UML-0036 the printers write FIRST_ARROW back") {
            val diagram =
                gen { general, phone, _ ->
                    generalizationSet(name = "k", style = GeneralizationSetStyle.FIRST_ARROW) {
                        generalization(specific = phone, general = general)
                    }
                }
            UmlModelDslPrinter.print(diagram) shouldContain "style = GeneralizationSetStyle.FIRST_ARROW"
        }

        test(name = "UML-0056 a generalization set declared in a package is a package member, its generalizations stay on the diagram") {
            val diagram =
                classDiagram(name = "Devices") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    `package`(name = "kinds") {
                        generalizationSet(name = "category", isCovering = true) {
                            generalization(specific = phone, general = device)
                        }
                    }
                }
            val pkg = diagram.elements.filterIsInstance<dev.kuml.uml.UmlPackage>().single()
            val set = pkg.members.filterIsInstance<UmlGeneralizationSet>().single()
            set.name shouldBe "category"
            set.generalizationIds shouldContainExactly listOf("gen::Phone-|>Device")
            diagram.sets() shouldBe emptyList()
            diagram.elements.filterIsInstance<UmlGeneralization>().size shouldBe 1
        }
    })
