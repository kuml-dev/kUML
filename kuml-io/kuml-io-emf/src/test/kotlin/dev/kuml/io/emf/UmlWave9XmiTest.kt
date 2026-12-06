package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempfile
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.eclipse.uml2.uml.Class as EmfClass

class UmlWave9XmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        test("substitution, derived flag and star multiplicity are exported") {
            val property =
                UmlProperty(
                    id = "A::x",
                    name = "x",
                    type = UmlTypeRef(name = "Int"),
                    multiplicity = Multiplicity(lower = 0, upper = null, starShorthand = true),
                    isDerived = true,
                )
            val model =
                KumlModel(
                    root =
                        KumlDiagram(
                            id = "d",
                            name = "d",
                            type = DiagramType.CLASS,
                            elements =
                                listOf(
                                    UmlClass(id = "A", name = "A", attributes = listOf(property)),
                                    UmlClass(id = "B", name = "B"),
                                    UmlSubstitution(id = "s", clientId = "A", supplierId = "B"),
                                    UmlSubstitution(id = "dangling", clientId = "A", supplierId = "Nowhere"),
                                ),
                        ),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val classes =
                UmlToEmfConverter()
                    .convert(model)
                    .ownedTypes
                    .filterIsInstance<EmfClass>()
                    .associateBy { it.name }
            val a = classes.getValue("A")
            val substitution = a.substitutions.single()
            substitution.substitutingClassifier shouldBe a
            substitution.contract shouldBe classes.getValue("B")
            val exported = a.ownedAttributes.single()
            exported.isDerived shouldBe true
            exported.lower shouldBe 0
            exported.upper shouldBe -1
        }

        test("substitution survives an XMI round trip and does not become a dependency") {
            val model =
                KumlModel(
                    root =
                        KumlDiagram(
                            id = "d",
                            name = "d",
                            type = DiagramType.CLASS,
                            elements =
                                listOf(
                                    UmlClass(id = "A", name = "A"),
                                    UmlClass(id = "B", name = "B"),
                                    UmlInterface(id = "I", name = "I"),
                                    UmlSubstitution(id = "s1", clientId = "A", supplierId = "B"),
                                    UmlSubstitution(id = "s2", clientId = "I", supplierId = "B"),
                                ),
                        ),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val file = tempfile(suffix = ".xmi")
            XmiWriter().write(emfModel = UmlToEmfConverter().convert(model), outputFile = file)
            val elements = (EmfToUmlConverter().convert(XmiReader().read(file)).root as KumlDiagram).elements

            elements.filterIsInstance<UmlSubstitution>().map { it.clientId to it.supplierId } shouldContainExactlyInAnyOrder
                listOf("A" to "B", "I" to "B")
            elements.filterIsInstance<UmlDependency>().shouldBeEmpty()
        }
    })
