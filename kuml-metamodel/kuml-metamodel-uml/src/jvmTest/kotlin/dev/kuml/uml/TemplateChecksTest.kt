package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.uml.constraint.TemplateChecks
import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import dev.kuml.uml.constraint.Wave23Checks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json

/** UML-0040 / UML-0049: template parameters on every classifier and on operations; wave 24 checks and JSON. */
class TemplateChecksTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
                encodeDefaults = true
            }
        val element = PolymorphicSerializer(KumlElement::class)

        fun op(
            id: String,
            vararg params: UmlTemplateParameter,
        ) = UmlOperation(id = id, name = id, templateParameters = params.toList())

        val t = UmlTemplateParameter(name = "T")

        test("every templateable kind and an operation round-trips through JSON; defaults stay out of the JSON") {
            val items: List<KumlElement> =
                listOf(
                    UmlInterface(id = "I", name = "I", templateParameters = listOf(t)),
                    UmlEnumeration(id = "E", name = "E", templateParameters = listOf(t)),
                    UmlComponent(id = "Co", name = "Co", templateParameters = listOf(t)),
                    UmlAssociationClass(id = "A", name = "A", ends = emptyList(), templateParameters = listOf(t)),
                    UmlClass(
                        id = "C",
                        name = "C",
                        operations = listOf(op("m", UmlTemplateParameter(name = "U", constrainingType = "Comparable"))),
                    ),
                )
            for (item in items) json.decodeFromString(element, json.encodeToString(element, item)) shouldBe item
            val plain = json.encodeToString(element, UmlInterface(id = "I", name = "I"))
            plain shouldNotContain "templateParameters"
            val classic = json.encodeToString(element, UmlClass(id = "C", name = "C", templateParameters = listOf(t)))
            classic shouldNotContain "\"kind\""
            classic shouldNotContain "parameteredElementId"
            // JSON from before wave 24 (a class with a parameter and no kind) loads unchanged.
            val old = """{"@type":"dev.kuml.uml.UmlClass","id":"C","name":"C","templateParameters":[{"name":"T"}]}"""
            (json.decodeFromString(element, old) as UmlClass).templateParameters shouldBe listOf(t)
        }

        test("UML-0049: display text of operation parameters and the operation line") {
            val param = UmlTemplateParameter(name = "f", kind = UmlTemplateParameterKind.OPERATION)
            param.displayText() shouldBe "f : Operation"
            param.copy(parameterType = "Fn").displayText() shouldBe "f : Fn"
            val operation = op("max", UmlTemplateParameter(name = "T", constrainingType = "Comparable"), UmlTemplateParameter(name = "U"))
            operation.templateSuffix() shouldBe "<T > Comparable, U>"
            op("plain").templateSuffix() shouldBe ""
            operation.displayLine() shouldBe "+ max<T > Comparable, U>()"
            UmlInterface(id = "I", name = "I", templateParameters = listOf(t)).templateDisplayName() shouldBe "I<T>"
        }

        test("duplicate parameters are found on every kind and on operations") {
            val dup = listOf(t, t)
            val found =
                UmlReferenceChecks.templateProblems(
                    listOf(
                        UmlInterface(id = "I", name = "I", templateParameters = dup),
                        UmlEnumeration(id = "E", name = "E", templateParameters = dup),
                        UmlClass(id = "C", name = "C", operations = listOf(op("m", t, t))),
                    ),
                )
            found.map { it.code }.distinct() shouldBe listOf(UmlFindingCodes.DUPLICATE_TEMPLATE_PARAMETER)
            found.map { it.subjectId } shouldBe listOf("I", "E", "m")
        }

        test("E013: operation parameters cannot be constrained, must be substitutable and name an operation") {
            val m = op("m")
            val bad =
                listOf(
                    UmlTemplateParameter(name = "a", kind = UmlTemplateParameterKind.OPERATION, constrainingClassifierIds = listOf("x")),
                    UmlTemplateParameter(name = "b", kind = UmlTemplateParameterKind.OPERATION, allowSubstitutable = false),
                    UmlTemplateParameter(name = "c", kind = UmlTemplateParameterKind.OPERATION, parameteredElementId = "nope"),
                    UmlTemplateParameter(name = "d", parameteredElementId = "m"),
                )
            val owner = UmlClass(id = "C", name = "C", operations = listOf(m), templateParameters = bad)
            val found = TemplateChecks.check(listOf(owner))
            found.map { it.code }.distinct() shouldBe listOf(TemplateChecks.INVALID_OPERATION_TEMPLATE_PARAMETER)
            found shouldHaveSize 4
            found.all { it.isError } shouldBe true
            val ok = UmlTemplateParameter(name = "f", kind = UmlTemplateParameterKind.OPERATION, parameteredElementId = "m")
            TemplateChecks.check(listOf(owner.copy(templateParameters = listOf(ok)))).shouldBeEmpty()
        }

        test("W011: an operation parameter hides a parameter of its owner") {
            val owner = UmlClass(id = "C", name = "C", templateParameters = listOf(t), operations = listOf(op("m", t)))
            TemplateChecks.check(listOf(owner)).map { it.code to it.isError } shouldBe
                listOf(TemplateChecks.TEMPLATE_PARAMETER_SHADOWED to false)
        }

        test("W012 and W013: bindings between different kinds, and the bound-name style between non-classes") {
            val template = UmlInterface(id = "I", name = "I", templateParameters = listOf(t))
            val bound = UmlClass(id = "C", name = "C")
            val arrow = UmlTemplateBinding(id = "b", boundId = "C", templateId = "I")
            TemplateChecks.check(listOf(template, bound, arrow)).map { it.code } shouldBe
                listOf(TemplateChecks.TEMPLATE_BINDING_KIND_MISMATCH)
            val titled =
                arrow.copy(
                    metadata =
                        mapOf(
                            LayoutMetaKeys.TEMPLATE_BINDING_STYLE to KumlMetaValue.Text(TEMPLATE_BINDING_STYLE_BOUND_NAME),
                        ),
                )
            TemplateChecks.check(listOf(template, bound, titled)).map { it.code } shouldBe
                listOf(TemplateChecks.TEMPLATE_BINDING_KIND_MISMATCH, TemplateChecks.BOUND_NAME_NOT_BETWEEN_CLASSES)
            val same = UmlInterface(id = "J", name = "J")
            TemplateChecks.check(listOf(template, same, arrow.copy(boundId = "J"))).shouldBeEmpty()
        }

        test("W014: template parameters of a nested component are not drawn") {
            val inner = UmlComponent(id = "In", name = "In", templateParameters = listOf(t))
            val outer = UmlComponent(id = "Out", name = "Out", templateParameters = listOf(t), nestedComponents = listOf(inner))
            TemplateChecks.check(listOf(outer)).map { it.code to it.subjectId } shouldBe
                listOf(TemplateChecks.TEMPLATE_NOT_DRAWN_ON_NESTED_COMPONENT to "In")
        }

        test("the checks reach classifiers, operations and bindings inside packages, flat or wrapped alike") {
            val inner =
                UmlClass(
                    id = "C",
                    name = "C",
                    templateParameters = listOf(t),
                    operations =
                        listOf(
                            op(
                                "m",
                                t,
                                UmlTemplateParameter(name = "f", kind = UmlTemplateParameterKind.OPERATION, parameteredElementId = "zzz"),
                            ),
                        ),
                )
            val wrapped = UmlPackage(id = "p1", name = "p1", members = listOf(UmlPackage(id = "p2", name = "p2", members = listOf(inner))))
            val fromWrapped = TemplateChecks.check(listOf(wrapped))
            fromWrapped.map { it.code }.sorted() shouldBe
                listOf(TemplateChecks.INVALID_OPERATION_TEMPLATE_PARAMETER, TemplateChecks.TEMPLATE_PARAMETER_SHADOWED)
            // The same model without packages gives the same findings; nothing is counted twice.
            TemplateChecks.check(listOf(inner)) shouldBe fromWrapped
            // Wave 23 reached only the top level before: an unresolved constraint of a class in a package is found now.
            val constrained =
                inner.copy(
                    templateParameters = listOf(UmlTemplateParameter(name = "T", constrainingClassifierIds = listOf("ghost"))),
                    operations = emptyList(),
                )
            Wave23Checks.check(listOf(UmlPackage(id = "p", name = "p", members = listOf(constrained)))).map { it.code } shouldBe
                listOf(Wave23Checks.TEMPLATE_CONSTRAINT_UNRESOLVED)
        }

        test("findings are capped") {
            val many = (1..300).map { UmlTemplateParameter(name = "p$it", parameteredElementId = "x") }
            val found = TemplateChecks.check(listOf(UmlClass(id = "C", name = "C", templateParameters = many)))
            found shouldHaveSize UmlReferenceChecks.MAX_FINDINGS + 1
            found.last().message shouldContain "more"
        }
    })
