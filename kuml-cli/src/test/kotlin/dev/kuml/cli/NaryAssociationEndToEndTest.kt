package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

/** UML-0053 (wave 32): a script with `naryAssociation` validates without W009 and renders a diamond. */
class NaryAssociationEndToEndTest :
    FunSpec({
        val script =
            """
            classDiagram(name = "Enrolment") {
                val student = classOf(name = "Student")
                val course = classOf(name = "Course")
                val term = classOf(name = "Term")
                naryAssociation(name = "Enrolment", id = "Enrolment") {
                    end(type = student, role = "learner", multiplicity = "0..*")
                    end(type = course)
                    end(type = term, navigable = false)
                }
            }
            """.trimIndent()

        test("kuml validate reports no W009, kuml render draws the diamond and the three end lines") {
            val dir = Files.createTempDirectory("kuml-nary-e2e")
            val input = dir.resolve("nary.kuml.kts").toFile().apply { writeText(script) }
            val validation = KumlCli().test(listOf("validate", input.absolutePath))
            validation.statusCode shouldBe 0
            validation.output shouldNotContain "W009"

            val out = dir.resolve("out.svg")
            RenderPipeline.run(input = input, output = out, format = "svg", width = 1024, themeName = "kuml", layoutEngineOverride = null)
            val svg = File(out.toString()).readText()
            svg shouldContain "class=\"uml-nary-association\""
            Regex("uml-nary-end").findAll(svg).count() shouldBe 3
            dir.toFile().deleteRecursively()
        }
    })
