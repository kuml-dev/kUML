package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

class XmiAllIdsTest :
    FunSpec({
        beforeSpec { EmfBootstrap.init() }

        fun model(extraName: String = "Car"): KumlModel =
            KumlModel(
                root =
                    KumlDiagram(
                        id = "d",
                        name = "d",
                        type = DiagramType.CLASS,
                        elements =
                            listOf(
                                UmlClass(
                                    id = "Car",
                                    name = extraName,
                                    templateParameters = listOf(UmlTemplateParameter(name = "E")),
                                    attributes =
                                        listOf(
                                            UmlProperty(
                                                id = "Car::engine",
                                                name = "engine",
                                                type = UmlTypeRef(name = "Engine", referencedId = "Engine"),
                                            ),
                                            UmlProperty(id = "Car::a b", name = "a<b>&ä", type = UmlTypeRef(name = "String")),
                                        ),
                                    operations =
                                        listOf(
                                            UmlOperation(
                                                id = "Car::drive",
                                                name = "drive",
                                                parameters =
                                                    listOf(
                                                        UmlParameter(id = "p1", name = "speed", type = UmlTypeRef(name = "Int")),
                                                        UmlParameter(id = "p2", name = "speed", type = UmlTypeRef(name = "Int")),
                                                    ),
                                            ),
                                        ),
                                ),
                                UmlClass(id = "Engine", name = "Engine"),
                                UmlClass(id = "Vehicle", name = "Vehicle"),
                                UmlGeneralization(id = "g", specificId = "Car", generalId = "Vehicle"),
                                UmlAssociation(
                                    id = "a",
                                    ends =
                                        listOf(
                                            UmlAssociationEnd(typeId = "Car", role = "car"),
                                            UmlAssociationEnd(typeId = "Engine", role = "engine"),
                                        ),
                                ),
                            ),
                    ),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun export(
            m: KumlModel,
            allIds: Boolean?,
        ): File {
            val f = Files.createTempFile("kuml-allids-", ".xmi").toFile()
            f.deleteOnExit()
            if (allIds == null) {
                XmiExporter().export(model = m, outputFile = f)
            } else {
                XmiExporter().export(model = m, outputFile = f, allIds = allIds)
            }
            return f
        }

        test("default and allIds=false are byte-identical and keep path references") {
            val a = export(model(), null).readBytes()
            val b = export(model(), false).readBytes()
            (a.contentEquals(b)) shouldBe true
            String(a, Charsets.UTF_8) shouldContain "//Car/@ownedTemplateSignature"
        }

        test("allIds=true: every element has a unique xmi:id and no path references remain") {
            val text = export(model(), true).readText()
            text shouldNotContain "//Car/"
            text shouldNotContain "\"//"
            val ids = Regex("xmi:id=\"([^\"]*)\"").findAll(text).map { it.groupValues[1] }.toList()
            ids.toSet() shouldHaveSize ids.size
            for (tag in listOf("ownedAttribute", "ownedOperation", "ownedParameter", "ownedTemplateSignature")) {
                Regex("<$tag\\b[^>]*>").findAll(text).toList().forEach { it.value shouldContain "xmi:id=" }
            }
        }

        test("allIds=true is deterministic") {
            export(model(), true).readBytes().contentEquals(export(model(), true).readBytes()) shouldBe true
        }

        test("roundtrip with allIds equals roundtrip without") {
            val plain = XmiImporter().import(export(model(), false))
            val withIds = XmiImporter().import(export(model(), true))
            withIds.root shouldBe plain.root
        }

        test("special characters in names give a reloadable file") {
            val f = export(model(), true)
            val reread = XmiImporter().import(f)
            val car = (reread.root as KumlDiagram).elements.filterIsInstance<UmlClass>().first { it.name == "Car" }
            car.attributes.map { it.name } shouldBe listOf("engine", "a<b>&ä")
        }

        test("old files with path references still import") {
            val f = export(model(), false)
            (XmiImporter().import(f).root as KumlDiagram).elements.filterIsInstance<UmlClass>() shouldHaveSize 3
        }
    })
