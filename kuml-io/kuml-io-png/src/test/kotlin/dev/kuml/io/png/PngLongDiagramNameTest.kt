package dev.kuml.io.png

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Size
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** The root `<title>` stands outside the start tag, so a very long diagram name must not disturb the viewBox lookup. */
class PngLongDiagramNameTest :
    FunSpec({
        test("a 10000 character diagram name keeps the viewBox aspect ratio") {
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 600f, height = 200f),
                    nodes = emptyMap(),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            fun image(name: String) =
                javax.imageio.ImageIO.read(
                    KumlPngRenderer
                        .toPng(
                            diagram = KumlDiagram(name = name),
                            layoutResult = layout,
                            options = PngRenderOptions(widthPx = 600),
                        ).inputStream(),
                )

            val short = image(name = "D")
            val long = image(name = "x".repeat(10_000))
            long.width shouldBe short.width
            long.height shouldBe short.height
        }
    })
