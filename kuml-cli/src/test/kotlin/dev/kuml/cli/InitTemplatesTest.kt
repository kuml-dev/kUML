package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.mcp.examples.StarterExamples
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files

/**
 * Every template offered by `kuml init` must pass `kuml validate` and `kuml render`. The templates
 * change with `scripts/sync-vault-examples.sh`; this test guards them.
 */
class InitTemplatesTest :
    FunSpec({
        val root: File = Files.createTempDirectory("kuml-init-templates-").toFile()
        afterSpec { root.deleteRecursively() }

        test("the parameterisation below is not empty") {
            StarterExamples.all().size shouldBeGreaterThanOrEqual 35
        }

        for (starter in StarterExamples.all()) {
            test("init, validate and render: ${starter.id}") {
                val dir = File(root, starter.id.replace('/', '-')).apply { mkdirs() }
                val script = File(dir, "x.kuml.kts")

                val init = KumlCli().test(listOf("init", "--type", starter.id, script.absolutePath))
                withClue(init.output) { init.statusCode shouldBe 0 }

                val validate = KumlCli().test(listOf("validate", script.absolutePath))
                withClue(validate.output) { validate.statusCode shouldBe 0 }

                val out = File(dir, "out").apply { mkdirs() }
                val render = KumlCli().test(listOf("render", script.absolutePath, "-o", File(out, "d.svg").absolutePath))
                withClue(render.output) { render.statusCode shouldBe 0 }

                val images = out.listFiles { file -> file.name.endsWith(".svg") }.orEmpty().toList()
                images.shouldNotBeEmpty()
                images.forEach { it.readText() shouldContain "<svg" }
            }
        }
    })
