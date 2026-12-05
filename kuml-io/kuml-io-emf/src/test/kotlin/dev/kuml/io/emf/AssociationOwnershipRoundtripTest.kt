package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInterface
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.eclipse.uml2.uml.Association
import java.io.File
import org.eclipse.uml2.uml.Class as EmfClass
import org.eclipse.uml2.uml.Interface as EmfInterface

class AssociationOwnershipRoundtripTest :
    FunSpec({
        beforeSpec { EmfBootstrap.init() }

        fun model(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "D", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "M",
            )

        fun assoc(
            first: Boolean,
            second: Boolean,
            source: String = "A",
        ) = UmlAssociation(
            id = "ab",
            name = "ab",
            ends =
                listOf(
                    UmlAssociationEnd(typeId = source, role = "x", ownedByClassifier = first),
                    UmlAssociationEnd(typeId = "B", role = "y", ownedByClassifier = second),
                ),
        )

        val a = UmlClass(id = "A", name = "A")
        val b = UmlClass(id = "B", name = "B")

        for (first in listOf(false, true)) {
            for (second in listOf(false, true)) {
                test("flags $first/$second keep order and owner, without duplicate attributes") {
                    val emf = UmlToEmfConverter().convert(model(a, b, assoc(first, second)))
                    val association = emf.ownedTypes.filterIsInstance<Association>().single()
                    association.memberEnds.map { it.name } shouldBe listOf("x", "y")
                    association.memberEnds.map { (it.owner as? EmfClass)?.name } shouldBe
                        listOf(if (first) "B" else null, if (second) "A" else null)

                    val diagram = EmfToUmlConverter().convert(emf).root as KumlDiagram
                    val ends =
                        diagram.elements
                            .filterIsInstance<UmlAssociation>()
                            .single()
                            .ends
                    ends.map { it.role } shouldBe listOf("x", "y")
                    ends.map { it.ownedByClassifier } shouldBe listOf(first, second)
                    diagram.elements
                        .filterIsInstance<UmlClass>()
                        .flatMap { it.attributes }
                        .shouldBeEmpty()
                }
            }
        }

        test("an interface can own an end") {
            val i = UmlInterface(id = "I", name = "I")
            val emf = UmlToEmfConverter().convert(model(i, b, assoc(first = false, second = true, source = "I")))
            val association = emf.ownedTypes.filterIsInstance<Association>().single()
            (association.memberEnds[1].owner as EmfInterface).name shouldBe "I"
            val diagram = EmfToUmlConverter().convert(emf).root as KumlDiagram
            diagram.elements
                .filterIsInstance<UmlInterface>()
                .single()
                .attributes
                .shouldBeEmpty()
        }

        test("ownership survives an XMI file round trip") {
            val file = File.createTempFile("kuml-ownership", ".xmi")
            try {
                XmiExporter().export(model = model(a, b, assoc(first = true, second = false)), outputFile = file)
                val diagram = XmiImporter().import(file).root as KumlDiagram
                diagram.elements
                    .filterIsInstance<UmlAssociation>()
                    .single()
                    .ends
                    .map { it.ownedByClassifier } shouldBe listOf(true, false)
            } finally {
                file.delete()
            }
        }
    })
