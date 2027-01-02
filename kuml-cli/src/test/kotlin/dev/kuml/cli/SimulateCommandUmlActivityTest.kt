package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.loadTrace
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files

/**
 * ADR-0015 — CLI smoke test proving `kuml simulate` executes a UML Activity
 * diagram (`activityDiagram { … }`) via `dev.kuml.runtime.tokenflow.TokenFlowEngine`.
 * Before this wave, `kuml simulate` rejected such scripts with "Script must
 * produce exactly one UmlStateMachine".
 */
class SimulateCommandUmlActivityTest :
    FunSpec({
        val script = File("src/test/resources/simulate/uml/activity-decision.kuml.kts")
        val events = File("src/test/resources/simulate/uml/activity-decision.events.json")
        val eventsNoGo = File("src/test/resources/simulate/uml/activity-decision-nogo.events.json")

        test("kuml simulate executes a UML Activity diagram with a Decision node") {
            val out = Files.createTempFile("kuml-simulate-uml-activity-", ".trace.json").toFile()
            try {
                val result =
                    KumlCli().test(listOf("simulate", script.absolutePath, events.absolutePath, "--out", out.absolutePath))
                result.statusCode shouldBe 0

                val trace = loadTrace(file = out)
                trace.entries.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { it.body } shouldBe listOf("yes")
                trace.entries.filterIsInstance<TraceEntry.ActivityTerminated>().size shouldBe 1
            } finally {
                out.delete()
            }
        }

        // Regression test for the '!'-negation bugfix: before it, the "!go" guard
        // on this exact fixture silently evaluated to False on every input, so
        // the "no" branch never fired — end-to-end through the CLI, TokenFlowEngine,
        // and the sandboxed guard evaluator.
        test("kuml simulate takes the negated-guard branch when the variable is false") {
            val out = Files.createTempFile("kuml-simulate-uml-activity-nogo-", ".trace.json").toFile()
            try {
                val result =
                    KumlCli().test(listOf("simulate", script.absolutePath, eventsNoGo.absolutePath, "--out", out.absolutePath))
                result.statusCode shouldBe 0

                val trace = loadTrace(file = out)
                trace.entries.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { it.body } shouldBe listOf("no")
                trace.entries.filterIsInstance<TraceEntry.ActivityTerminated>().size shouldBe 1
            } finally {
                out.delete()
            }
        }

        test("kuml simulate reports and records the interruption of a region") {
            val region = File("src/test/resources/simulate/uml/activity-region.kuml.kts")
            val out = Files.createTempFile("kuml-simulate-uml-region-", ".trace.json").toFile()
            try {
                val result = KumlCli().test(listOf("simulate", region.absolutePath, "--out", out.absolutePath))
                result.statusCode shouldBe 0
                result.stdout shouldContain "interrupted by edge"
                loadTrace(file = out).entries.filterIsInstance<TraceEntry.RegionInterrupted>().size shouldBe 1

                val again = KumlCli().test(listOf("simulate", region.absolutePath, "--expected", out.absolutePath))
                again.statusCode shouldBe 0
                again.stdout shouldContain "Trace matches expected"
            } finally {
                out.delete()
            }
        }
    })
