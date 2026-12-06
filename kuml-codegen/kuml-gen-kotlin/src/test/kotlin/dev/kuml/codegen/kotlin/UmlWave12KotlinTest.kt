package dev.kuml.codegen.kotlin

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files

/** UML-0032 and UML-0026 in the Kotlin generator: no modifier for an unspecified visibility, symbolic bound is a list. */
class UmlWave12KotlinTest :
    FunSpec(body = {
        fun generate(vararg elements: dev.kuml.core.model.KumlElement): String {
            val dir = Files.createTempDirectory("kuml-wave12-kotlin").toFile()
            try {
                return KotlinCodeGenerator()
                    .generate(diagram = KumlDiagram(name = "D", elements = elements.toList()), outputDir = dir, options = emptyMap())
                    .single()
                    .readText()
            } finally {
                dir.deleteRecursively()
            }
        }

        test("an unspecified visibility emits no modifier and no leading space; a private one still emits private") {
            val cls =
                UmlClass(
                    id = "A",
                    name = "A",
                    visibility = Visibility.UNSPECIFIED,
                    operations =
                        listOf(
                            UmlOperation(id = "A::u", name = "u", visibility = Visibility.UNSPECIFIED),
                            UmlOperation(id = "A::p", name = "p", visibility = Visibility.PRIVATE),
                        ),
                )
            val src = generate(cls)
            src.lines().any { it.startsWith("class A") } shouldBe true
            src shouldContain "    fun u(): Unit"
            src shouldContain "    private fun p(): Unit"
            src.lines().none { it.startsWith(" class") || it.startsWith("     fun") } shouldBe true
        }

        test("an unspecified interface visibility emits no modifier") {
            val src = generate(UmlInterface(id = "I", name = "I", visibility = Visibility.UNSPECIFIED))
            src.lines().any { it.startsWith("interface I") } shouldBe true
        }

        test("a symbolic upper bound maps to a list, like an unbounded one") {
            val cls =
                UmlClass(
                    id = "A",
                    name = "A",
                    attributes =
                        listOf(
                            UmlProperty(
                                id = "A::xs",
                                name = "xs",
                                type = UmlTypeRef(name = "Int"),
                                multiplicity = Multiplicity(lower = 0, upper = null, upperSymbol = "k"),
                            ),
                        ),
                )
            generate(cls) shouldContain "List<Int>"
        }
    })
