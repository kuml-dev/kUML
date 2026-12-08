package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ClassifierChecks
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

/** UML-0047: the data type element, its JSON form and the validation that concerns it. */
class UmlDataTypeTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
                encodeDefaults = true
            }
        val element = PolymorphicSerializer(KumlElement::class)

        fun property(
            id: String,
            type: UmlTypeRef = UmlTypeRef(name = "Int"),
        ) = UmlProperty(id = id, name = id, type = type)

        test("a data type round-trips through JSON and keeps its features and template parameters") {
            val dataType =
                UmlDataType(
                    id = "Money",
                    name = "Money",
                    attributes = listOf(property("Money.amount")),
                    operations = listOf(UmlOperation(id = "Money.plus()", name = "plus")),
                    templateParameters = listOf(UmlTemplateParameter(name = "T")),
                    isAbstract = true,
                )
            json.decodeFromString(element, json.encodeToString(element, dataType)) shouldBe dataType
        }

        test("defaults stay out of the JSON and JSON without the new fields loads") {
            val text = json.encodeToString(element, UmlDataType(id = "D", name = "D"))
            text shouldContain "dev.kuml.uml.UmlDataType"
            listOf("isAbstract", "isFinalSpecialization", "isLeaf", "redefinedClassifierIds", "templateParameters").forEach {
                text shouldNotContain it
            }
            val minimal = """{"@type":"dev.kuml.uml.UmlDataType","id":"D","name":"D"}"""
            json.decodeFromString(element, minimal) shouldBe UmlDataType(id = "D", name = "D")
        }

        test("a derived-union attribute of a data type is checked like any other") {
            val attribute = property("D.a").copy(isDerivedUnion = true)
            val findings = ClassifierChecks.check(listOf(UmlDataType(id = "D", name = "D", attributes = listOf(attribute))))
            findings.map { it.code }.contains(UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_DERIVED) shouldBe true
        }

        fun generalization(
            specific: UmlClassifier,
            general: UmlClassifier,
        ) = UmlGeneralization(id = "g", specificId = specific.id, generalId = general.id)

        val dt1 = UmlDataType(id = "D1", name = "D1")
        val dt2 = UmlDataType(id = "D2", name = "D2")
        val cls = UmlClass(id = "C", name = "C")
        val iface = UmlInterface(id = "I", name = "I")

        fun mixed(
            specific: UmlClassifier,
            general: UmlClassifier,
        ) = ClassifierChecks
            .check(listOf(specific, general, generalization(specific, general)))
            .filter { it.code == UmlFindingCodes.CLASSIFIER_DATATYPE_GENERALIZATION }

        test("a data type may generalize another data type") {
            mixed(dt1, dt2).shouldBeEmpty()
        }

        test("a data type must not mix with a class or an interface in a generalization, in both directions") {
            mixed(dt1, cls) shouldHaveSize 1
            mixed(cls, dt1) shouldHaveSize 1
            mixed(dt1, iface) shouldHaveSize 1
            mixed(iface, dt1) shouldHaveSize 1
            mixed(dt1, cls).single().isError shouldBe true
            mixed(dt1, cls).single().message shouldContain "A DataType may only generalize another DataType"
        }

        test("class to class and interface to interface generalizations stay clean") {
            mixed(cls, UmlClass(id = "C2", name = "C2")).shouldBeEmpty()
            mixed(iface, UmlInterface(id = "I2", name = "I2")).shouldBeEmpty()
        }

        test("the generalization check reaches data types inside nested packages and counts each finding once") {
            val inner = UmlPackage(id = "inner", name = "inner", members = listOf(dt1, cls))
            val outer = UmlPackage(id = "outer", name = "outer", members = listOf(inner))
            ClassifierChecks
                .check(listOf(outer, generalization(dt1, cls)))
                .filter { it.code == UmlFindingCodes.CLASSIFIER_DATATYPE_GENERALIZATION } shouldHaveSize 1
        }

        test("redefinition checks accept a data type owner without a ClassCastException") {
            val redefining =
                UmlDataType(
                    id = "D1",
                    name = "D1",
                    redefinedClassifierIds = listOf("missing"),
                    attributes = listOf(property("D1.a").copy(redefinedPropertyId = "D2.b")),
                )
            val findings = Wave23Checks.redefinitionFindings(listOf(redefining, dt2))
            findings.map { it.code } shouldBe
                listOf(Wave23Checks.REDEFINITION_UNRESOLVED, Wave23Checks.REDEFINITION_UNRESOLVED)
        }

        test("template checks see data type template parameters") {
            val duplicated =
                UmlDataType(
                    id = "D",
                    name = "D",
                    templateParameters = listOf(UmlTemplateParameter(name = "T"), UmlTemplateParameter(name = "T")),
                )
            UmlReferenceChecks
                .templateProblems(listOf(duplicated))
                .map { it.code }
                .contains(UmlFindingCodes.DUPLICATE_TEMPLATE_PARAMETER) shouldBe true
        }

        test("a template binding between a data type and a class is reported as joining different kinds") {
            val template = UmlDataType(id = "T", name = "T", templateParameters = listOf(UmlTemplateParameter(name = "X")))
            val bound = UmlClass(id = "B", name = "B")
            val binding = UmlTemplateBinding(id = "bind", boundId = "B", templateId = "T")
            TemplateChecks
                .bindingFindings(listOf(template, bound, binding))
                .map { it.code } shouldBe listOf(TemplateChecks.TEMPLATE_BINDING_KIND_MISMATCH)
            TemplateChecks
                .bindingFindings(listOf(template, UmlDataType(id = "B2", name = "B2"), binding.copy(boundId = "B2")))
                .shouldBeEmpty()
        }
    })
