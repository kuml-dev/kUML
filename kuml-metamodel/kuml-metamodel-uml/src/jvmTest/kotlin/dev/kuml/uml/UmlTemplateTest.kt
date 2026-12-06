package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json

/** UML-0003: template parameters and template bindings. */
class UmlTemplateTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
                encodeDefaults = true
            }
        val element = PolymorphicSerializer(KumlElement::class)

        val box = UmlClass(id = "Box", name = "Box", templateParameters = listOf(UmlTemplateParameter(name = "E")))

        fun binding(
            vararg formals: String,
            template: String = "Box",
        ) = UmlTemplateBinding(
            id = "b",
            boundId = "IntBox",
            templateId = template,
            substitutions = formals.map { UmlTemplateSubstitution(formal = it, actual = "Int") },
        )

        fun codes(vararg elements: KumlElement) = UmlReferenceChecks.templateProblems(elements.toList()).map { it.code }

        test("round trip through the serializers module, defaults are not written, old JSON loads") {
            val plain = json.encodeToString(element, UmlClass(id = "C", name = "C"))
            plain shouldNotContain "templateParameters"
            (json.decodeFromString(element, plain) as UmlClass).templateParameters.shouldBeEmpty()
            val parameters = json.encodeToString(element, box)
            parameters shouldNotContain "constrainingType"
            parameters shouldNotContain "parameterType"
            parameters shouldNotContain "\"default\""
            json.decodeFromString(element, parameters) shouldBe box
            val bare = json.encodeToString(element, binding())
            bare shouldNotContain "substitutions"
            json.decodeFromString(element, bare) shouldBe binding()
            json.decodeFromString(element, json.encodeToString(element, binding("E"))) shouldBe binding("E")
        }

        test("display and label texts") {
            UmlTemplateParameter(name = "E").displayText() shouldBe "E"
            UmlTemplateParameter(name = "E", constrainingType = "Number").displayText() shouldBe "E > Number"
            UmlTemplateParameter(name = "E", default = "Int").displayText() shouldBe "E = Int"
            UmlTemplateParameter(name = "E", constrainingType = "Number", default = "Int").displayText() shouldBe
                "E > Number = Int"
            UmlTemplateParameter(name = "E", constrainingType = " ", default = "").displayText() shouldBe "E"
            UmlClass(id = "C", name = "C").templateDisplayName() shouldBe "C"
            box.copy(templateParameters = box.templateParameters + UmlTemplateParameter(name = "K")).templateDisplayName() shouldBe
                "Box<E, K>"
            binding().labelLines() shouldBe listOf("«bind»")
            binding("E", "K").labelLines() shouldBe listOf("«bind»", "<E -> Int, K -> Int>")
        }

        test("UML-0025: parameterType is drawn as name : type, before the constraint and the default") {
            UmlTemplateParameter(name = "k", parameterType = "LiteralInteger", default = "10").displayText() shouldBe
                "k : LiteralInteger = 10"
            UmlTemplateParameter(name = "E", constrainingType = "Number").displayText() shouldBe "E > Number"
            UmlTemplateParameter(name = "k", parameterType = "Integer", constrainingType = "Number", default = "10").displayText() shouldBe
                "k : Integer > Number = 10"
            UmlTemplateParameter(name = "k", parameterType = " ").displayText() shouldBe "k"
            // The type sits between the name and the constraining type in the constructor, so named construction is required.
            UmlTemplateParameter(name = "T").parameterType shouldBe null
            val typed =
                UmlClass(id = "B", name = "B", templateParameters = listOf(UmlTemplateParameter(name = "k", parameterType = "Integer")))
            typed.templateDisplayName() shouldBe "B<k : Integer>"
            val encoded = json.encodeToString(element, typed)
            encoded shouldContain "\"parameterType\""
            json.decodeFromString(element, encoded) shouldBe typed
        }

        test("UML-0027: bound-name helpers share the substitution text with the edge label") {
            val plain = binding("E", "K")
            plain.isBoundName() shouldBe false
            val titled =
                plain.copy(
                    metadata =
                        mapOf(
                            dev.kuml.core.model.layout.LayoutMetaKeys.TEMPLATE_BINDING_STYLE to
                                dev.kuml.core.model.KumlMetaValue
                                    .Text(TEMPLATE_BINDING_STYLE_BOUND_NAME),
                        ),
                )
            titled.isBoundName() shouldBe true
            titled.expressionText() shouldBe "<E -> Int, K -> Int>"
            titled.labelLines()[1] shouldBe titled.expressionText()
            titled.boundNameTitle(template = box) shouldBe "Box<E -> Int, K -> Int>"
            titled.boundNameTitle(template = box, boundName = "DieselCar") shouldBe "DieselCar : Box<E -> Int, K -> Int>"
            titled.boundNameTitle(template = box, boundName = "  ") shouldBe "Box<E -> Int, K -> Int>"
            titled.boundNameTitle(template = box, boundName = "a\nb") shouldBe "a b : Box<E -> Int, K -> Int>"
        }

        test("UML-0027: a bound-name binding needs a substitution and is unique per bound class") {
            val style =
                mapOf(
                    dev.kuml.core.model.layout.LayoutMetaKeys.TEMPLATE_BINDING_STYLE to
                        dev.kuml.core.model.KumlMetaValue
                            .Text(TEMPLATE_BINDING_STYLE_BOUND_NAME),
                )

            fun titled(
                id: String,
                vararg formals: String,
            ) = binding(*formals).copy(id = id, metadata = style)
            UmlReferenceChecks.boundNameProblems(listOf(box, titled("a", "E"))).shouldBeEmpty()
            UmlReferenceChecks.boundNameProblems(listOf(box, titled("a"))).map { it.code } shouldBe
                listOf(UmlFindingCodes.BOUND_NAME_WITHOUT_SUBSTITUTION)
            UmlReferenceChecks.boundNameProblems(listOf(box, titled("a", "E"), titled("b", "E"))).map { it.code } shouldBe
                listOf(UmlFindingCodes.BOUND_NAME_DUPLICATE)
            // An arrow binding is never a problem.
            UmlReferenceChecks.boundNameProblems(listOf(box, binding(), binding())).shouldBeEmpty()
        }

        test("UML-0034: hasRowParts reads the metadata") {
            UmlClass(id = "C", name = "C").hasRowParts() shouldBe false
            UmlClass(
                id = "C",
                name = "C",
                metadata =
                    mapOf(
                        dev.kuml.core.model.layout.LayoutMetaKeys.PARTS_LAYOUT to
                            dev.kuml.core.model.KumlMetaValue
                                .Text(PARTS_LAYOUT_ROW),
                    ),
            ).hasRowParts() shouldBe true
        }

        test("duplicate parameter is reported once per class and name") {
            val parameter = UmlTemplateParameter(name = "E")
            codes(box).shouldBeEmpty()
            codes(box.copy(templateParameters = listOf(parameter, parameter, parameter))) shouldBe
                listOf(UmlFindingCodes.DUPLICATE_TEMPLATE_PARAMETER)
        }

        test("duplicate substitution and unknown parameter are reported once per formal") {
            codes(box, binding("E")).shouldBeEmpty()
            codes(box, binding("E", "E", "E")) shouldBe listOf(UmlFindingCodes.DUPLICATE_TEMPLATE_SUBSTITUTION)
            codes(box, binding("X")) shouldBe listOf(UmlFindingCodes.UNKNOWN_TEMPLATE_PARAMETER)
            val findings = UmlReferenceChecks.templateProblems(listOf(box, binding("X", "X")))
            findings shouldHaveSize 2
            findings.forEach {
                it.message shouldContain "'X'"
                it.message shouldNotContain "Int"
            }
        }

        test("a missing template is left to the dangling check, a non-class template declares nothing") {
            codes(box, binding("E", template = "Missing")).shouldBeEmpty()
            codes(UmlInterface(id = "I", name = "I"), binding("E", template = "I")) shouldBe
                listOf(UmlFindingCodes.UNKNOWN_TEMPLATE_PARAMETER)
        }

        test("findings are capped") {
            val many = binding(*Array(500) { "X$it" })
            codes(box, many) shouldHaveSize UmlReferenceChecks.MAX_FINDINGS + 1
        }
    })
