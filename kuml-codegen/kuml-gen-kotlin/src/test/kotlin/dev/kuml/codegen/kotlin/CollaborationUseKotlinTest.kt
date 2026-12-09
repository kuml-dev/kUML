package dev.kuml.codegen.kotlin

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files

/** UML-0045: collaboration uses are modelling notation; the generated code does not change. */
class CollaborationUseKotlinTest :
    FunSpec(body = {
        fun generate(vararg elements: KumlElement): Map<String, String> {
            val dir = Files.createTempDirectory("kuml-collab-kotlin").toFile()
            try {
                return KotlinCodeGenerator()
                    .generate(diagram = KumlDiagram(name = "D", elements = elements.toList()), outputDir = dir, options = emptyMap())
                    .associate { it.name to it.readText() }
            } finally {
                dir.deleteRecursively()
            }
        }

        test("a class with uses and a representation generates the same code as without") {
            val attribute = UmlProperty(id = "S.user", name = "user", type = UmlTypeRef(name = "String"))
            val plain = UmlClass(id = "S", name = "S", attributes = listOf(attribute))
            val withUse =
                plain.copy(
                    collaborationUses = listOf(UmlCollaborationUse(id = "S::u", name = "u", typeId = "Auth")),
                    representationId = "S::u",
                )
            generate(withUse) shouldBe generate(plain)
        }
    })
