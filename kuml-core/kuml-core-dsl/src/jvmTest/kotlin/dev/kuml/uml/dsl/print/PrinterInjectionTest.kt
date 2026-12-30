package dev.kuml.uml.dsl.print

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain

/** Ids and names of a model may be hostile (a reverse plugin builds it); the printed script is executed later. */
class PrinterInjectionTest :
    FunSpec({

        val evil = "x'\n    println(\"pwned\")\r    println(\"pwned\")\n//"

        fun print(
            vararg elements: KumlElement,
            type: DiagramType = DiagramType.DEPLOYMENT,
        ) = UmlModelDslPrinter.print(KumlDiagram(name = "d", type = type, elements = elements.toList()))

        fun injected(printed: String) = printed.split('\n', '\r').filter { it.trimStart().startsWith("println") }

        test("a hostile id cannot leave a TODO comment of a deployment diagram") {
            val cases: Map<String, List<KumlElement>> =
                mapOf(
                    "nested element" to
                        listOf(UmlNode(id = "n", name = "n", children = listOf(UmlArtifact(id = evil, name = "a")))),
                    "further classifier" to
                        listOf(
                            UmlInstanceSpecification(
                                id = evil,
                                name = "i",
                                classifierIds = listOf("a", "b"),
                                classifierNames = listOf("A", "B"),
                                deploymentKind = UmlDeploymentInstanceKind.NODE,
                            ),
                        ),
                    "manifestation" to listOf(UmlManifestation(id = evil, artifactId = "?", utilizedElementId = "?")),
                    "communication path" to listOf(UmlCommunicationPath(id = evil, end1Id = "?", end2Id = "?")),
                    "deployment specification" to listOf(UmlDeploymentSpecification(id = evil, name = "s", deploymentId = "?")),
                )
            cases.forEach { (label, elements) ->
                val printed = print(*elements.toTypedArray())
                printed shouldContain "// TODO"
                printed shouldContain label
                injected(printed).shouldBeEmpty()
            }
        }

        test("control and bidi characters of names are escaped") {
            val hostile = "a\u001b[2J\u0000b\u0085c\u007fd\u061c\u200e\u200f\u202a\u202e\u2066\u2069e"
            val printed = print(UmlClass(id = "c", name = hostile), type = DiagramType.CLASS)
            printed shouldContain
                "\"a\\u001b[2J\\u0000b\\u0085c\\u007fd\\u061c\\u200e\\u200f\\u202a\\u202e\\u2066\\u2069e\""
        }
    })
