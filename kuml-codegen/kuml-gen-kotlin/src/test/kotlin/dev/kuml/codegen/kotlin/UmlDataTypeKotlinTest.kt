package dev.kuml.codegen.kotlin

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files

/** UML-0047: a data type becomes a data class, or a plain class when it has operations or a parent. */
class UmlDataTypeKotlinTest :
    FunSpec(body = {
        fun generate(vararg elements: KumlElement): Map<String, String> {
            val dir = Files.createTempDirectory("kuml-datatype-kotlin").toFile()
            try {
                return KotlinCodeGenerator()
                    .generate(diagram = KumlDiagram(name = "D", elements = elements.toList()), outputDir = dir, options = emptyMap())
                    .associate { it.name to it.readText() }
            } finally {
                dir.deleteRecursively()
            }
        }

        val amount = UmlProperty(id = "Money.amount", name = "amount", type = UmlTypeRef(name = "Int"))

        test("a data type with attributes and no operations is a data class") {
            val src = generate(UmlDataType(id = "Money", name = "Money", attributes = listOf(amount))).getValue("Money.kt")
            src shouldContain "data class Money("
            src shouldContain "val amount: Int"
        }

        test("a data type with an operation is a plain class") {
            val src =
                generate(
                    UmlDataType(
                        id = "Money",
                        name = "Money",
                        attributes = listOf(amount),
                        operations = listOf(UmlOperation(id = "Money.plus()", name = "plus")),
                    ),
                ).getValue("Money.kt")
            src shouldNotContain "data class"
            src shouldContain "class Money"
            src shouldContain "fun plus()"
        }

        test("a data type that generalizes another is a plain class that names its parent") {
            val files =
                generate(
                    UmlDataType(id = "Base", name = "Base", attributes = listOf(amount)),
                    UmlDataType(id = "Derived", name = "Derived", attributes = listOf(amount.copy(id = "Derived.amount"))),
                    UmlGeneralization(id = "g", specificId = "Derived", generalId = "Base"),
                )
            files.keys shouldBe setOf("Base.kt", "Derived.kt")
            files.getValue("Derived.kt") shouldNotContain "data class"
            // Wave F2: the subclass hands the inherited parameter on, and its parent is open.
            files.getValue("Derived.kt") shouldContain ": Base(amount)"
            files.getValue("Base.kt") shouldContain "open class Base"
            files.getValue("Base.kt") shouldNotContain "data class"
        }
    })
