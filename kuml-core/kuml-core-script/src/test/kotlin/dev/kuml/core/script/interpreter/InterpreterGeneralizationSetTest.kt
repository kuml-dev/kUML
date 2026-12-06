package dev.kuml.core.script.interpreter

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.dsl.GeneralizationSetStyle
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.generalizationSet
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class InterpreterGeneralizationSetTest :
    FunSpec(body = {
        fun eval(source: String): EvaluatedScript = InterpreterScriptEvaluator.evaluate(source = source, fileName = "gset.kuml.kts")

        fun diagramOf(source: String): KumlDiagram {
            val result = eval(source = source)
            require(result is EvaluatedScript.Success) { "failed: $result\n$source" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun script(body: String): String =
            """
            classDiagram(name = "Devices") {
                val device = classOf(name = "Device")
                val phone = classOf(name = "Phone")
                val tablet = classOf(name = "Tablet")
                val category = classOf(name = "DeviceCategory")
                $body
            }
            """.trimIndent()

        val expected =
            classDiagram(name = "Devices") {
                val device = classOf(name = "Device")
                val phone = classOf(name = "Phone")
                val tablet = classOf(name = "Tablet")
                val category = classOf(name = "DeviceCategory")
                val g = generalization(specific = tablet, general = device)
                generalizationSet(
                    name = "category",
                    isCovering = true,
                    isDisjoint = true,
                    powertype = category,
                    sharedTarget = true,
                ) {
                    generalization(specific = phone, general = device)
                    include(generalization = g)
                    include(generalizationId = "other")
                }
            }

        test(name = "all parameters and both include forms match the compiled DSL") {
            val actual =
                diagramOf(
                    source =
                        script(
                            body =
                                """
                                val g = generalization(specific = tablet, general = device)
                                generalizationSet(name = "category", isCovering = true, isDisjoint = true, powertype = category, sharedTarget = true) {
                                    generalization(specific = phone, general = device)
                                    include(generalization = g)
                                    include(generalizationId = "other")
                                }
                                """.trimIndent(),
                        ),
                )
            actual.elements shouldBe expected.elements
        }

        test(name = "interpreter printer output is read back with the same sets and generalizations") {
            val reread = diagramOf(source = InterpreterUmlModelDslPrinter.print(expected))
            reread.elements.filterIsInstance<UmlGeneralizationSet>() shouldBe
                expected.elements.filterIsInstance<UmlGeneralizationSet>()
            reread.elements.filterIsInstance<UmlGeneralization>() shouldContainExactlyInAnyOrder
                expected.elements.filterIsInstance<UmlGeneralization>()
        }

        test(name = "wrong forms fail with a readable message") {
            val cases =
                mapOf(
                    "generalizationSet(powertype = category, powertypeId = \"x\")" to "not both",
                    "generalizationSet { classOf(name = \"Z\") }" to "classOf",
                    "generalizationSet { include(generalization = device) }" to "not a generalization handle",
                )
            cases.forEach { (body, message) ->
                val failure = eval(source = script(body = body)) as EvaluatedScript.Failure
                failure.toString() shouldContain message
            }
        }

        test(name = "style, constraints, powertypeText and label match the compiled DSL and survive the printer") {
            val expectedNew =
                classDiagram(name = "Devices") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    generalization(specific = tablet, general = device, label = "free")
                    generalizationSet(
                        name = "kind",
                        style = GeneralizationSetStyle.PER_ARROW,
                        constraints = "incomplete",
                        powertypeText = "TreeSpecies",
                    ) {
                        generalization(specific = phone, general = device, label = "x")
                    }
                }
            val actual =
                diagramOf(
                    source =
                        """
                        classDiagram(name = "Devices") {
                            val device = classOf(name = "Device")
                            val phone = classOf(name = "Phone")
                            val tablet = classOf(name = "Tablet")
                            generalization(specific = tablet, general = device, label = "free")
                            generalizationSet(name = "kind", style = GeneralizationSetStyle.PER_ARROW, constraints = "incomplete", powertypeText = "TreeSpecies") {
                                generalization(specific = phone, general = device, label = "x")
                            }
                        }
                        """.trimIndent(),
                )
            actual.elements shouldBe expectedNew.elements
            diagramOf(source = InterpreterUmlModelDslPrinter.print(expectedNew)).elements shouldBe expectedNew.elements
        }

        test(name = "a style together with sharedTarget = true fails with the DSL message and the line") {
            val result =
                eval(
                    source =
                        script(
                            body = "generalizationSet(name = \"k\", style = GeneralizationSetStyle.PER_ARROW, sharedTarget = true) {}",
                        ),
                )
            result.toString() shouldContain "style = PER_ARROW needs separate arrowheads; remove sharedTarget = true"
        }
    })
