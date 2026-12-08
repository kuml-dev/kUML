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

        test(name = "LaTeX output shows the set as a label and has no fallback box for it") {
            val out = File.createTempFile("kuml-gset-", ".tex")
            try {
                val result =
                    KumlCli().test(argv = listOf("render", script, "--format", "latex", "--output", out.absolutePath))
                withClue(clue = result.output) { result.statusCode shouldBe 0 }
                val tex = out.readText()
                tex shouldContain "Phone"
                // UML-0068: the set name is a label at the arrow, not a class box.
                tex shouldContain "{broken}"
                tex shouldNotContain "(n_broken)"
                tex shouldNotContain "{nothing}"
                tex shouldNotContain "gset"
            } finally {
                out.delete()
            }
        }

        test(name = "a per-arrow set renders end to end with its constraint and power type text") {
            val perArrow = File("src/test/resources/gset/per-arrow.kuml.kts").absolutePath
            val out = File.createTempFile("kuml-gset-", ".svg")
            try {
                val result =
                    KumlCli().test(argv = listOf("render", perArrow, "--format", "svg", "--output", out.absolutePath))
                withClue(clue = result.output) { result.statusCode shouldBe 0 }
                val svg = out.readText()
                svg shouldContain "kind:TreeSpecies"
                svg shouldContain "{incomplete}"
                svg shouldContain "conifer"
                Regex("<polyline[^>]*stroke-dasharray").findAll(svg).count() shouldBe 0
                Regex("<polygon").findAll(svg).count() shouldBe 2
            } finally {
                out.delete()
            }
        }

        fun renderSvg(resource: String): String {
            val script = File("src/test/resources/gset/$resource").absolutePath
            val out = File.createTempFile("kuml-gset-", ".svg")
            try {
                val result = KumlCli().test(argv = listOf("render", script, "--format", "svg", "--output", out.absolutePath))
                withClue(clue = result.output) { result.statusCode shouldBe 0 }
                return out.readText()
            } finally {
                out.delete()
            }
        }

        test(name = "UML-0036 a first-arrow set labels only the first arrow, through the interpreter") {
            val svg = renderSvg(resource = "first-arrow.kuml.kts")
            Regex(">\\s*kind\\s*<").findAll(svg).count() shouldBe 1
            svg shouldContain "{complete, disjoint}"
            svg shouldContain "conifer"
            Regex("<polygon").findAll(svg).count() shouldBe 3
        }

        test(name = "UML-0037 and UML-0038 a bound name and untyped attributes render end to end") {
            val svg = renderSvg(resource = "untyped-bound.kuml.kts").replace("&lt;", "<").replace("&gt;", ">")
            svg shouldContain "DieselCar : Car<E -> Diesel>"
            svg shouldContain "- n"
            svg shouldContain "- m = 5"
            svg shouldContain "- k [0..1]"
            svg shouldNotContain "- n :"
        }
    })
