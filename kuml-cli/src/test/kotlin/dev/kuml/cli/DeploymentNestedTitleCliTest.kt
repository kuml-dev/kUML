package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files

/** The title of a node that holds nested nodes moves aside when an edge runs through it. */
class DeploymentNestedTitleCliTest :
    FunSpec({
        fun titleAnchor(body: String): String {
            val dir = Files.createTempDirectory("kuml-nested-title-").toFile()
            val input = dir.resolve("d.kuml.kts").apply { writeText("deploymentDiagram(name = \"S\") {\n$body\n}") }
            val out = dir.resolve("d.svg")
            KumlCli().test(listOf("render", input.absolutePath, "--format", "svg", "-o", out.absolutePath)).statusCode shouldBe 0
            return Regex("<text[^>]*text-anchor=\"(\\w+)\"[^>]*>\\s*App Server\\s*<")
                .find(out.readText())!!
                .groupValues[1]
        }

        val nodes =
            """
            lateinit var runtime: UmlNode
            val server = device(name = "App Server") {
                runtime = executionEnvironment(name = "Container Runtime")
            }
            val jar = artifact(name = "order-service.jar")
            """.trimIndent()

        test("a deploy edge to a nested node moves the parent's title to the side") {
            titleAnchor("$nodes\ndeploy(artifact = jar, node = runtime)") shouldBe "start"
        }

        test("without an edge through it the title stays centred") {
            titleAnchor(nodes) shouldBe "middle"
        }
    })
