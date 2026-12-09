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
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.eclipse.uml2.uml.Association
import java.io.File

/** UML-0051: association-end qualifiers travel as `ownedQualifier`, in order, with their types, and never become attributes. */
class UmlQualifierXmiTest :
    FunSpec({
        beforeSpec { EmfBootstrap.init() }

        fun model(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "D", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "M",
            )

        fun q(
            name: String,
            type: UmlTypeRef,
        ) = UmlProperty(id = "e-q-$name", name = name, type = type)

        val bank = UmlClass(id = "Bank", name = "Bank")
        val person = UmlClass(id = "Person", name = "Person")

        fun assoc(owned: Boolean) =
            UmlAssociation(
                id = "e",
                name = "e",
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = "Bank", role = "bank"),
                        UmlAssociationEnd(
                            typeId = "Person",
                            role = "person",
                            ownedByClassifier = owned,
                            qualifiers =
                                listOf(
                                    q("accountNumber", UmlTypeRef(name = "Int")),
                                    q("owner", UmlTypeRef(name = "Person", referencedId = "Person")),
                                ),
                        ),
                    ),
            )

        for (owned in listOf(false, true)) {
            test("qualifiers keep order and types through the converters, owned=$owned") {
                val emf = UmlToEmfConverter().convert(model(bank, person, assoc(owned)))
                val association = emf.ownedTypes.filterIsInstance<Association>().single()
                association.memberEnds[1].qualifiers.map { it.name } shouldBe listOf("accountNumber", "owner")
                association.memberEnds[0].qualifiers.shouldBeEmpty()

                val diagram = EmfToUmlConverter().convert(emf).root as KumlDiagram
                val end =
                    diagram.elements
                        .filterIsInstance<UmlAssociation>()
                        .single()
                        .ends[1]
                end.qualifiers.map { it.name } shouldBe listOf("accountNumber", "owner")
                end.qualifiers.map { it.type.name } shouldBe listOf("Int", "Person")
                diagram.elements
                    .filterIsInstance<UmlClass>()
                    .flatMap { it.attributes }
                    .map { it.name }
                    .forEach { it shouldBe "bank" }
            }
        }

        test("the XMI file contains ownedQualifier and survives a round trip") {
            val file = File.createTempFile("kuml-qualifier", ".xmi")
            try {
                XmiExporter().export(model = model(bank, person, assoc(owned = false)), outputFile = file)
                file.readText() shouldContain "<qualifier"
                val end =
                    (XmiImporter().import(file).root as KumlDiagram)
                        .elements
                        .filterIsInstance<UmlAssociation>()
                        .single()
                        .ends[1]
                end.qualifiers.map { it.name } shouldBe listOf("accountNumber", "owner")
            } finally {
                file.delete()
            }
        }
    })
