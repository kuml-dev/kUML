package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UNTYPED_TYPE_REF
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.isUntyped
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0038 in XMI: an untyped attribute leaves the UML2 type unset and reads back untyped. */
class UmlWave15XmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        test("untyped attribute roundtrips untyped, typed neighbour stays typed, no empty primitive type") {
            val cls =
                UmlClass(
                    id = "A",
                    name = "A",
                    attributes =
                        listOf(
                            UmlProperty(id = "A::n", name = "n", type = UNTYPED_TYPE_REF),
                            UmlProperty(id = "A::t", name = "t", type = UmlTypeRef(name = "String")),
                        ),
                )
            val model =
                KumlModel(
                    root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = listOf(cls)),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val file = File.createTempFile("kuml-wave15", ".xmi")
            try {
                XmiExporter().export(model = model, outputFile = file)
                file.readText() shouldNotContain "name=\"\""
                val back = XmiImporter().import(file)
                val attrs =
                    (back.root as KumlDiagram)
                        .elements
                        .filterIsInstance<UmlClass>()
                        .single()
                        .attributes
                attrs.map { it.type.isUntyped } shouldBe listOf(true, false)
            } finally {
                file.delete()
            }
        }
    })
