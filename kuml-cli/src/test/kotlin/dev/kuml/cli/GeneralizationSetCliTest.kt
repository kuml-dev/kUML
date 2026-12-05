package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

class GeneralizationSetCliTest :
    FunSpec(body = {
        val script = File("src/test/resources/gset/faulty.kuml.kts").absolutePath

        test(name = "validate reports the unknown member and the empty set") {
            val result = KumlCli().test(argv = listOf("validate", script))
            withClue(clue = result.output) { result.statusCode shouldBe 0 }
            result.output shouldContain "KUML-UML-W003"
            result.output shouldContain "KUML-UML-W006"
        }

        test(name = "render still draws the faulty diagram as SVG") {
            val out = File.createTempFile("kuml-gset-", ".svg")
            try {
                val result =
                    KumlCli().test(argv = listOf("render", script, "--format", "svg", "--output", out.absolutePath))
                withClue(clue = result.output) { result.statusCode shouldBe 0 }
                out.readText() shouldContain "<svg"
            } finally {
                out.delete()
            }
        }

        test(name = "LaTeX output has no fallback box for the set") {
            val out = File.createTempFile("kuml-gset-", ".tex")
            try {
                val result =
                    KumlCli().test(argv = listOf("render", script, "--format", "latex", "--output", out.absolutePath))
                withClue(clue = result.output) { result.statusCode shouldBe 0 }
                val tex = out.readText()
                tex shouldContain "Phone"
                tex shouldNotContain "broken"
                tex shouldNotContain "gset"
            } finally {
                out.delete()
            }
        }
    })
