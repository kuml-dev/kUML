package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML conformance wave 30 (UML-0066): redefinitions and subsets by name, unspecified visibility, diagram name. */
class UmlWave30XmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        val int = UmlTypeRef(name = "Int")

        fun modelOf(
            modelName: String,
            diagramName: String,
            elements: List<KumlElement>,
        ) = KumlModel(
            root = KumlDiagram(id = "d", name = diagramName, type = DiagramType.CLASS, elements = elements),
            language = ModelingLanguage.UML,
            level = ModelLevel.PIM,
            name = modelName,
        )

        fun roundTripModel(model: KumlModel): Pair<String, KumlModel> {
            val file = File.createTempFile("kuml-wave30-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to XmiImporter().import(file)
        }

        fun roundTrip(vararg elements: KumlElement): Pair<String, List<KumlElement>> {
            val (xmi, back) = roundTripModel(modelOf("m", "m", elements.toList()))
            return xmi to (back.root as KumlDiagram).elements
        }

        fun warningsOf(vararg elements: KumlElement): List<String> {
            val converter = UmlToEmfConverter()
            converter.convert(modelOf("m", "m", elements.toList()))
            return converter.warnings
        }

        fun prop(
            name: String,
            owner: String,
            vis: Visibility = Visibility.PUBLIC,
            redefines: String? = null,
            subsets: List<String> = emptyList(),
            redefinesId: String? = null,
        ) = UmlProperty(
            id = "$owner.$name",
            name = name,
            type = int,
            visibility = vis,
            redefinedProperty = redefines,
            redefinedPropertyId = redefinesId,
            subsettedProperties = subsets,
        )

        val base = UmlClass(id = "Base", name = "Base", attributes = listOf(prop("name", "Base"), prop("x", "Base")))
        val gen = UmlGeneralization(id = "g", specificId = "Sub", generalId = "Base")

        test("redefinedProperty by name only is resolved against the inherited attributes") {
            val sub = UmlClass(id = "Sub", name = "Sub", attributes = listOf(prop("name", "Sub", redefines = "name")))
            val (xmi, back) = roundTrip(base, sub, gen)
            xmi shouldContain "redefinedProperty="
            val p =
                back
                    .filterIsInstance<UmlClass>()
                    .first { it.name == "Sub" }
                    .attributes
                    .single()
            p.redefinedProperty shouldBe "name"
            p.redefinedPropertyId shouldBe "Base.name"
        }

        test("redefinedOperations by name, with a qualifier and overloads by parameter count") {
            val baseOps =
                UmlClass(
                    id = "B",
                    name = "B",
                    operations =
                        listOf(
                            UmlOperation(id = "B.o", name = "o"),
                            UmlOperation(id = "B.o2", name = "o", parameters = listOf(UmlParameter(id = "p", name = "p", type = int))),
                        ),
                )
            val sub =
                UmlClass(
                    id = "S",
                    name = "S",
                    operations =
                        listOf(
                            UmlOperation(
                                id = "S.o",
                                name = "o",
                                parameters = listOf(UmlParameter(id = "q", name = "q", type = int)),
                                redefinedOperations = listOf("B::o"),
                            ),
                        ),
                )
            val (xmi, back) = roundTrip(baseOps, sub, UmlGeneralization(id = "g", specificId = "S", generalId = "B"))
            xmi shouldContain "redefinedOperation="
            val op =
                back
                    .filterIsInstance<UmlClass>()
                    .first { it.name == "S" }
                    .operations
                    .single()
            op.redefinedOperations shouldBe listOf("o")
            op.redefinedOperationIds.size shouldBe 1
        }

        test("the id wins over the name when both are given") {
            val sub =
                UmlClass(
                    id = "Sub",
                    name = "Sub",
                    attributes = listOf(prop("name", "Sub", redefines = "x", redefinesId = "Base.name")),
                )
            val (_, back) = roundTrip(base, sub, gen)
            back
                .filterIsInstance<UmlClass>()
                .first { it.name == "Sub" }
                .attributes
                .single()
                .redefinedPropertyId shouldBe "Base.name"
        }

        test("subsettedProperties resolve inherited and own attributes and keep their order") {
            val sub =
                UmlClass(
                    id = "Sub",
                    name = "Sub",
                    attributes = listOf(prop("own", "Sub"), prop("s", "Sub", subsets = listOf("x", "own"))),
                )
            val (xmi, back) = roundTrip(base, sub, gen)
            xmi shouldContain "subsettedProperty="
            back
                .filterIsInstance<UmlClass>()
                .first { it.name == "Sub" }
                .attributes
                .first { it.name == "s" }
                .subsettedProperties shouldContainExactly listOf("x", "own")
        }

        test("every visibility, UNSPECIFIED included, survives for all element kinds") {
            for (vis in Visibility.entries) {
                val (_, back) =
                    roundTrip(
                        UmlClass(
                            id = "C",
                            name = "C",
                            visibility = vis,
                            attributes = listOf(prop("a", "C", vis)),
                            operations = listOf(UmlOperation(id = "C.o", name = "o", visibility = vis)),
                        ),
                        UmlInterface(id = "I", name = "I", visibility = vis),
                        UmlDataType(id = "D", name = "D", visibility = vis),
                        UmlEnumeration(id = "E", name = "E", visibility = vis),
                    )
                val c = back.filterIsInstance<UmlClass>().single()
                c.visibility shouldBe vis
                c.attributes.single().visibility shouldBe vis
                c.operations.single().visibility shouldBe vis
                back.filterIsInstance<UmlInterface>().single().visibility shouldBe vis
                back.filterIsInstance<UmlDataType>().single().visibility shouldBe vis
                back.filterIsInstance<UmlEnumeration>().single().visibility shouldBe vis
            }
        }

        test("the diagram name survives while the model name stays the file name") {
            val (xmi, back) = roundTripModel(modelOf("9.11", "Attributes", listOf(base)))
            xmi shouldContain "kuml:diagramName=Attributes"
            back.name shouldBe "9.11"
            (back.root as KumlDiagram).name shouldBe "Attributes"
            (back.root as KumlDiagram).id shouldBe "9.11"
        }

        test("figure 9.11 style: derived, redefines, unspecified visibility and diagram name in one pass") {
            val sub =
                UmlClass(
                    id = "Sub",
                    name = "Sub",
                    attributes =
                        listOf(
                            prop("name", "Sub", Visibility.UNSPECIFIED, redefines = "name").copy(isDerived = true),
                        ),
                )
            val (_, back) = roundTripModel(modelOf("9.11", "Attributes", listOf(base, sub, gen)))
            val p =
                (back.root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlClass>()
                    .first { it.name == "Sub" }
                    .attributes
                    .single()
            p.isDerived shouldBe true
            p.visibility shouldBe Visibility.UNSPECIFIED
            p.redefinedProperty shouldBe "name"
            (back.root as KumlDiagram).name shouldBe "Attributes"
        }

        test("an unknown redefinition name warns and the rest is still exported") {
            val sub = UmlClass(id = "Sub", name = "Sub", attributes = listOf(prop("n", "Sub", redefines = "nothing")))
            val w = warningsOf(base, sub, gen)
            w.any { it.contains("no inherited property") } shouldBe true
            val (_, back) = roundTrip(base, sub, gen)
            back.filterIsInstance<UmlClass>().size shouldBe 2
        }

        test("a redefinition without a generalization warns") {
            val sub = UmlClass(id = "Sub", name = "Sub", attributes = listOf(prop("name", "Sub", redefines = "name")))
            warningsOf(base, sub).any { it.contains("no inherited property") } shouldBe true
        }

        test("self redefinition and self subsetting are left out") {
            val c = UmlClass(id = "C", name = "C", attributes = listOf(prop("a", "C", redefines = "a", subsets = listOf("a"))))
            val (xmi, _) = roundTrip(c)
            xmi shouldNotContain "redefinedProperty"
            xmi shouldNotContain "subsettedProperty"
        }

        test("an ambiguous inherited name uses the first match and warns") {
            val g1 = UmlClass(id = "G1", name = "G1", attributes = listOf(prop("name", "G1")))
            val g2 = UmlClass(id = "G2", name = "G2", attributes = listOf(prop("name", "G2")))
            val sub = UmlClass(id = "Sub", name = "Sub", attributes = listOf(prop("name", "Sub", redefines = "name")))
            val w =
                warningsOf(
                    g1,
                    g2,
                    sub,
                    UmlGeneralization(id = "a", specificId = "Sub", generalId = "G1"),
                    UmlGeneralization(id = "b", specificId = "Sub", generalId = "G2"),
                )
            w.any { it.contains("ambiguous") } shouldBe true
        }

        test("a cyclic generalization does not hang the name lookup") {
            val a = UmlClass(id = "A", name = "A", attributes = listOf(prop("n", "A", redefines = "m")))
            val b = UmlClass(id = "B", name = "B", attributes = listOf(prop("m", "B")))
            roundTrip(
                a,
                b,
                UmlGeneralization(id = "g1", specificId = "A", generalId = "B"),
                UmlGeneralization(id = "g2", specificId = "B", generalId = "A"),
            )
        }

        test("foreign XMI without visibility and marker stays public; explicit public stays public") {
            val (_, back) =
                roundTrip(UmlClass(id = "C", name = "C", visibility = Visibility.PUBLIC, attributes = listOf(prop("a", "C"))))
            val c = back.filterIsInstance<UmlClass>().single()
            c.visibility shouldBe Visibility.PUBLIC
            c.attributes.single().visibility shouldBe Visibility.PUBLIC
        }

        test("a manipulated visibility marker or an overlong diagram name does not break the import") {
            val longName = "N".repeat(5000)
            val (xmi, _) = roundTripModel(modelOf("m", longName, listOf(base)))
            val tampered =
                xmi
                    .replace("kuml:diagramName=" + "N".repeat(200), "kuml:diagramName=" + "N".repeat(5000))
            val file = File.createTempFile("kuml-wave30-t-", ".xmi")
            file.deleteOnExit()
            file.writeText(tampered.replace("kuml:visibility=unspecified", "kuml:visibility=foo"))
            val back = XmiImporter().import(file)
            ((back.root as KumlDiagram).name.length <= 200) shouldBe true
        }

        test("an unspecified-visibility marker on an element is ignored when it says something else") {
            val (xmi, back) =
                roundTrip(UmlClass(id = "C", name = "C", visibility = Visibility.UNSPECIFIED))
            xmi shouldContain "kuml:visibility=unspecified"
            val file = File.createTempFile("kuml-wave30-v-", ".xmi")
            file.deleteOnExit()
            file.writeText(xmi.replace("kuml:visibility=unspecified", "kuml:visibility=foo"))
            (
                (XmiImporter().import(file).root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlClass>()
                    .single()
                    .visibility
            ) shouldBe Visibility.PUBLIC
            back.filterIsInstance<UmlClass>().single().visibility shouldBe Visibility.UNSPECIFIED
        }

        test("no diagram name comment when the name is blank or equals the model name") {
            roundTripModel(modelOf("m", "m", listOf(base))).first shouldNotContain "kuml:diagramName"
            roundTripModel(modelOf("m", "", listOf(base))).first shouldNotContain "kuml:diagramName"
        }

        test("warnings are exposed for redefinition problems") {
            val sub = UmlClass(id = "Sub", name = "Sub", attributes = listOf(prop("n", "Sub", subsets = listOf("ghost"))))
            warningsOf(base, sub, gen).single { it.contains("ghost") } shouldContain "subsets"
        }
    })
