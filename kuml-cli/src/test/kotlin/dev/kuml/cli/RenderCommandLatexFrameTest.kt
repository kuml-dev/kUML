package dev.kuml.cli

import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

/** UML-0070: the `--latex-frame` flag reaches the renderer; without it the output has no frame. */
class RenderCommandLatexFrameTest :
    FunSpec({
        beforeEach {
            LayoutEngineRegistry.clear()
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
        }
        afterEach { LayoutEngineRegistry.clear() }

        fun render(frame: Boolean): String {
            val dir = Files.createTempDirectory("kuml-latex-frame-test")
            val out = dir.resolve("out.tex")
            try {
                RenderPipeline.run(
                    input = File("src/test/resources/minimal.kuml.kts"),
                    output = out,
                    format = "latex",
                    width = 1024,
                    themeName = "kuml",
                    layoutEngineOverride = null,
                    latexFrame = frame,
                )
                return out.toFile().readText()
            } finally {
                out.toFile().delete()
                dir.toFile().delete()
            }
        }

        test("with latexFrame the class diagram gets its frame and name tab") {
            val tex = render(frame = true)
            tex shouldContain "\\draw[line width=0.6pt]"
            tex shouldContain "{class: "
        }

        test("without latexFrame there is no frame") {
            val tex = render(frame = false)
            tex shouldNotContain "{class: "
        }
    })
