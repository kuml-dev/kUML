package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.TemplateChecks
import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json

/** UML-0041: inherited template parameters derive from the generalization; nothing new is stored. */
class TemplateInheritanceTest :
    FunSpec(body = {
        fun tpl(
            id: String,
            vararg names: String,
        ) = UmlClass(id = id, name = id, templateParameters = names.map { UmlTemplateParameter(name = it) })

        fun gen(
            specific: String,
            general: String,
        ) = UmlGeneralization(id = "$specific-$general", specificId = specific, generalId = general)

        fun names(
            id: String,
            elements: List<KumlElement>,
        ) = inheritedTemplateParameters(classifierId = id, elements = elements).inherited.map { it.parameter.name to it.declaredById }

        test("a simple specialization inherits the parameters of its parent") {
            val all = listOf(tpl("A", "T"), tpl("B", "U"), gen("B", "A"))
            names("B", all) shouldBe listOf("T" to "A")
            names("A", all).shouldBeEmpty()
            (all[1] as UmlClass).allTemplateParameters(all).map { it.name } shouldBe listOf("T", "U")
        }

        test("a three-level chain passes parameters on transitively, parents first") {
            val all = listOf(tpl("A", "T"), tpl("B", "U"), tpl("C"), gen("B", "A"), gen("C", "B"))
            names("C", all) shouldBe listOf("T" to "A", "U" to "B")
        }

        test("a diamond passes the same parameter once and is no conflict") {
            val all = listOf(tpl("A", "T"), tpl("B"), tpl("C"), tpl("D"), gen("B", "A"), gen("C", "A"), gen("D", "B"), gen("D", "C"))
            val result = inheritedTemplateParameters(classifierId = "D", elements = all)
            result.inherited.map { it.parameter.name to it.declaredById } shouldBe listOf("T" to "A")
            result.conflicts.shouldBeEmpty()
        }

        test("the same name from different classifiers is a conflict") {
            val all = listOf(tpl("A", "T"), tpl("B", "T"), tpl("C"), gen("C", "A"), gen("C", "B"))
            inheritedTemplateParameters(classifierId = "C", elements = all).conflicts shouldBe listOf("T")
        }

        test("an own parameter of the same name redefines the inherited one") {
            val all = listOf(tpl("A", "T"), tpl("B", "T"), gen("B", "A"))
            val result = inheritedTemplateParameters(classifierId = "B", elements = all)
            result.redefined shouldBe setOf("T")
            result.inherited.shouldBeEmpty()
        }

        test("a redefinition resolves a conflict of two parents") {
            val all = listOf(tpl("A", "T"), tpl("B", "T"), tpl("C", "T"), gen("C", "A"), gen("C", "B"))
            inheritedTemplateParameters(classifierId = "C", elements = all).conflicts.shouldBeEmpty()
        }

        test("a parent that is no template passes on what its own parents inherit") {
            val all = listOf(tpl("G", "T"), UmlClass(id = "P", name = "P"), tpl("C", "U"), gen("P", "G"), gen("C", "P"))
            names("C", all) shouldBe listOf("T" to "G")
        }

        test("an element that cannot be a template and an unknown id inherit nothing") {
            val all = listOf(tpl("A", "T"), UmlActor(id = "Act", name = "Act"), gen("Act", "A"))
            names("Act", all).shouldBeEmpty()
            names("ghost", all).shouldBeEmpty()
        }

        test("a dangling general id is ignored") {
            names("B", listOf(tpl("B", "U"), gen("B", "ghost"))).shouldBeEmpty()
        }

        test("a cycle terminates and is flagged") {
            val all = listOf(tpl("A", "T"), tpl("B", "U"), gen("A", "B"), gen("B", "A"))
            inheritedTemplateParameters(classifierId = "A", elements = all).cyclic shouldBe true
            inheritedTemplateParameters(classifierId = "B", elements = all).cyclic shouldBe true
            inheritedTemplateParameters(classifierId = "A", elements = listOf(tpl("A"), gen("A", "A"))).cyclic shouldBe true
        }

        test("a very deep chain does not overflow the stack") {
            val classes = (0 until 500).map { tpl("C$it", "P$it") }
            val gens = (1 until 500).map { gen("C$it", "C${it - 1}") }
            val result = inheritedTemplateParameters(classifierId = "C499", elements = classes + gens)
            result.inherited.size shouldBe 499
            result.cyclic shouldBe false
        }

        test("a chain beyond the depth limit is reported as cyclic and terminates") {
            val n = UmlTemplateInheritance.MAX_DEPTH + 50
            val classes = (0 until n).map { tpl("C$it") }
            val gens = (1 until n).map { gen("C$it", "C${it - 1}") }
            inheritedTemplateParameters(classifierId = "C${n - 1}", elements = classes + gens).cyclic shouldBe true
        }

        test("bindings may name an inherited parameter; an unknown one is still an error") {
            val base = listOf(tpl("A", "T"), tpl("B", "U"), tpl("X"), gen("B", "A"))
            val ok =
                UmlTemplateBinding(
                    id = "b",
                    boundId = "X",
                    templateId = "B",
                    substitutions = listOf(UmlTemplateSubstitution(formal = "T", actual = "Int")),
                )
            UmlReferenceChecks.templateProblems(base + ok).shouldBeEmpty()
            val bad = ok.copy(substitutions = listOf(UmlTemplateSubstitution(formal = "Z", actual = "Int")))
            UmlReferenceChecks.templateProblems(base + bad).map { it.code } shouldBe listOf(UmlFindingCodes.UNKNOWN_TEMPLATE_PARAMETER)
        }

        test("W015 and W016 are reported, also for classes in a package, and not for plain specializations") {
            val inner = listOf(tpl("A", "T"), tpl("B", "T"), tpl("C", "T"), tpl("D"))
            val pkg = UmlPackage(id = "p", name = "p", members = inner)
            // Relationships are never package members, they sit next to the package.
            val found =
                TemplateChecks
                    .check(listOf(pkg, gen("B", "A"), gen("D", "A"), gen("D", "C")))
                    .map { it.code to it.subjectId }
            found shouldBe
                listOf(
                    TemplateChecks.TEMPLATE_PARAMETER_REDEFINES_INHERITED to "B",
                    TemplateChecks.INHERITED_TEMPLATE_PARAMETER_CONFLICT to "D",
                )
            TemplateChecks.check(listOf(tpl("A", "T"), tpl("B", "U"), gen("B", "A"))).shouldBeEmpty()
        }

        test("W011 also sees an inherited parameter hidden by an operation parameter") {
            val sub =
                UmlClass(
                    id = "B",
                    name = "B",
                    operations = listOf(UmlOperation(id = "m", name = "m", templateParameters = listOf(UmlTemplateParameter(name = "T")))),
                )
            TemplateChecks.check(listOf(tpl("A", "T"), sub, gen("B", "A"))).map { it.code } shouldBe
                listOf(TemplateChecks.TEMPLATE_PARAMETER_SHADOWED)
        }

        test("the JSON format is unchanged: a generalization between templates adds no field") {
            val json =
                Json {
                    serializersModule = UmlSerializersModule
                    classDiscriminator = "@type"
                    encodeDefaults = true
                }
            val serializer = PolymorphicSerializer(KumlElement::class)
            val text = json.encodeToString(serializer, tpl("B", "U"))
            text shouldBe
                """{"@type":"dev.kuml.uml.UmlClass","id":"B","name":"B","visibility":"PUBLIC","isAbstract":false,"attributes":[],"operations":[],"constraints":[],"stereotypes":[],"metadata":{},"appliedStereotypes":[],"templateParameters":[{"name":"U"}]}"""
            text shouldNotContain "inherited"
            text shouldNotContain "extended"
            val old = """{"@type":"dev.kuml.uml.UmlGeneralization","id":"g","specificId":"B","generalId":"A"}"""
            (json.decodeFromString(serializer, old) as UmlGeneralization).generalId shouldBe "A"
        }
    })
