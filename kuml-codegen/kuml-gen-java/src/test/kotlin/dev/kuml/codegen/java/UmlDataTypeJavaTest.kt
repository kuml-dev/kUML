package dev.kuml.codegen.java

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files

/** UML-0047: a data type is generated like a value class. */
class UmlDataTypeJavaTest :
    FunSpec(body = {
        test("a data type becomes a Java class file named after it") {
            val dir = Files.createTempDirectory("kuml-datatype-java").toFile()
            try {
                val dataType =
                    UmlDataType(
                        id = "Money",
                        name = "Money",
                        attributes = listOf(UmlProperty(id = "Money.amount", name = "amount", type = UmlTypeRef(name = "Int"))),
                    )
                val files =
                    JavaCodeGenerator().generate(
                        diagram = KumlDiagram(name = "D", elements = listOf(dataType)),
                        outputDir = dir,
                        options = emptyMap(),
                    )
                val text = files.single().readText()
                files.single().name shouldContain "Money.java"
                text shouldContain "Money"
                text shouldContain "amount"
            } finally {
                dir.deleteRecursively()
            }
        }
    })
