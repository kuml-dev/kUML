package dev.kuml.codegen.java

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files

/** UML-0032 in the Java generator: no modifier for an unspecified operation (effectively package-private). */
class UmlWave12JavaTest :
    FunSpec(body = {
        test("an unspecified visibility emits no modifier, a public one still emits public") {
            val cls =
                UmlClass(
                    id = "I",
                    name = "I",
                    operations =
                        listOf(
                            UmlOperation(
                                id = "I::u",
                                name = "u",
                                visibility = Visibility.UNSPECIFIED,
                                returnType = UmlTypeRef(name = "String"),
                            ),
                            UmlOperation(id = "I::p", name = "p", visibility = Visibility.PUBLIC, returnType = UmlTypeRef(name = "String")),
                        ),
                )
            val out = Files.createTempDirectory("kuml-wave12-java").toFile()
            try {
                val lines =
                    JavaCodeGenerator()
                        .generate(diagram = KumlDiagram(name = "D", elements = listOf(cls)), outputDir = out, options = emptyMap())
                        .single()
                        .readText()
                        .lines()
                lines.any { it == "    String u() {" } shouldBe true
                lines.any { it == "    public String p() {" } shouldBe true
            } finally {
                out.deleteRecursively()
            }
        }
    })
