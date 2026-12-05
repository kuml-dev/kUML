package dev.kuml.core.script

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.script.experimental.api.valueOrNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** UML-0022: a script that threw reports its cause instead of "did not produce a diagram". */
class DiagramExtractorScriptErrorTest :
    FunSpec({
        test("extract and extractAny name the cause of a thrown script") {
            val value =
                KumlScriptHost
                    .eval(code = "error(\"boom\")\n", fileName = "x.kuml.kts")
                    .valueOrNull()!!
                    .returnValue
            val input = File("x.kuml.kts")
            val any = shouldThrow<ScriptEvaluationException> { DiagramExtractor.extractAny(returnValue = value, input = input) }
            any.message!! shouldContain "IllegalStateException: boom"
            shouldThrow<ScriptEvaluationException> { DiagramExtractor.extract(returnValue = value, input = input) }
                .message!! shouldContain "boom"
        }

        test("a huge script-controlled exception message is bounded quickly") {
            listOf("\"/a\".repeat(100_000)", "\"/\".repeat(2_000_000)").forEach { expression ->
                val value =
                    KumlScriptHost
                        .eval(code = "error($expression)\n", fileName = "x.kuml.kts")
                        .valueOrNull()!!
                        .returnValue
                val input = File("x.kuml.kts")
                // Only the extraction is timed, not the script compilation.
                val start = TimeSource.Monotonic.markNow()
                val any = shouldThrow<ScriptEvaluationException> { DiagramExtractor.extractAny(returnValue = value, input = input) }
                val single = shouldThrow<ScriptEvaluationException> { DiagramExtractor.extract(returnValue = value, input = input) }
                start.elapsedNow() shouldBeLessThan 30.seconds
                any.message!!.length shouldBeLessThan 500
                single.message!!.length shouldBeLessThan 500
            }
        }
    })
