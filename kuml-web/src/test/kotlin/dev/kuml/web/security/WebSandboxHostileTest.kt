package dev.kuml.web.security

import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.web.render.WebRenderPipeline
import dev.kuml.web.render.WebRenderResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.util.UUID

/**
 * Hostile scripts go through the real sandbox worker pool (never in-process). The first script defeats the regex
 * guard on purpose (whitespace inside `java . io`), so only the sandbox stands between it and the server's disk.
 */
class WebSandboxHostileTest :
    FunSpec({
        val pool = ScriptEvaluators.forMode("pool")

        test("a guard-evading file write has no effect on the server's filesystem") {
            // Without an OS cage (CI best-effort opt-out, Windows) only process/heap/timeout containment applies.
            val caged =
                System.getenv("KUML_MCP_SANDBOX_OS_ISOLATION")?.trim()?.lowercase() != "best-effort" &&
                    !System.getProperty("os.name").lowercase().contains("win") &&
                    System.getenv("CI") != "true"
            if (!caged) return@test
            val target = File(System.getProperty("java.io.tmpdir"), "kuml-s1-hostile-${UUID.randomUUID()}")
            val script =
                """
                java . io . FileOutputStream("${target.absolutePath}").close()
                classDiagram(name = "X") { classOf(name = "A") }
                """.trimIndent()
            val result =
                WebRenderPipeline.render(
                    script = script,
                    format = "svg",
                    themeName = null,
                    layoutOverride = null,
                    evaluator = pool,
                )
            target.exists() shouldBe false
            result.shouldBeInstanceOf<WebRenderResult.Error>()
        }

        test("an endless script is aborted with a sanitised timeout error") {
            val script = "while (true) {}\nclassDiagram(name = \"X\") { classOf(name = \"A\") }"
            val started = System.currentTimeMillis()
            val result =
                WebRenderPipeline.render(
                    script = script,
                    format = "svg",
                    themeName = null,
                    layoutOverride = null,
                    evaluator = pool,
                )
            val error = result.shouldBeInstanceOf<WebRenderResult.Error>()
            (System.currentTimeMillis() - started < 15_000L + 30_000L) shouldBe true
            (error.message.contains("/Users") || error.message.contains("Exception")) shouldBe false
        }
    })
