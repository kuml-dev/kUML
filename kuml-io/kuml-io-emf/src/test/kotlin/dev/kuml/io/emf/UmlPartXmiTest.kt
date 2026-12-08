package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.eclipse.uml2.uml.AggregationKind
import org.eclipse.uml2.uml.Class as EmfClass

class UmlPartXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        test("a part is exported as a composite owned attribute with its multiplicity") {
            val part =
                UmlPart(
                    id = "G::s",
                    name = "s",
                    type = UmlTypeRef(name = "Sensor"),
                    multiplicity = Multiplicity(lower = 0, upper = null),
                )
            val model =
                KumlModel(
                    root =
                        KumlDiagram(
                            id = "d",
                            name = "d",
                            type = DiagramType.COMPOSITE_STRUCTURE,
                            elements =
                                listOf(
                                    UmlClass(id = "G", name = "G", parts = listOf(part)),
                                    UmlClass(id = "Sensor", name = "Sensor"),
                                ),
                        ),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val attribute =
                UmlToEmfConverter()
                    .convert(model)
                    .ownedTypes
                    .filterIsInstance<EmfClass>()
                    .first { it.name == "G" }
                    .ownedAttributes
                    .single()
            attribute.name shouldBe "s"
            attribute.aggregation shouldBe AggregationKind.COMPOSITE_LITERAL
            attribute.lower shouldBe 0
            attribute.upper shouldBe -1
            attribute.type.name shouldBe "Sensor"
        }
    })
