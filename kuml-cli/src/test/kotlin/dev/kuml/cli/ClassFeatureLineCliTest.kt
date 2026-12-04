package dev.kuml.cli

import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files

/** UML-0010/0011/0012 end to end: DSL script, interpreter, diagram config and SVG renderer. */
class ClassFeatureLineCliTest :
    FunSpec({
        beforeEach {
            LayoutEngineRegistry.clear()
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
        }
        afterEach { LayoutEngineRegistry.clear() }

        test("showVisibility = false, multiplicity, readOnly and a blank type reach the SVG") {
            val dir = Files.createTempDirectory("kuml-feature-line").toFile()
            try {
                val input = dir.resolve("d.kuml.kts")
                input.writeText(
                    """
                    classDiagram("Features") {
                        showVisibility = false
                        classOf("Sample") {
                            attribute("optional", "Int", multiplicity = Multiplicity(0, 1))
                            attribute("fixed", "Int", isReadOnly = true)
                            attribute("untyped", "")
                        }
                    }
                    """.trimIndent(),
                )
                val out = dir.resolve("d.svg")
                RenderPipeline.run(input = input, output = out.toPath(), format = "svg", width = 800, themeName = "kuml")
                val svg = out.readText().lines().joinToString("\n") { it.trim() }
                svg shouldContain "\noptional: Int [0..1]\n"
                svg shouldContain "\nfixed: Int {readOnly}\n"
                svg shouldContain "\nuntyped\n"
                svg shouldNotContain "- optional"
            } finally {
                dir.deleteRecursively()
            }
        }
    })
