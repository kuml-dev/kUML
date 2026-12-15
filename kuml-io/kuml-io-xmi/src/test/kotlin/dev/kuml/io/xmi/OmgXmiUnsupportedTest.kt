package dev.kuml.io.xmi

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlTemplateParameter
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class OmgXmiUnsupportedTest :
    FunSpec({
        test("behaviour beside a class is left out and named") {
            val result =
                export(
                    UmlClass(id = "A", name = "A"),
                    UmlInteraction(id = "s", name = "s"),
                    UmlComponent(id = "a", name = "a"),
                )
            result.warnings shouldContain
                "OMG XMI export (static structure, instances, state machines and activities) left out 2 element(s): 1 x UmlInteraction, 1 x UmlComponent"
        }

        test("only stereotypes of a class are named; constraints and templates are written") {
            val result =
                export(
                    UmlClass(
                        id = "A",
                        name = "A",
                        stereotypes = listOf("entity"),
                        constraints = listOf(UmlConstraint(id = "k", name = "k", body = "true")),
                        templateParameters = listOf(UmlTemplateParameter(name = "T")),
                    ),
                )
            result.warnings shouldContain "class 'A': stereotypes not written"
            result.warnings.none { it.contains("constraints not written") } shouldBe true
            result.warnings.none { it.contains("template parameters not written") } shouldBe true
            result.xml shouldContain "uml:RedefinableTemplateSignature"
            result.xml shouldContain "uml:Constraint"
        }

        test("nothing exportable is rejected") {
            val error =
                shouldThrow<OmgXmiUnsupportedModelException> {
                    export(UmlInteraction(id = "s", name = "s"))
                }
            error.unsupported shouldBe mapOf("UmlInteraction" to 1)
            error.message!! shouldContain "1 x UmlInteraction"
        }

        test("an empty diagram gives an empty model") {
            parse(export().xml)
                .ofType("uml:Model")
                .single()
                .childElements()
                .size shouldBe 0
        }

        test("warnings are capped and do not echo control characters or long ids") {
            val long = "x\n\u001b[31m" + "y".repeat(500)
            val dependencies = List(300) { UmlDependency(id = "$long$it", clientId = "A", supplierId = "gone") }
            val result = export(*(listOf<KumlElement>(UmlClass(id = "A", name = "A")) + dependencies).toTypedArray())
            result.warnings.size shouldBeLessThanOrEqual 101
            result.warnings.last() shouldBe "… and 200 more warning(s)"
            val first = result.warnings.first()
            first.none { it.isISOControl() } shouldBe true
            first.length shouldBeLessThanOrEqual 160
        }

        test("packages deeper than 256 levels are rejected") {
            fun nest(depth: Int): UmlPackage =
                (1 until depth).fold(UmlPackage(id = "p0", name = "p0")) { inner, i ->
                    UmlPackage(id = "p$i", name = "p$i", members = listOf(inner))
                }
            parse(export(nest(256)).xml).ofType("uml:Package").size shouldBe 256
            shouldThrow<OmgXmiUnsupportedModelException> { export(nest(257)) }
        }
    })
