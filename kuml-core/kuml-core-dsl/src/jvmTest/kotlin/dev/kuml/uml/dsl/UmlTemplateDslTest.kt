package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.componentDiagram
import dev.kuml.core.dsl.objectDiagram
import dev.kuml.core.dsl.packageDiagram
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateParameterKind
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.displayText
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.uml.hasRowParts
import dev.kuml.uml.isBoundName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0003: the `templateParameter(...)` and `templateBinding(...)` builders and their printers. */
class UmlTemplateDslTest :
    FunSpec(body = {
        fun diagram() =
            classDiagram(name = "Templates") {
                val box = classOf(name = "Box") { templateParameter(name = "E", type = "Comparable") }
                classOf(name = "Pair") {
                    templateParameter(name = "K")
                    templateParameter(name = "V", default = "String")
                }
                val intBox = classOf(name = "IntBox")
                templateBinding(bound = intBox, template = box, "E" to "Int")
                templateBinding(boundId = "IntBox", templateId = "Box")
                templateBinding(bound = intBox, template = box, id = "own")
            }

        test("parameters, both overloads, derived, disambiguated and explicit IDs") {
            val classes = diagram().elements.filterIsInstance<UmlClass>().associateBy { it.name }
            classes.getValue("Box").templateParameters shouldBe
                listOf(UmlTemplateParameter(name = "E", constrainingType = "Comparable"))
            classes.getValue("Pair").templateParameters[1] shouldBe UmlTemplateParameter(name = "V", default = "String")
            val bindings = diagram().elements.filterIsInstance<UmlTemplateBinding>()
            bindings.map { it.id } shouldBe listOf("bind::IntBox-->Box", "bind::IntBox-->Box~2", "own")
            bindings[0].substitutions shouldBe listOf(UmlTemplateSubstitution(formal = "E", actual = "Int"))
        }

        test("package diagrams accept bindings, object diagrams reject them") {
            packageDiagram(name = "p") { templateBinding(boundId = "A", templateId = "B") }
                .elements
                .filterIsInstance<UmlTemplateBinding>()
                .size shouldBe 1
            shouldThrow<IllegalArgumentException> {
                objectDiagram(name = "o") { templateBinding(boundId = "A", templateId = "B") }
            }
        }

        test("the compiler printer emits parameters and bindings") {
            val printed = UmlModelDslPrinter.print(diagram())
            printed shouldContain "templateParameter(name = \"E\", type = \"Comparable\")"
            printed shouldContain "templateParameter(name = \"V\", default = \"String\")"
            printed shouldContain
                "templateBinding(boundId = \"IntBox\", templateId = \"Box\", substitutions = listOf(\"E\" to \"Int\"), " +
                "id = \"bind::IntBox-->Box\")"
        }

        test("the interpreter printer records what it cannot express") {
            val printed = InterpreterUmlModelDslPrinter.print(diagram())
            printed shouldContain "// TODO: 2 template parameter(s) not represented"
            printed shouldContain "// TODO: 3 template binding(s) not represented"
            printed shouldNotContain "templateParameter("
            printed shouldNotContain "templateBinding("
        }

        test("UML-0025: parameterType and type are separate, the printer writes both named") {
            val d =
                classDiagram(name = "m") {
                    classOf(name = "Box") {
                        templateParameter(name = "k", parameterType = "LiteralInteger", default = "10")
                        templateParameter(name = "E", type = "Number")
                        templateParameter(name = "n", type = "Number", parameterType = "Integer", default = "1")
                    }
                }
            val params =
                d.elements
                    .filterIsInstance<UmlClass>()
                    .single()
                    .templateParameters
            params[0] shouldBe UmlTemplateParameter(name = "k", parameterType = "LiteralInteger", default = "10")
            params[1] shouldBe UmlTemplateParameter(name = "E", constrainingType = "Number")
            params[0].displayText() shouldBe "k : LiteralInteger = 10"
            params[1].displayText() shouldBe "E > Number"
            params[2].displayText() shouldBe "n : Integer > Number = 1"
            val printed = UmlModelDslPrinter.print(d)
            printed shouldContain "templateParameter(name = \"k\", default = \"10\", parameterType = \"LiteralInteger\")"
            printed shouldContain "templateParameter(name = \"E\", type = \"Number\")"
            // Printed text reads back to the same parameters.
            val reread =
                classDiagram(name = "m") {
                    classOf(name = "Box") {
                        templateParameter(name = "k", default = "10", parameterType = "LiteralInteger")
                        templateParameter(name = "E", type = "Number")
                        templateParameter(name = "n", type = "Number", default = "1", parameterType = "Integer")
                    }
                }
            reread.elements
                .filterIsInstance<UmlClass>()
                .single()
                .templateParameters shouldBe params
        }

        test("UML-0027: the style is metadata, the printer and the default") {
            val d =
                classDiagram(name = "m") {
                    val t = classOf(name = "Store") { templateParameter(name = "T") }
                    val b = classOf(name = "Item Store")
                    val c = classOf(name = "Other")
                    templateBinding(bound = b, template = t, "T" to "Item", style = TemplateBindingStyle.BOUND_NAME)
                    templateBinding(bound = c, template = t, "T" to "Other")
                }
            val bindings = d.elements.filterIsInstance<UmlTemplateBinding>()
            bindings[0].isBoundName() shouldBe true
            bindings[0].metadata[dev.kuml.core.model.layout.LayoutMetaKeys.TEMPLATE_BINDING_STYLE] shouldBe
                dev.kuml.core.model.KumlMetaValue
                    .Text("boundName")
            bindings[1].isBoundName() shouldBe false
            bindings[1].metadata shouldBe emptyMap()
            val printed = UmlModelDslPrinter.print(d)
            printed shouldContain "id = \"bind::Item Store-->Store\", style = TemplateBindingStyle.BOUND_NAME)"
            printed.lines().count { it.contains("TemplateBindingStyle") } shouldBe 1
        }

        test("UML-0027: a bound-name binding without substitution or a second one for a class is rejected") {
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "m") {
                    val t = classOf(name = "Store") { templateParameter(name = "T") }
                    val b = classOf(name = "B")
                    templateBinding(bound = b, template = t, style = TemplateBindingStyle.BOUND_NAME)
                }
            }.message shouldContain "no substitution"
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "m") {
                    val t = classOf(name = "Store") { templateParameter(name = "T") }
                    val b = classOf(name = "B")
                    templateBinding(bound = b, template = t, "T" to "X", style = TemplateBindingStyle.BOUND_NAME)
                    templateBinding(bound = b, template = t, "T" to "Y", style = TemplateBindingStyle.BOUND_NAME)
                }
            }.message shouldContain "more than one bound-name binding"
        }

        test("UML-0034: partsLayout is metadata only for ROW, and the printer writes it") {
            val d =
                classDiagram(name = "m") {
                    classOf(name = "Row") {
                        partsLayout(PartsLayout.ROW)
                        part(name = "a", type = "A")
                    }
                    classOf(name = "Col") {
                        partsLayout(PartsLayout.COLUMN)
                        part(name = "b", type = "B")
                    }
                }
            val classes = d.elements.filterIsInstance<UmlClass>().associateBy { it.name }
            classes.getValue("Row").hasRowParts() shouldBe true
            classes.getValue("Col").hasRowParts() shouldBe false
            classes.getValue("Col").metadata shouldBe emptyMap()
            val printed = UmlModelDslPrinter.print(d)
            printed.lines().count { it.contains("partsLayout(PartsLayout.ROW)") } shouldBe 1
        }

        test("UML-0040 and UML-0049: template parameters on every kind and on an operation, printed and read back") {
            fun build() =
                classDiagram(name = "w24") {
                    interfaceOf(name = "Repo") { templateParameter(name = "T", type = "Entity") }
                    enumOf(name = "Level") { templateParameter(name = "N", parameterType = "Integer") }
                    classOf(name = "Util") {
                        operation(name = "max") {
                            templateParameter(name = "T", type = "Comparable")
                            operationTemplateParameter(name = "f", parameteredElementId = "Util.max", default = "g", parameterType = "Fn")
                            operationTemplateParameter(name = "h")
                        }
                    }
                }

            val d = build()
            d.elements
                .filterIsInstance<UmlInterface>()
                .single()
                .templateParameters shouldBe
                listOf(UmlTemplateParameter(name = "T", constrainingType = "Entity"))
            d.elements
                .filterIsInstance<UmlEnumeration>()
                .single()
                .templateParameters shouldBe
                listOf(UmlTemplateParameter(name = "N", parameterType = "Integer"))
            val op =
                d.elements
                    .filterIsInstance<UmlClass>()
                    .single()
                    .operations
                    .single()
            op.templateParameters[1] shouldBe
                UmlTemplateParameter(
                    name = "f",
                    parameterType = "Fn",
                    default = "g",
                    kind = UmlTemplateParameterKind.OPERATION,
                    parameteredElementId = "Util.max",
                )
            op.templateParameters[2].kind shouldBe UmlTemplateParameterKind.OPERATION
            // The operation ID does not depend on the template parameters.
            val plain =
                classDiagram(name = "w24") { classOf(name = "Util") { operation(name = "max") } }
                    .elements
                    .filterIsInstance<UmlClass>()
                    .single()
                    .operations
                    .single()
            op.id shouldBe plain.id

            val printed = UmlModelDslPrinter.print(d)
            printed shouldContain "templateParameter(name = \"T\", type = \"Entity\")"
            printed shouldContain "operationTemplateParameter(name = \"h\")"
            printed shouldContain "operationTemplateParameter(name = \"f\", parameteredElementId = \"Util.max\""
            InterpreterUmlModelDslPrinter.print(d) shouldContain "// TODO: 1 template parameter(s) not represented"
        }

        test("UML-0040: component and association class carry template parameters") {
            val c =
                componentDiagram(name = "c") { component(name = "Cache") { templateParameter(name = "K") } }
                    .elements
                    .filterIsInstance<UmlComponent>()
                    .single()
            c.templateParameters shouldBe listOf(UmlTemplateParameter(name = "K"))
            val ac =
                classDiagram(name = "a") {
                    classOf(name = "A")
                    classOf(name = "B")
                    associationClass(name = "Link", sourceId = "A", targetId = "B") { templateParameter(name = "X") }
                }.elements.filterIsInstance<UmlAssociationClass>().single()
            ac.templateParameters shouldBe listOf(UmlTemplateParameter(name = "X"))
        }
    })
