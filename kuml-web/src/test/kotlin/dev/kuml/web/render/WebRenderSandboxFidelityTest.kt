package dev.kuml.web.render

import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.web.api.Examples
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** Every bundled example renders to the same SVG through the sandbox pool as in-process (codec fidelity). */
class WebRenderSandboxFidelityTest :
    FunSpec({
        // Themes/layout engines are registered once per server start; without this the test only passed
        // when another spec had already registered them (order-dependent, failed on the CI runner).
        beforeSpec { EngineRegistration.ensure() }
        val pool = ScriptEvaluators.forMode("pool")
        val local = ScriptEvaluators.forMode("in-process")
        Examples.list().forEach { meta ->
            test("example '${meta.name}' renders identically through the sandbox") {
                val source = Examples.source(meta.name)!!
                val a =
                    WebRenderPipeline.render(
                        script = source,
                        format = "svg",
                        themeName = null,
                        layoutOverride = null,
                        evaluator = local,
                    )
                val b = WebRenderPipeline.render(script = source, format = "svg", themeName = null, layoutOverride = null, evaluator = pool)
                a.shouldBeInstanceOf<WebRenderResult.Svg>()
                b.shouldBeInstanceOf<WebRenderResult.Svg>()
                b.svg shouldBe a.svg
            }
        }
    })
