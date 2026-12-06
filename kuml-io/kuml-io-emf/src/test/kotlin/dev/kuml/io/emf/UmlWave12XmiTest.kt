package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.eclipse.uml2.uml.LiteralString
import org.eclipse.uml2.uml.OpaqueExpression
import java.io.File
import org.eclipse.uml2.uml.Class as EmfClass

/** UML-0026 (symbolic bounds as OpaqueExpression) and UML-0032 (unspecified visibility) in XMI. */
class UmlWave12XmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun model(vararg elements: dev.kuml.core.model.KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun prop(
            name: String,
            multiplicity: Multiplicity,
            visibility: Visibility = Visibility.PRIVATE,
        ) = UmlProperty(id = "A::$name", name = name, visibility = visibility, type = UmlTypeRef(name = "Int"), multiplicity = multiplicity)

        fun roundTrip(model: KumlModel): KumlModel {
            val file = File.createTempFile("kuml-wave12", ".xmi")
            try {
                XmiExporter().export(model = model, outputFile = file)
                return XmiImporter().import(file)
            } finally {
                file.delete()
            }
        }

        fun attributes(model: KumlModel) =
            (model.root as KumlDiagram)
                .elements
                .filterIsInstance<UmlClass>()
                .single()
                .attributes

        val bounds =
            listOf(
                Multiplicity(lower = 0, upper = null, upperSymbol = "k"),
                Multiplicity(lower = 0, upper = null, lowerSymbol = "n+1", upperSymbol = "n+1"),
                Multiplicity(lower = 0, upper = null, lowerSymbol = "k"),
                Multiplicity(lower = 0, upper = 5, lowerSymbol = "k"),
                Multiplicity(lower = 2, upper = null, upperSymbol = "k"),
            )

        test("symbolic bounds are exported as OpaqueExpression, numeric bounds as before") {
            val emf =
                UmlToEmfConverter().convert(
                    model(
                        UmlClass(
                            id = "A",
                            name = "A",
                            attributes = listOf(prop("sym", bounds[0]), prop("num", Multiplicity(lower = 1, upper = 3))),
                        ),
                    ),
                )
            val attrs =
                emf.ownedTypes
                    .filterIsInstance<EmfClass>()
                    .single()
                    .ownedAttributes
            val sym = attrs.first { it.name == "sym" }
            (sym.upperValue as OpaqueExpression).bodies shouldBe listOf("k")
            sym.lower shouldBe 0
            val num = attrs.first { it.name == "num" }
            num.lower shouldBe 1
            num.upper shouldBe 3
        }

        test("symbolic bounds survive an XMI round trip") {
            val original = bounds.mapIndexed { i, m -> prop("p$i", m) }
            val result = attributes(roundTrip(model(UmlClass(id = "A", name = "A", attributes = original))))
            result.map { it.multiplicity } shouldBe bounds
        }

        test("numeric multiplicities are unchanged by a round trip") {
            val numeric =
                listOf(
                    Multiplicity(),
                    Multiplicity(lower = 0, upper = null),
                    Multiplicity(lower = 1, upper = null),
                    Multiplicity(lower = 2, upper = 5),
                )
            val original = numeric.mapIndexed { i, m -> prop("p$i", m) }
            attributes(roundTrip(model(UmlClass(id = "A", name = "A", attributes = original)))).map { it.multiplicity } shouldBe numeric
        }

        test("an association end keeps a symbolic bound") {
            val a = UmlClass(id = "A", name = "A")
            val b = UmlClass(id = "B", name = "B")
            val assoc =
                UmlAssociation(
                    id = "ab",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A", role = "a"),
                            UmlAssociationEnd(typeId = "B", role = "b", multiplicity = bounds[0]),
                        ),
                )
            val diagram = roundTrip(model(a, b, assoc)).root as KumlDiagram
            diagram.elements
                .filterIsInstance<UmlAssociation>()
                .single()
                .ends
                .map { it.multiplicity.upperSymbol } shouldBe listOf(null, "k")
        }

        test("an imported LiteralString bound becomes a symbol; an invalid one falls back to the numeric default") {
            val emf = UmlToEmfConverter().convert(model(UmlClass(id = "A", name = "A", attributes = listOf(prop("p", Multiplicity())))))
            val attr =
                emf.ownedTypes
                    .filterIsInstance<EmfClass>()
                    .single()
                    .ownedAttributes
                    .single()
            attr.upperValue =
                org.eclipse.uml2.uml.UMLFactory.eINSTANCE
                    .createLiteralString()
                    .also { (it as LiteralString).value = "m" }
            var imported = attributes(EmfToUmlConverter().convert(emf)).single().multiplicity
            imported.upperSymbol shouldBe "m"
            imported.upper shouldBe null

            attr.upperValue =
                org.eclipse.uml2.uml.UMLFactory.eINSTANCE
                    .createOpaqueExpression()
                    .also { it.bodies.add("x".repeat(200)) }
            imported = attributes(EmfToUmlConverter().convert(emf)).single().multiplicity
            imported.upperSymbol shouldBe null
        }

        test("markup characters in a symbol stay valid XML in the XMI") {
            val file = File.createTempFile("kuml-wave12", ".xmi")
            try {
                val m = Multiplicity(lower = 0, upper = null, upperSymbol = "a<b&\"c")
                XmiExporter().export(
                    model = model(UmlClass(id = "A", name = "A", attributes = listOf(prop("p", m)))),
                    outputFile = file,
                )
                file.readText() shouldNotContain "a<b"
                (XmiImporter().import(file).root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlClass>()
                    .single()
                    .attributes
                    .single()
                    .multiplicity shouldBe m
            } finally {
                file.delete()
            }
        }

        test("an unspecified visibility is exported unset and re-imported as the EMF default (public); no round trip") {
            val cls =
                UmlClass(
                    id = "A",
                    name = "A",
                    attributes =
                        listOf(
                            prop("u", Multiplicity(), Visibility.UNSPECIFIED),
                            prop("v", Multiplicity(), Visibility.PRIVATE),
                        ),
                    operations = listOf(UmlOperation(id = "A::op", name = "op", visibility = Visibility.UNSPECIFIED)),
                )
            val emf = UmlToEmfConverter().convert(model(cls))
            val attrs =
                emf.ownedTypes
                    .filterIsInstance<EmfClass>()
                    .single()
                    .ownedAttributes
            attrs.first { it.name == "u" }.eIsSet(org.eclipse.uml2.uml.UMLPackage.Literals.NAMED_ELEMENT__VISIBILITY) shouldBe false
            attrs.first { it.name == "v" }.eIsSet(org.eclipse.uml2.uml.UMLPackage.Literals.NAMED_ELEMENT__VISIBILITY) shouldBe true

            val back = roundTrip(model(cls))
            val result = (back.root as KumlDiagram).elements.filterIsInstance<UmlClass>().single()
            // documented behaviour: UNSPECIFIED comes back as the EMF default, not as UNSPECIFIED
            result.attributes.first { it.name == "u" }.visibility shouldBe Visibility.PUBLIC
            result.attributes.first { it.name == "v" }.visibility shouldBe Visibility.PRIVATE
            result.operations.single().visibility shouldBe Visibility.PUBLIC
        }

        test("the exported XMI of an unspecified visibility has no visibility attribute on that element") {
            val file = File.createTempFile("kuml-wave12", ".xmi")
            try {
                XmiExporter().export(
                    model =
                        model(UmlClass(id = "A", name = "A", visibility = Visibility.UNSPECIFIED)),
                    outputFile = file,
                )
                file.readText() shouldContain "A"
                file.readText() shouldNotContain "visibility=\"UNSPECIFIED\""
            } finally {
                file.delete()
            }
        }
    })
