package dev.kuml.io.latex.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.note.Pdflatex
import dev.kuml.io.latex.uml.GeneralizationSetLatexFixtures.styled
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Point
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlSubstitution
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Compiles [tex] with pdflatex (no shell escape, no shell, 60 s limit) and returns the log; fails on a non-zero exit. */
private fun compile(
    name: String,
    tex: String,
): String {
    val dir = Files.createTempDirectory("kuml-genset-pdf-").toFile()
    try {
        File(dir, "$name.tex").writeText(tex)
        val process =
            ProcessBuilder(Pdflatex.requireExecutable().path, "-no-shell-escape", "-interaction=nonstopmode", "-halt-on-error", "$name.tex")
                .directory(dir)
                .redirectErrorStream(true)
                .start()
        process.outputStream.close()
        val output = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("pdflatex timed out for $name")
        }
        check(process.exitValue() == 0) { "pdflatex failed for $name:\n${output.takeLast(2000)}" }
        File(dir, "$name.pdf").exists() shouldBe true
        return output
    } finally {
        dir.deleteRecursively()
    }
}

/**
 * Builds real PDFs from generalization sets (UML-0068) and substitution (UML-0072). Without a TeX installation the
 * tests are skipped (the marker in the test name lets CI tell a skip from a run).
 */
class GeneralizationSetPdfBuildTest :
    StringSpec({
        val tex = Pdflatex.enabled

        "generalization sets of every style compile (skipped when TeX is not installed)".config(enabled = tex) {
            val fixtures =
                mapOf(
                    "cross" to
                        GeneralizationSetLatexFixtures.devices(
                            set = { copy(isCovering = true, isDisjoint = true, powertypeId = "Cat") },
                        ),
                    "per-arrow" to
                        GeneralizationSetLatexFixtures.devices(
                            set = { copy(isDisjoint = true).styled(style = "perArrow") },
                        ),
                    "first-arrow" to
                        GeneralizationSetLatexFixtures.devices(
                            set = { copy(isDisjoint = true).styled(style = "firstArrow") },
                        ),
                    "shared" to
                        GeneralizationSetLatexFixtures.devices(
                            set = { copy(isCovering = true, isDisjoint = true).styled(shared = true) },
                            sharedTip = true,
                        ),
                    "hostile" to
                        GeneralizationSetLatexFixtures.devices(
                            set = { copy(name = "a_b & 50% {x} #1 \\input{x} \$y\$", isCovering = true) },
                        ),
                )
            for ((name, fixture) in fixtures) {
                val doc =
                    KumlLatexRenderer.toLatex(
                        diagram = fixture.diagram,
                        layoutResult = fixture.layout,
                        options = LatexRenderOptions(standalone = true),
                    )
                val log = compile(name = "genset-$name", tex = doc)
                log shouldNotContain "Undefined control sequence"
                log shouldNotContain "shell escape"
            }
        }

        "substitution compiles with the open arrowhead (skipped when TeX is not installed)".config(enabled = tex) {
            val fixture = GeneralizationSetLatexFixtures.devices()
            val diagram =
                KumlDiagram(
                    name = "sub",
                    elements =
                        fixture.diagram.elements.filterIsInstance<UmlClass>() +
                            UmlSubstitution(id = "sub1", clientId = "Phone", supplierId = "Device"),
                )
            val layout: LayoutResult =
                fixture.layout.copy(
                    edges =
                        mapOf(
                            EdgeId("sub1") to EdgeRoute.Direct(source = Point(x = 50f, y = 200f), target = Point(x = 220f, y = 60f)),
                        ),
                )
            val doc = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout, options = LatexRenderOptions(standalone = true))
            val log = compile(name = "substitution", tex = doc)
            log shouldNotContain "Undefined control sequence"
        }
    })
