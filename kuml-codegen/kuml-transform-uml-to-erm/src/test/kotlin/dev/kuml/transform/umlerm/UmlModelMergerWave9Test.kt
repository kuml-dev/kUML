package dev.kuml.transform.umlerm

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.erm.ErmProfileNames
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class UmlModelMergerWave9Test :
    FunSpec(body = {
        fun entity(
            id: String,
            name: String,
            starShorthand: Boolean,
        ) = UmlClass(
            id = id,
            name = name,
            attributes =
                listOf(
                    UmlProperty(
                        id = "$id-tags",
                        name = "tags",
                        type = UmlTypeRef(name = "String"),
                        multiplicity = Multiplicity(lower = 0, upper = null, starShorthand = starShorthand),
                    ),
                ),
            appliedStereotypes =
                listOf(
                    KumlStereotypeApplication(
                        profileNamespace = ErmProfileNames.NAMESPACE,
                        stereotypeName = ErmProfileNames.ENTITY,
                        tags = mapOf(ErmProfileNames.TAG_TABLE_NAME to TagValue.StringVal(name.lowercase())),
                    ),
                ),
        )

        test("star and range do not conflict and a substitution is remapped") {
            val first = entity(id = "a1", name = "Foo", starShorthand = true)
            val stub = entity(id = "b1", name = "Foo", starShorthand = false)
            val bar = entity(id = "b2", name = "Bar", starShorthand = false)
            val substitution = UmlSubstitution(id = "s", clientId = "b2", supplierId = "b1")
            val merged =
                UmlModelMerger.merge(
                    sources =
                        listOf(
                            UmlModelSource(
                                origin = "a",
                                diagram = KumlDiagram(name = "A", type = DiagramType.CLASS, elements = listOf(first)),
                            ),
                            UmlModelSource(
                                origin = "b",
                                diagram = KumlDiagram(name = "B", type = DiagramType.CLASS, elements = listOf(stub, bar, substitution)),
                            ),
                        ),
                )
            val foo = merged.elements.filterIsInstance<UmlClass>().single { it.name == "Foo" }
            foo.attributes
                .single()
                .multiplicity.starShorthand shouldBe true
            merged.elements
                .filterIsInstance<UmlSubstitution>()
                .single()
                .supplierId shouldBe foo.id
        }
    })
