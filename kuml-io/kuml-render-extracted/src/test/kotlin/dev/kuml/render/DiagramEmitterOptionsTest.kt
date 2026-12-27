package dev.kuml.render

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.dsl.sysml2Model
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave A1f: the `options` parameter of [DiagramEmitter.svg] (the desktop simulation adds hidden overlays with it). */
class DiagramEmitterOptionsTest :
    FunSpec({
        ExtractedDiagramRenderer.ensureRegistries()
        val theme = checkNotNull(ThemeRegistry.get("kuml"))
        val model =
            sysml2Model(name = "Cycle") {
                val initial = stateDef(name = "Initial", isInitial = true)
                val red = stateDef(name = "Red")
                val green = stateDef(name = "Green")
                transition(name = "init", source = initial, target = red)
                transition(name = "go", source = red, target = green, trigger = "next")
                stmDiagram(name = "D") {
                    include(state = initial)
                    include(state = red)
                    include(state = green)
                }
            }
        val diagram = model.diagrams.filterIsInstance<StmDiagram>().single()
        val prepared = DiagramPreparation.prepare(extracted = ExtractedDiagram.Sysml2(model = model, diagram = diagram))

        fun viewBox(svg: String): String = checkNotNull(Regex("viewBox=\"[^\"]*\"").find(svg)).value

        test("the default options are the prepared ones") {
            DiagramEmitter.svg(prepared = prepared, theme = theme) shouldBe
                DiagramEmitter.svg(prepared = prepared, theme = theme, options = prepared.svgOptions)
        }

        test("highlight ids add hidden overlays and keep the canvas") {
            val layout = checkNotNull(prepared.layoutResult)
            val plain = DiagramEmitter.svg(prepared = prepared, theme = theme)
            val highlighted =
                DiagramEmitter.svg(
                    prepared = prepared,
                    theme = theme,
                    options =
                        prepared.svgOptions.copy(
                            preparedHighlightVertexIds =
                                layout.nodes.keys
                                    .map { it.value }
                                    .toSet(),
                            preparedHighlightEdgeIds =
                                layout.edges.keys
                                    .map { it.value }
                                    .toSet(),
                        ),
                )
            plain shouldNotContain "highlight-edge-"
            highlighted shouldContain "visibility=\"hidden\""
            highlighted shouldContain "highlight-edge-"
            viewBox(highlighted) shouldBe viewBox(plain)
        }
    })
