package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.inheritedTemplateParameters
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0041: `RedefinableTemplateSignature.extendedSignature` follows the generalization on export and import. */
class UmlTemplateSpecializationXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun tpl(
            id: String,
            vararg names: String,
        ) = UmlClass(id = id, name = id, templateParameters = names.map { UmlTemplateParameter(name = it) })

        fun gen(
            specific: String,
            general: String,
        ) = UmlGeneralization(id = "$specific-gen-$general", specificId = specific, generalId = general)

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Pair<String, List<KumlElement>> {
            val file = File.createTempFile("kuml-extsig-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to (XmiImporter().import(file).root as KumlDiagram).elements
        }

        fun inherited(
            id: String,
            elements: List<KumlElement>,
        ) = inheritedTemplateParameters(classifierId = id, elements = elements).inherited.map { it.parameter.name to it.declaredById }

        test("the export writes extendedSignature and the import derives the same inherited parameters") {
            val (xml, back) = roundTrip(modelOf(tpl("A", "T"), tpl("B", "U"), gen("B", "A")))
            xml shouldContain "extendedSignature"
            inherited("B", back) shouldBe listOf("T" to "A")
        }

        test("a middle class without own parameters gets an empty signature and the chain stays whole") {
            val (xml, back) = roundTrip(modelOf(tpl("A", "T"), tpl("B"), tpl("C", "V"), gen("B", "A"), gen("C", "B")))
            xml.split("extendedSignature").size - 1 shouldBe 2
            inherited("C", back) shouldBe listOf("T" to "A")
            (back.filterIsInstance<UmlClass>().first { it.id == "B" }).templateParameters shouldBe emptyList()
        }

        test("a redefinition survives the round trip") {
            val (_, back) = roundTrip(modelOf(tpl("A", "T"), tpl("B", "T"), gen("B", "A")))
            val result = inheritedTemplateParameters(classifierId = "B", elements = back)
            result.redefined shouldBe setOf("T")
            result.inherited shouldBe emptyList()
        }

        test("a specialization of a plain class writes no signature, so existing XMI stays unchanged") {
            val (xml, _) = roundTrip(modelOf(UmlClass(id = "A", name = "A"), UmlClass(id = "B", name = "B"), gen("B", "A")))
            xml shouldNotContain "extendedSignature"
            xml shouldNotContain "ownedTemplateSignature"
        }

        test("a generalization cycle between templates is exported without an extended signature and without hanging") {
            val (xml, _) = roundTrip(modelOf(tpl("A", "T"), tpl("B", "U"), gen("A", "B"), gen("B", "A")))
            xml shouldNotContain "extendedSignature"
        }

        test("an extended signature without a generalization is not kept and does not crash the import") {
            val (xml, _) = roundTrip(modelOf(tpl("A", "T"), tpl("B", "U"), gen("B", "A")))
            val file = File.createTempFile("kuml-extsig-nogen-", ".xmi")
            file.deleteOnExit()
            file.writeText(
                xml
                    .replace(
                        Regex("<generalization[^>]*/>"),
                        "",
                    ).replace(Regex("<generalization[^>]*>.*?</generalization>", RegexOption.DOT_MATCHES_ALL), ""),
            )
            val back = (XmiImporter().import(file).root as KumlDiagram).elements
            back.filterIsInstance<UmlGeneralization>() shouldBe emptyList()
            inheritedTemplateParameters(classifierId = "B", elements = back).inherited shouldBe emptyList()
        }
    })
