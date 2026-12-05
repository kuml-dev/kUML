package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.objectDiagram
import dev.kuml.core.dsl.packageDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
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
    })
