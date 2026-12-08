package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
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
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0043/0048/0050/0052: DSL parameters and the printed form of the new flags. */
class MetamodelFlagsDslTest :
    FunSpec(body = {
        fun diagram(): KumlDiagram =
            classDiagram(name = "Flags") {
                val base = classOf(name = "Base") { isFinalSpecialization = true }
                val shape = interfaceOf(name = "Shape") { isAbstract = true }
                val kind = enumOf(name = "Kind") { isAbstract = true }
                val leaf = classOf(name = "Leaf") { isLeaf = true }
                classOf(name = "Holder") {
                    attribute(name = "plain", type = "Int")
                    attribute(
                        name = "u",
                        type = "Int",
                        isDerived = true,
                        isReadOnly = true,
                        isDerivedUnion = true,
                        isID = true,
                        subsets = listOf(" a ", "b"),
                        isOrdered = true,
                        isUnique = false,
                        isLeaf = true,
                    )
                    attribute(name = "untyped", isDerivedUnion = true)
                    operation(name = "size") {
                        isQuery = true
                        isLeaf = true
                        concurrency = CallConcurrencyKind.CONCURRENT
                        raisedExceptions = listOf("Err")
                        redefines = listOf("Base::size")
                        parameter(
                            name = "n",
                            type = "Int",
                            direction = ParameterDirection.OUT,
                            multiplicity = Multiplicity(lower = 0, upper = null),
                            isOrdered = true,
                            isUnique = false,
                            effect = ParameterEffectKind.CREATE,
                            isException = true,
                            isStream = true,
                        )
                        parameter(name = "m", type = "Int") { isStream = true }
                    }
                }
                generalization(specific = leaf, general = base, isSubstitutable = false)
                generalization(specific = kind, general = shape)
            }

        test("DSL parameters reach the model") {
            val d = diagram()
            d.elements
                .filterIsInstance<UmlClass>()
                .first { it.name == "Base" }
                .isFinalSpecialization shouldBe true
            d.elements
                .filterIsInstance<UmlClass>()
                .first { it.name == "Leaf" }
                .isLeaf shouldBe true
            d.elements
                .filterIsInstance<UmlInterface>()
                .single()
                .isAbstract shouldBe true
            d.elements
                .filterIsInstance<UmlEnumeration>()
                .single()
                .isAbstract shouldBe true
            val holder = d.elements.filterIsInstance<UmlClass>().first { it.name == "Holder" }
            val plain = holder.attributes.first { it.name == "plain" }
            plain.isUnique shouldBe true
            plain.subsettedProperties shouldBe emptyList()
            val u = holder.attributes.first { it.name == "u" }
            u.isDerivedUnion shouldBe true
            u.isID shouldBe true
            u.subsettedProperties shouldBe listOf("a", "b")
            u.isOrdered shouldBe true
            u.isUnique shouldBe false
            u.isLeaf shouldBe true
            holder.attributes.first { it.name == "untyped" }.isDerivedUnion shouldBe true
            val op = holder.operations.single()
            op.isQuery shouldBe true
            op.isLeaf shouldBe true
            op.concurrency shouldBe CallConcurrencyKind.CONCURRENT
            op.raisedExceptions shouldBe listOf(UmlTypeRef(name = "Err"))
            op.redefinedOperations shouldBe listOf("Base::size")
            val n = op.parameters.first { it.name == "n" }
            n.effect shouldBe ParameterEffectKind.CREATE
            n.isException shouldBe true
            n.isStream shouldBe true
            n.isOrdered shouldBe true
            n.isUnique shouldBe false
            n.multiplicity shouldBe Multiplicity(lower = 0, upper = null)
            op.parameters.first { it.name == "m" }.isStream shouldBe true
            d.elements
                .filterIsInstance<UmlGeneralization>()
                .first { it.specificId.endsWith("Leaf") }
                .isSubstitutable shouldBe false
            d.elements
                .filterIsInstance<UmlGeneralization>()
                .first { it.specificId.endsWith("Kind") }
                .isSubstitutable shouldBe true
        }

        test("blank subsets and redefines are rejected") {
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "X") { classOf(name = "C") { attribute(name = "a", type = "Int", subsets = listOf(" ")) } }
            }
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "X") { classOf(name = "C") { operation(name = "o") { redefines = listOf("") } } }
            }
        }

        test("the printer emits every new flag") {
            val model = KumlModel(root = diagram(), language = ModelingLanguage.UML, level = ModelLevel.PIM, name = "Flags")
            val out = UmlModelDslPrinter.print(model)
            for (
            expected in
            listOf(
                "isFinalSpecialization = true",
                "isLeaf = true",
                "isAbstract = true",
                "isDerivedUnion = true",
                "isID = true",
                "subsets = listOf(\"a\", \"b\")",
                "isOrdered = true",
                "isUnique = false",
                "isQuery = true",
                "concurrency = CallConcurrencyKind.CONCURRENT",
                "raisedExceptions = listOf(\"Err\")",
                "redefines = listOf(\"Base::size\")",
                "effect = ParameterEffectKind.CREATE",
                "isException = true",
                "isStream = true",
                "isSubstitutable = false",
            )
            ) {
                out shouldContain expected
            }
        }

        test("the printed text of a default model carries no new flag") {
            val model =
                KumlModel(
                    root = classDiagram(name = "Plain") { classOf(name = "C") { attribute(name = "a", type = "Int") } },
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "Plain",
                )
            val out = UmlModelDslPrinter.print(model)
            for (unexpected in listOf(
                "isLeaf",
                "isFinalSpecialization",
                "isDerivedUnion",
                "isID",
                "subsets",
                "isUnique",
                "isSubstitutable",
            )) {
                out shouldNotContain unexpected
            }
        }

        test("the interpreter printer emits attribute and class flags") {
            val model = KumlModel(root = diagram(), language = ModelingLanguage.UML, level = ModelLevel.PIM, name = "Flags")
            val out = InterpreterUmlModelDslPrinter.print(model)
            out shouldContain "isDerivedUnion = true"
            out shouldContain "isFinalSpecialization = true"
        }

        test("DiagramType is class") { diagram().type shouldBe DiagramType.CLASS }
    })
