package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0043/0048/0050/0052: the new flags go to XMI and come back; defaults stay out of the file. */
class MetamodelFlagsXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun roundTrip(vararg elements: KumlElement): Pair<String, List<KumlElement>> {
            val model =
                KumlModel(
                    root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val file = File.createTempFile("kuml-flags-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to (XmiImporter().import(file).root as KumlDiagram).elements
        }

        val int = UmlTypeRef(name = "Int")

        test("classifier flags round trip for class, interface and enumeration") {
            val (xmi, back) =
                roundTrip(
                    UmlClass(id = "C", name = "C", isAbstract = true, isFinalSpecialization = true, isLeaf = true),
                    UmlInterface(id = "I", name = "I", isAbstract = true, isFinalSpecialization = true),
                    UmlEnumeration(id = "E", name = "E", isLeaf = true),
                )
            xmi shouldContain "isFinalSpecialization=\"true\""
            xmi shouldContain "isLeaf=\"true\""
            val c = back.filterIsInstance<UmlClass>().single()
            (c.isAbstract to c.isFinalSpecialization to c.isLeaf) shouldBe (true to true to true)
            val i = back.filterIsInstance<UmlInterface>().single()
            (i.isAbstract to i.isFinalSpecialization to i.isLeaf) shouldBe (true to true to false)
            back.filterIsInstance<UmlEnumeration>().single().isLeaf shouldBe true
        }

        test("defaults are not written and import to the defaults") {
            val (xmi, back) =
                roundTrip(
                    UmlClass(
                        id = "C",
                        name = "C",
                        attributes = listOf(UmlProperty(id = "C.a", name = "a", type = int)),
                        operations =
                            listOf(
                                UmlOperation(
                                    id = "C.o",
                                    name = "o",
                                    parameters = listOf(UmlParameter(id = "o.p", name = "p", type = int)),
                                ),
                            ),
                    ),
                )
            for (key in listOf(
                "isFinalSpecialization",
                "isLeaf",
                "isDerivedUnion",
                "isID",
                "isQuery",
                "concurrency",
                "isException",
                "isStream",
                "effect",
                "isUnique",
                "isOrdered",
            )) {
                xmi shouldNotContain key
            }
            val c = back.filterIsInstance<UmlClass>().single()
            c.attributes.single().isUnique shouldBe true
            c.attributes.single().isDerivedUnion shouldBe false
            c.operations.single().concurrency shouldBe CallConcurrencyKind.SEQUENTIAL
            c.operations
                .single()
                .parameters
                .single()
                .isUnique shouldBe true
            c.operations
                .single()
                .parameters
                .single()
                .multiplicity shouldBe Multiplicity()
        }

        test("property flags round trip, names that resolve to no inherited property stay out of the file") {
            val (xmi, back) =
                roundTrip(
                    UmlClass(
                        id = "C",
                        name = "C",
                        attributes =
                            listOf(
                                UmlProperty(
                                    id = "C.a",
                                    name = "a",
                                    type = int,
                                    isDerived = true,
                                    isReadOnly = true,
                                    isDerivedUnion = true,
                                    isID = true,
                                    isOrdered = true,
                                    isUnique = false,
                                    isLeaf = true,
                                    subsettedProperties = listOf("x"),
                                    redefinedProperty = "y",
                                ),
                            ),
                    ),
                )
            xmi shouldContain "isDerivedUnion=\"true\""
            xmi shouldContain "isUnique=\"false\""
            xmi shouldNotContain "subsettedProperty"
            val p =
                back
                    .filterIsInstance<UmlClass>()
                    .single()
                    .attributes
                    .single()
            p.isDerivedUnion shouldBe true
            p.isID shouldBe true
            p.isOrdered shouldBe true
            p.isUnique shouldBe false
            p.isLeaf shouldBe true
            p.subsettedProperties shouldBe emptyList()
        }

        test("operation and parameter flags round trip, a redefinition without an inherited operation stays out of the file") {
            val (xmi, back) =
                roundTrip(
                    UmlClass(id = "Err", name = "Err"),
                    UmlClass(
                        id = "C",
                        name = "C",
                        operations =
                            listOf(
                                UmlOperation(
                                    id = "C.o",
                                    name = "o",
                                    isLeaf = true,
                                    isQuery = true,
                                    concurrency = CallConcurrencyKind.CONCURRENT,
                                    raisedExceptions = listOf(UmlTypeRef(name = "Err")),
                                    redefinedOperations = listOf("B::o"),
                                    parameters =
                                        listOf(
                                            UmlParameter(
                                                id = "o.p",
                                                name = "p",
                                                type = int,
                                                direction = ParameterDirection.OUT,
                                                multiplicity = Multiplicity(lower = 0, upper = null),
                                                isOrdered = true,
                                                isUnique = false,
                                                effect = ParameterEffectKind.CREATE,
                                                isException = true,
                                                isStream = true,
                                            ),
                                        ),
                                ),
                            ),
                    ),
                )
            xmi shouldNotContain "redefinedOperation"
            xmi shouldContain "isQuery=\"true\""
            xmi shouldContain "effect=\"create\""
            val op =
                back
                    .filterIsInstance<UmlClass>()
                    .first { it.name == "C" }
                    .operations
                    .single()
            op.isLeaf shouldBe true
            op.isQuery shouldBe true
            op.concurrency shouldBe CallConcurrencyKind.CONCURRENT
            op.raisedExceptions.map { it.name } shouldBe listOf("Err")
            op.redefinedOperations shouldBe emptyList()
            val p = op.parameters.single()
            p.direction shouldBe ParameterDirection.OUT
            p.multiplicity shouldBe Multiplicity(lower = 0, upper = null)
            p.isOrdered shouldBe true
            p.isUnique shouldBe false
            p.effect shouldBe ParameterEffectKind.CREATE
            p.isException shouldBe true
            p.isStream shouldBe true
        }

        test("a generalization that is not substitutable round trips; the default stays out of the file") {
            val classes = arrayOf(UmlClass(id = "A", name = "A"), UmlClass(id = "B", name = "B"))
            val (xmi, back) = roundTrip(*classes, UmlGeneralization(id = "g", specificId = "B", generalId = "A", isSubstitutable = false))
            xmi shouldContain "isSubstitutable=\"false\""
            back.filterIsInstance<UmlGeneralization>().single().isSubstitutable shouldBe false
            val (plainXmi, plainBack) = roundTrip(*classes, UmlGeneralization(id = "g", specificId = "B", generalId = "A"))
            plainXmi shouldNotContain "isSubstitutable"
            plainBack.filterIsInstance<UmlGeneralization>().single().isSubstitutable shouldBe true
        }
    })
