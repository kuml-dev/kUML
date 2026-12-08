package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.eclipse.uml2.uml.AggregationKind
import org.eclipse.uml2.uml.UMLFactory
import java.io.File
import org.eclipse.uml2.uml.Class as EmfClass

class UmlWave21XmiTest :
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
        fun roundTrip(model: KumlModel): Triple<String, List<KumlElement>, KumlDiagram> {
            val file = File.createTempFile("kuml-wave21-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            val imported = XmiImporter().import(file).root as KumlDiagram
            return Triple(file.readText(), imported.elements, imported)
        }

        fun prop(
            owner: String,
            name: String,
            type: String,
        ) = UmlProperty(id = "$owner.$name", name = name, type = UmlTypeRef(name = type))

        // ── UML-0060 ───────────────────────────────────────────────────────────

        context("generalization sets (UML-0060)") {
            val base =
                arrayOf<KumlElement>(
                    UmlClass(id = "S", name = "Shape"),
                    UmlClass(id = "A", name = "Circle"),
                    UmlClass(id = "B", name = "Square"),
                    UmlClass(id = "K", name = "ShapeKind"),
                    UmlGeneralization(id = "g1", specificId = "A", generalId = "S"),
                    UmlGeneralization(id = "g2", specificId = "B", generalId = "S"),
                )

            test("a set keeps name, covering, disjoint, power type and members across export and import") {
                val set =
                    UmlGeneralizationSet(
                        id = "s1",
                        name = "form",
                        isCovering = true,
                        isDisjoint = true,
                        powertypeId = "K",
                        generalizationIds = listOf("g1", "g2"),
                    )
                val (xml, elements, diagram) = roundTrip(modelOf(DiagramType.CLASS, *base, set))
                xml shouldContain "uml:GeneralizationSet"
                xml shouldContain "xmi:id=\"g1\""
                diagram.type shouldBe DiagramType.CLASS
                val imported = elements.filterIsInstance<UmlGeneralizationSet>().single()
                imported.id shouldBe "s1"
                imported.name shouldBe "form"
                imported.isCovering shouldBe true
                imported.isDisjoint shouldBe true
                imported.powertypeId shouldBe "K"
                imported.generalizationIds shouldContainExactly listOf("g1", "g2")
                elements.filterIsInstance<UmlGeneralization>().map { it.id } shouldContainExactly listOf("g1", "g2")
            }

            test("an unknown member is left out with a warning, two sets may share a generalization") {
                val first = UmlGeneralizationSet(id = "s1", name = "one", generalizationIds = listOf("g1", "nowhere"))
                val second = UmlGeneralizationSet(id = "s2", name = "two", isDisjoint = true, generalizationIds = listOf("g1", "g2"))
                val converter = UmlToEmfConverter()
                converter.convert(modelOf(DiagramType.CLASS, *base, first, second))
                converter.warnings.single() shouldContain "nowhere"
                val (_, elements, _) = roundTrip(modelOf(DiagramType.CLASS, *base, first, second))
                elements.filterIsInstance<UmlGeneralizationSet>().map { it.generalizationIds } shouldContainExactly
                    listOf(listOf("g1"), listOf("g1", "g2"))
            }
        }

        // ── UML-0062 ───────────────────────────────────────────────────────────

        context("types and templates (UML-0062)") {
            val box =
                UmlClass(
                    id = "Box",
                    name = "Box",
                    templateParameters = listOf(UmlTemplateParameter(name = "T", constrainingType = "Shape", default = "Shape")),
                    attributes =
                        listOf(
                            prop("Box", "item", "T"),
                            prop("Box", "engine", "Engine"),
                            prop("Box", "count", "Integer"),
                            prop("Box", "shape", "Shape"),
                        ),
                    operations = listOf(UmlOperation(id = "Box.get", name = "get", returnType = UmlTypeRef(name = "T"))),
                )
            val model =
                modelOf(
                    DiagramType.CLASS,
                    box,
                    UmlClass(id = "Shape", name = "Shape"),
                    UmlClass(id = "ShapeBox", name = "ShapeBox"),
                    UmlTemplateBinding(
                        id = "bind",
                        boundId = "ShapeBox",
                        templateId = "Box",
                        substitutions = listOf(UmlTemplateSubstitution(formal = "T", actual = "Shape")),
                    ),
                )

            test("a name no classifier carries gets no primitive type stub, a template parameter and a classifier are referenced") {
                val emf = UmlToEmfConverter().convert(model)
                val primitives = emf.ownedTypes.filterIsInstance<org.eclipse.uml2.uml.PrimitiveType>().map { it.name }
                primitives shouldContainExactly listOf("Integer")
                val emfBox = emf.ownedTypes.filterIsInstance<EmfClass>().first { it.name == "Box" }
                val item = emfBox.ownedAttributes.first { it.name == "item" }
                item.type shouldBe
                    emfBox.ownedTemplateSignature.ownedParameters
                        .single()
                        .parameteredElement
                emfBox.ownedAttributes
                    .first { it.name == "shape" }
                    .type.name shouldBe "Shape"
                emfBox.ownedAttributes.first { it.name == "engine" }.type shouldBe null
            }

            test("the names survive the round trip, binding substitution, constraint and default included") {
                val (xml, elements, _) = roundTrip(model)
                xml shouldNotContain "PrimitiveType\" xmi:id=\"T"
                val imported = elements.filterIsInstance<UmlClass>().first { it.name == "Box" }
                imported.attributes.associate { it.name to it.type.name } shouldBe
                    mapOf("item" to "T", "engine" to "Engine", "count" to "Integer", "shape" to "Shape")
                imported.operations
                    .single()
                    .returnType
                    ?.name shouldBe "T"
                imported.templateParameters.single().constrainingType shouldBe "Shape"
                imported.templateParameters.single().default shouldBe "Shape"
                elements.filterIsInstance<UmlTemplateBinding>().single().substitutions shouldContainExactly
                    listOf(UmlTemplateSubstitution(formal = "T", actual = "Shape"))
            }

            test("a symbolic lower bound exports no literal integer next to its expression") {
                val symbolic =
                    UmlProperty(
                        id = "C.xs",
                        name = "xs",
                        type = UmlTypeRef(name = "String"),
                        multiplicity = Multiplicity(lower = 0, upper = null, upperSymbol = "k"),
                    )
                val emf =
                    UmlToEmfConverter().convert(
                        modelOf(DiagramType.CLASS, UmlClass(id = "C", name = "C", attributes = listOf(symbolic))),
                    )
                val attribute =
                    emf.ownedTypes
                        .filterIsInstance<EmfClass>()
                        .single()
                        .ownedAttributes
                        .single()
                (attribute.upperValue is org.eclipse.uml2.uml.OpaqueExpression) shouldBe true
            }
        }

        // ── UML-0063 ───────────────────────────────────────────────────────────

        context("connectors (UML-0063)") {
            val car =
                UmlClass(
                    id = "Car",
                    name = "Car",
                    parts =
                        listOf(
                            UmlPart(id = "Car::engine", name = "engine", type = UmlTypeRef(name = "Engine")),
                            UmlPart(
                                id = "Car::wheel",
                                name = "wheel",
                                type = UmlTypeRef(name = "Wheel"),
                                multiplicity = Multiplicity(lower = 4, upper = 4),
                            ),
                        ),
                )
            val others = arrayOf<KumlElement>(UmlClass(id = "Engine", name = "Engine"), UmlClass(id = "Wheel", name = "Wheel"))

            test("a connector between two parts comes back as parts and connector of a composite structure diagram") {
                val connector = UmlConnector(id = "c1", end1Id = "Car::engine", end2Id = "Car::wheel", name = "drives")
                val (xml, elements, diagram) = roundTrip(modelOf(DiagramType.COMPOSITE_STRUCTURE, car, *others, connector))
                xml shouldContain "ownedConnector"
                diagram.type shouldBe DiagramType.COMPOSITE_STRUCTURE
                val imported = elements.filterIsInstance<UmlClass>().first { it.name == "Car" }
                imported.attributes.shouldBeEmpty()
                imported.parts.map { it.id to it.type.name } shouldContainExactly listOf("Car::engine" to "Engine", "Car::wheel" to "Wheel")
                imported.parts[1].multiplicity shouldBe Multiplicity(lower = 4, upper = 4)
                val importedConnector = elements.filterIsInstance<UmlConnector>().single()
                importedConnector.end1Id shouldBe "Car::engine"
                importedConnector.end2Id shouldBe "Car::wheel"
                importedConnector.name shouldBe "drives"
            }

            test("a composite attribute without a connector stays an attribute") {
                val emfModel = UMLFactory.eINSTANCE.createModel().also { it.name = "m" }
                val owner = emfModel.createOwnedClass("Owner", false)
                val other = emfModel.createOwnedClass("Other", false)
                owner.createOwnedAttribute("inner", other).aggregation = AggregationKind.COMPOSITE_LITERAL
                val imported = EmfToUmlConverter().convert(emfModel).root as KumlDiagram
                val cls = imported.elements.filterIsInstance<UmlClass>().first { it.name == "Owner" }
                cls.parts.shouldBeEmpty()
                cls.attributes.map { it.name } shouldContainExactly listOf("inner")
                imported.type shouldBe DiagramType.CLASS
            }

            test("a connector between parts of different classes is left out with a warning") {
                val truck =
                    UmlClass(
                        id = "Truck",
                        name = "Truck",
                        parts = listOf(UmlPart(id = "Truck::cab", name = "cab", type = UmlTypeRef(name = "Engine"))),
                    )
                val connector = UmlConnector(id = "c1", end1Id = "Car::engine", end2Id = "Truck::cab")
                val converter = UmlToEmfConverter()
                val emf = converter.convert(modelOf(DiagramType.COMPOSITE_STRUCTURE, car, truck, *others, connector))
                emf.ownedTypes.filterIsInstance<EmfClass>().all { it.ownedConnectors.isEmpty() } shouldBe true
                converter.warnings.single() shouldContain "c1"
            }
        }

        // ── UML-0064 ───────────────────────────────────────────────────────────

        context("object diagrams (UML-0064)") {
            fun slot(
                feature: String,
                value: UmlInstanceValue,
                type: String?,
            ) = UmlSlot(definingFeatureId = "Person.$feature", featureName = feature, values = listOf(value), featureType = type)

            val alice =
                UmlInstanceSpecification(
                    id = "alice@Person",
                    name = "alice",
                    classifierIds = listOf("Person"),
                    classifierNames = listOf("Person"),
                    slots =
                        listOf(
                            slot("name", UmlInstanceValue.Literal("\"Alice\""), "String"),
                            slot("age", UmlInstanceValue.Literal("30"), "Integer"),
                            slot("active", UmlInstanceValue.Literal("true"), "Boolean"),
                            slot("boss", UmlInstanceValue.InstanceRef("bob@Person"), "Person"),
                            slot("nick", UmlInstanceValue.Null, null),
                        ),
                )
            val bob =
                UmlInstanceSpecification(
                    id = "bob@Person",
                    name = "bob",
                    classifierIds = listOf("Person"),
                    classifierNames = listOf("Person"),
                )
            val link =
                UmlLink(
                    id = "link::alice-->bob",
                    associationId = "",
                    sourceInstanceId = "alice@Person",
                    targetInstanceId = "bob@Person",
                    sourceRoleName = "report",
                    targetRoleName = "boss",
                    navigable = true,
                )

            test("instances, slots and a link are exported and imported without a duplicate class") {
                val (xml, elements, diagram) = roundTrip(modelOf(DiagramType.OBJECT, alice, bob, link))
                xml shouldContain "uml:InstanceSpecification"
                xml shouldContain "uml:LiteralInteger"
                xml shouldContain "uml:LiteralBoolean"
                diagram.type shouldBe DiagramType.OBJECT
                elements.filterIsInstance<UmlClass>().shouldBeEmpty()
                val instances = elements.filterIsInstance<UmlInstanceSpecification>()
                instances.map { it.id } shouldContainExactly listOf("alice@Person", "bob@Person")
                val importedAlice = instances.first { it.name == "alice" }
                importedAlice.classifierIds shouldBe listOf("Person")
                importedAlice.classifierNames shouldBe listOf("Person")
                importedAlice.slots.map { it.featureName to it.values } shouldContainExactly
                    alice.slots.map { it.featureName to it.values }
                importedAlice.slots.map { it.featureType } shouldContainExactly listOf("String", "Integer", "Boolean", "Person", null)
                importedAlice.slots.map { it.definingFeatureId } shouldContainExactly alice.slots.map { it.definingFeatureId }
                val importedLink = elements.filterIsInstance<UmlLink>().single()
                importedLink.id shouldBe link.id
                importedLink.sourceInstanceId shouldBe "alice@Person"
                importedLink.targetInstanceId shouldBe "bob@Person"
                importedLink.sourceRoleName shouldBe "report"
                importedLink.targetRoleName shouldBe "boss"
                importedLink.navigable shouldBe true
                importedLink.associationId shouldBe ""
            }

            test("a class and an instance of it in one diagram share the attribute (no duplicate)") {
                val person =
                    UmlClass(
                        id = "Person",
                        name = "Person",
                        attributes = listOf(UmlProperty(id = "Person.name", name = "name", type = UmlTypeRef(name = "String"))),
                    )
                val inst =
                    UmlInstanceSpecification(
                        id = "a@Person",
                        name = "a",
                        classifierIds = listOf("Person"),
                        classifierNames = listOf("Person"),
                        slots = listOf(slot("name", UmlInstanceValue.Literal("\"A\""), "String")),
                    )
                val emf = UmlToEmfConverter().convert(modelOf(DiagramType.CLASS, person, inst))
                val cls = emf.ownedTypes.filterIsInstance<EmfClass>().single { it.name == "Person" }
                cls.ownedAttributes.map { it.name } shouldContainExactly listOf("name")
                val instance = emf.packagedElements.filterIsInstance<org.eclipse.uml2.uml.InstanceSpecification>().single()
                instance.slots.single().definingFeature shouldBe cls.ownedAttributes.single()
            }

            test("the export is not empty and an object diagram without instances stays empty without a warning") {
                val emf = UmlToEmfConverter().convert(modelOf(DiagramType.OBJECT, alice, bob, link))
                emf.packagedElements.size shouldNotBe 0
                val converter = UmlToEmfConverter()
                converter.convert(modelOf(DiagramType.OBJECT))
                converter.warnings.shouldBeEmpty()
            }

            test("a link to an instance outside the diagram is left out with a warning") {
                val converter = UmlToEmfConverter()
                converter.convert(modelOf(DiagramType.OBJECT, bob, link))
                converter.warnings.single() shouldContain "link::alice-->bob"
            }

            test("an instance whose id equals its classifier id still exports as two distinct elements") {
                val clash = alice.copy(id = "Person")
                val (_, elements, _) = roundTrip(modelOf(DiagramType.OBJECT, clash, bob))
                val instances = elements.filterIsInstance<UmlInstanceSpecification>()
                instances shouldHaveSize 2
                instances.map { it.id }.toSet() shouldHaveSize 2
            }
        }

        // ── Elements without an XMI counterpart ───────────────────────────────

        test("elements the export cannot represent are reported, not silently dropped") {
            val converter = UmlToEmfConverter()
            converter.convert(
                modelOf(
                    DiagramType.CLASS,
                    UmlClass(id = "A", name = "A"),
                    UmlComment(id = "n1", body = "note"),
                    UmlComment(id = "n2", body = "note"),
                ),
            )
            converter.warnings.single() shouldContain "2 x UmlComment"
            converter.warnings.single() shouldContain "2 element(s)"
        }
    })
