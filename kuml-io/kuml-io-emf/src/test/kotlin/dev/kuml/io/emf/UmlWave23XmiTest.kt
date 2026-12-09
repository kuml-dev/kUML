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
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlRealization
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.io.File

/** UML conformance wave 23: XMI round trips of the small findings. */
class UmlWave23XmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(
            type: DiagramType,
            vararg elements: KumlElement,
        ) = KumlModel(
            root = KumlDiagram(id = "d", name = "d", type = type, elements = elements.toList()),
            language = ModelingLanguage.UML,
            level = ModelLevel.PIM,
            name = "m",
        )

        /** Export to a file, return its text and the imported model's elements. */
        fun roundTrip(model: KumlModel): Pair<String, List<KumlElement>> {
            val file = File.createTempFile("kuml-wave23-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            val imported = XmiImporter().import(file).root as KumlDiagram
            return file.readText() to imported.elements
        }

        test(name = "UML-0056 a generalization set that is a package member is exported (flat) and imported") {
            val set = UmlGeneralizationSet(id = "s", name = "kind", isCovering = true, generalizationIds = listOf("g"))
            val (text, elements) =
                roundTrip(
                    modelOf(
                        DiagramType.CLASS,
                        UmlClass(id = "Device", name = "Device"),
                        UmlClass(id = "Phone", name = "Phone"),
                        UmlGeneralization(id = "g", specificId = "Phone", generalId = "Device"),
                        UmlPackage(id = "p", name = "p", members = listOf(set)),
                    ),
                )
            text.contains("GeneralizationSet") shouldBe true
            val imported = elements.filterIsInstance<UmlGeneralizationSet>().single()
            imported.name shouldBe "kind"
            imported.isCovering shouldBe true
            imported.generalizationIds shouldContainExactly listOf(elements.filterIsInstance<UmlGeneralization>().single().id)
        }

        test(name = "UML-0054 an instance of two classifiers with a multi-valued slot round-trips through XMI") {
            val bob =
                UmlInstanceSpecification(
                    id = "bob",
                    name = "bob",
                    classifierIds = listOf("Person", "Employee"),
                    classifierNames = listOf("Person", "Employee"),
                    slots =
                        listOf(
                            UmlSlot(
                                definingFeatureId = "Person.phone",
                                featureName = "phone",
                                values = listOf(UmlInstanceValue.Literal("1"), UmlInstanceValue.Literal("2")),
                                featureType = "String",
                            ),
                        ),
                )
            val (_, elements) = roundTrip(modelOf(DiagramType.OBJECT, bob))
            val imported = elements.filterIsInstance<UmlInstanceSpecification>().single()
            imported.classifierNames shouldContainExactly listOf("Person", "Employee")
            imported.slots.single().featureName shouldBe "phone"
            imported.slots.single().values shouldContainExactly listOf(UmlInstanceValue.Literal("1"), UmlInstanceValue.Literal("2"))
        }

        test(name = "UML-0054 an instance without classifier survives XMI") {
            val (_, elements) = roundTrip(modelOf(DiagramType.OBJECT, UmlInstanceSpecification(id = "x", name = "x")))
            val imported = elements.filterIsInstance<UmlInstanceSpecification>().single()
            imported.classifierIds shouldBe emptyList()
        }

        test(name = "UML-0046 a general realization is exported as uml:Realization and imported as UmlRealization") {
            val (text, elements) =
                roundTrip(
                    modelOf(
                        DiagramType.CLASS,
                        UmlClass(id = "Order", name = "Order"),
                        UmlClass(id = "Component", name = "Component"),
                        UmlRealization(id = "r", clientId = "Order", supplierId = "Component"),
                    ),
                )
            text.contains("uml:Realization") shouldBe true
            text.contains("InterfaceRealization") shouldBe false
            val real = elements.filterIsInstance<UmlRealization>().single()
            real.clientId shouldBe "Order"
            real.supplierId shouldBe "Component"
            elements.filterIsInstance<dev.kuml.uml.UmlDependency>() shouldBe emptyList()
        }

        test(name = "UML-0053 a ternary association keeps all three ends through XMI") {
            val (_, elements) =
                roundTrip(
                    modelOf(
                        DiagramType.CLASS,
                        UmlClass(id = "Student", name = "Student"),
                        UmlClass(id = "Course", name = "Course"),
                        UmlClass(id = "Term", name = "Term"),
                        UmlAssociation(
                            id = "enrol",
                            name = "Enrolment",
                            ends =
                                listOf(
                                    UmlAssociationEnd(
                                        typeId = "Student",
                                        role = "learner",
                                        multiplicity = dev.kuml.uml.Multiplicity(lower = 0, upper = null),
                                        multiplicityExplicit = true,
                                    ),
                                    UmlAssociationEnd(typeId = "Course", navigable = false),
                                    UmlAssociationEnd(typeId = "Term"),
                                ),
                        ),
                    ),
                )
            val association = elements.filterIsInstance<UmlAssociation>().single()
            association.id shouldBe "enrol"
            association.ends.map { it.typeId } shouldContainExactly listOf("Student", "Course", "Term")
            association.ends[0].role shouldBe "learner"
            association.ends[0].multiplicity shouldBe dev.kuml.uml.Multiplicity(lower = 0, upper = null)
            association.ends[1].navigable shouldBe false
        }

        test(name = "UML-0042 constraining classifiers by ID and allowSubstitutable survive XMI") {
            val (_, elements) =
                roundTrip(
                    modelOf(
                        DiagramType.CLASS,
                        UmlClass(id = "Shape", name = "Shape"),
                        UmlClass(id = "Named", name = "Named"),
                        UmlClass(
                            id = "Box",
                            name = "Box",
                            templateParameters =
                                listOf(
                                    dev.kuml.uml.UmlTemplateParameter(
                                        name = "T",
                                        constrainingType = "Shape, Named",
                                        allowSubstitutable = false,
                                        constrainingClassifierIds = listOf("Shape", "Named"),
                                    ),
                                ),
                        ),
                    ),
                )
            val parameter =
                elements
                    .filterIsInstance<UmlClass>()
                    .first { it.name == "Box" }
                    .templateParameters
                    .single()
            parameter.allowSubstitutable shouldBe false
            parameter.constrainingClassifierIds.size shouldBe 2
            parameter.constrainingType shouldBe "Shape, Named"
        }

        test(name = "UML-0044 redefined classifier, property and operation survive XMI as references") {
            val (_, elements) =
                roundTrip(
                    modelOf(
                        DiagramType.CLASS,
                        UmlClass(
                            id = "Base",
                            name = "Base",
                            attributes = listOf(UmlProperty(id = "Base.x", name = "x", type = UmlTypeRef(name = "Integer"))),
                            operations = listOf(UmlOperation(id = "Base.run", name = "run")),
                        ),
                        UmlClass(
                            id = "Sub",
                            name = "Sub",
                            redefinedClassifierIds = listOf("Base"),
                            attributes =
                                listOf(
                                    UmlProperty(
                                        id = "Sub.x",
                                        name = "x",
                                        type = UmlTypeRef(name = "Integer"),
                                        redefinedPropertyId = "Base.x",
                                    ),
                                ),
                            operations =
                                listOf(
                                    UmlOperation(
                                        id = "Sub.run",
                                        name = "run",
                                        redefinedOperations = listOf("run"),
                                        redefinedOperationIds = listOf("Base.run"),
                                    ),
                                ),
                        ),
                    ),
                )
            val sub = elements.filterIsInstance<UmlClass>().first { it.name == "Sub" }
            sub.redefinedClassifierIds shouldBe listOf("Base")
            sub.attributes.single().redefinedPropertyId shouldBe "Base.x"
            sub.operations.single().redefinedOperationIds shouldBe listOf("Base.run")
            sub.operations.single().redefinedOperations shouldBe listOf("run")
        }
    })
