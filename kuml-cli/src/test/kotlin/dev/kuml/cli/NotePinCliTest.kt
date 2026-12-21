@file:Suppress("RequireNamedArguments")

package dev.kuml.cli

import dev.kuml.core.model.note.NotePlacement
import dev.kuml.core.model.note.pin
import dev.kuml.core.script.ExtractedDiagram
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

private const val W008 = "KUML-NOTE-W008"
private const val PIN = "pin = pin(side = NotePlacement.BELOW, gap = 200, shift = 40)"

private val umlClass =
    """
    classDiagram(name = "C") {
        val a = classOf(name = "Order")
        val b = classOf(name = "Item")
        dependency(client = a, supplier = b)
        comment(text = "SECRET", firstAnchor = a, $PIN)
    }
    """

private val umlSeq =
    """
    sequenceDiagram(name = "S") {
        val a = lifeline(name = "A")
        val b = lifeline(name = "B")
        message(from = a, to = b, label = "go()")
        comment(text = "SECRET", firstAnchor = a, $PIN)
    }
    """

private val sysml =
    """
    sysml2Model(name = "M") {
        val v = partDef(name = "Vehicle")
        bdd(name = "B") {
            include(definition = v)
            comment(text = "SECRET", "Vehicle", id = "n1", $PIN)
        }
    }
    """

private val c4 =
    """
    c4Model(name = "M") {
        val user = person(name = "User")
        val shop = softwareSystem(name = "Shop")
        relationship(source = user, target = shop) { description = "uses" }
        note("SECRET", shop, id = "n1", $PIN)
        systemContextDiagram(name = "Context") { include(user, shop) }
    }
    """

private val bpmnProcess =
    """
    bpmnModel("M") {
        process(id = "p", name = "Order") {
            val s = startEvent("Start")
            val t = task("Check")
            s flowsTo t
            textAnnotation("SECRET", t, id = "n1", $PIN)
        }
        diagram(name = "Order", processId = "p")
    }
    """

private val erm =
    """
    ermModel(name = "M") {
        val customer = entity(name = "Customer") { id() }
        note("SECRET", customer, id = "n1", $PIN)
    }
    """

private val blueprint =
    """
    blueprint("J") {
        actor("Kunde", ActorRole.CUSTOMER)
        var step = ""
        phase("P") { step = customer("Does", Sentiment.NEUTRAL) }
        note("SECRET", step, id = "n1", $PIN)
        blueprintDiagram("D")
    }
    """

private val c4Frame =
    """
    c4Model(name = "M") {
        val user = person(name = "User")
        var web: dev.kuml.c4.model.C4Container? = null
        val shop = softwareSystem(name = "Shop") { web = container(name = "Web") {} }
        relationship(source = user, target = web!!) { description = "uses" }
        note("SECRET", web!!, id = "n1", pin = pin(side = NotePlacement.BELOW, gap = 10))
        containerDiagram(name = "Containers") { system = shop }
    }
    """

private val bpmnLanes =
    """
    bpmnModel("M") {
        process(id = "p", name = "Order") {
            val s = startEvent("Start")
            val t = task("Check")
            s flowsTo t
        }
        collaboration(name = "C", id = "c") {
            pool(name = "Shop", id = "pool") {
                process("p")
                lane(name = "Sales") { contains("p_start_1", "p_task_2") }
            }
            textAnnotation("SECRET", "p_task_2", id = "n1", pin = pin(side = NotePlacement.BELOW, gap = 10))
        }
        collaborationDiagram("C", collaborationId = "c")
    }
    """

private class Rendered(
    val outcome: RenderOutcome,
    val text: String,
    val extracted: ExtractedDiagram?,
)

private fun render(
    script: String,
    format: String,
): Rendered {
    val dir = Files.createTempDirectory("kuml-pin-cli").toFile()
    try {
        val input = File(dir, "d.kuml.kts").also { it.writeText(script.trimIndent()) }
        val out = File(dir, "o.out")
        var extracted: ExtractedDiagram? = null
        val outcome =
            RenderPipeline.run(
                input = input,
                output = out.toPath(),
                format = format,
                width = 800,
                themeName = "kuml",
                extractedSink = { extracted = it },
            )
        return Rendered(outcome, out.readText(), extracted)
    } finally {
        dir.deleteRecursively()
    }
}

private fun notesOf(d: ExtractedDiagram) =
    when (d) {
        is ExtractedDiagram.Uml ->
            d.diagram.elements
                .filterIsInstance<dev.kuml.uml.UmlComment>()
                .map { it.placement to it.pin }
        is ExtractedDiagram.Sysml2 -> d.model.comments.map { it.note.placement to it.note.pin }
        is ExtractedDiagram.C4 -> d.model.notes.map { it.placement to it.pin }
        is ExtractedDiagram.Erm -> d.model.notes.map { it.note.placement to it.note.pin }
        is ExtractedDiagram.Blueprint -> d.model.notes.map { it.placement to it.pin }
        else -> error("unexpected diagram: $d")
    }

private fun printedOf(d: ExtractedDiagram) =
    when (d) {
        is ExtractedDiagram.Uml ->
            dev.kuml.uml.dsl.print.UmlModelDslPrinter
                .print(d.diagram)
        is ExtractedDiagram.Sysml2 ->
            dev.kuml.sysml2.dsl.print.Sysml2DslPrinter
                .print(d.model)
        is ExtractedDiagram.C4 ->
            dev.kuml.c4.dsl.print.C4DslPrinter
                .print(d.model)
        is ExtractedDiagram.Erm ->
            dev.kuml.cli.reverse.ErmModelDslPrinter
                .print(d.model)
        is ExtractedDiagram.Blueprint ->
            dev.kuml.blueprint.dsl.print.BlueprintDslPrinter
                .print(d.model)
        else -> error("unexpected diagram: $d")
    }

/**
 * `pin` is honoured or reported with `KUML-NOTE-W008` on every output path, never ignored silently. All scripts are
 * evaluated without imports, so this also covers the default imports.
 */
class NotePinCliTest :
    FunSpec({
        timeout = 600_000L

        val honoured =
            listOf(
                "uml-class" to umlClass,
                "sysml2-bdd" to sysml,
                "c4" to c4,
                "bpmn-process" to bpmnProcess,
                "erm" to erm,
            )

        test("svg: supported families move the note and report no W008") {
            for ((name, script) in honoured) {
                val pinned = render(script, "svg")
                val plain = render(script.replace(", $PIN", ""), "svg")
                withClue("$name ${pinned.outcome.noteFindings}") {
                    pinned.outcome.noteFindings.map { it.code } shouldNotContain W008
                    (pinned.text != plain.text) shouldBe true
                    pinned.outcome.noteFindings.forEach { it.message shouldNotContain "SECRET" }
                }
            }
        }

        test("svg: sequence diagram and service blueprint report W008") {
            for ((name, script) in listOf("uml-seq" to umlSeq, "blueprint" to blueprint)) {
                val r = render(script, "svg")
                withClue("$name ${r.outcome.noteFindings}") { r.outcome.noteFindings.map { it.code } shouldContain W008 }
            }
        }

        test("latex: process view, sequence and blueprint report W008; the others honour the pin") {
            for ((name, script) in listOf("uml-seq" to umlSeq, "blueprint" to blueprint, "bpmn-process" to bpmnProcess)) {
                val r = render(script, "latex")
                withClue("$name ${r.outcome.noteFindings}") { r.outcome.noteFindings.map { it.code } shouldContain W008 }
            }
            for ((name, script) in listOf("uml-class" to umlClass, "sysml2-bdd" to sysml, "c4" to c4, "erm" to erm)) {
                val pinned = render(script, "latex")
                val plain = render(script.replace(", $PIN", ""), "latex")
                withClue("$name ${pinned.outcome.noteFindings}") {
                    pinned.outcome.noteFindings.map { it.code } shouldNotContain W008
                    (pinned.text != plain.text) shouldBe true
                }
            }
        }

        test("leaving a C4 boundary or a lane is a W007 that names the frame") {
            for ((script, frame) in listOf(c4Frame to "covers 1 element(s): c4-", bpmnLanes to "lane")) {
                val r = render(script, "svg")
                withClue(r.outcome.noteFindings.toString()) {
                    val w007 = r.outcome.noteFindings.single { it.code == "KUML-NOTE-W007" }
                    w007.message.contains(frame, ignoreCase = true) shouldBe true
                    w007.message shouldNotContain "SECRET"
                }
            }
        }

        test("the pin reaches every model and the printers round trip it") {
            val want = pin(side = NotePlacement.BELOW, gap = 200, shift = 40)
            for ((name, script) in honoured + ("blueprint" to blueprint)) {
                val first = render(script, "svg").extracted!!
                val (pins, printed) =
                    when (first) {
                        is ExtractedDiagram.Uml ->
                            first.diagram.elements
                                .filterIsInstance<dev.kuml.uml.UmlComment>()
                                .map { it.pin } to
                                dev.kuml.uml.dsl.print.UmlModelDslPrinter
                                    .print(first.diagram)
                        is ExtractedDiagram.Sysml2 ->
                            first.model.comments.map { it.note.pin } to
                                dev.kuml.sysml2.dsl.print.Sysml2DslPrinter
                                    .print(first.model)
                        is ExtractedDiagram.C4 ->
                            first.model.notes.map { it.pin } to
                                dev.kuml.c4.dsl.print.C4DslPrinter
                                    .print(first.model)
                        is ExtractedDiagram.Erm ->
                            first.model.notes.map { it.note.pin } to
                                dev.kuml.cli.reverse.ErmModelDslPrinter
                                    .print(first.model)
                        is ExtractedDiagram.Blueprint ->
                            first.model.notes.map { it.pin } to
                                dev.kuml.blueprint.dsl.print.BlueprintDslPrinter
                                    .print(first.model)
                        else -> continue
                    }
                withClue("$name\n$printed") {
                    pins shouldBe listOf(want)
                    printed.contains(PIN) shouldBe true
                    printed shouldNotContain "placement ="
                }
            }
        }

        test("placement and pin together survive print and reparse in every family") {
            val both = "placement = NotePlacement.BELOW, $PIN"
            // BPMN has no DSL printer.
            for ((name, script) in honoured.filter { it.first != "bpmn-process" } + ("blueprint" to blueprint)) {
                val first = render(script.replace(PIN, both), "svg").extracted!!
                val printed = printedOf(first)
                withClue("$name\n$printed") {
                    notesOf(first) shouldBe listOf(NotePlacement.BELOW to pin(side = NotePlacement.BELOW, gap = 200, shift = 40))
                    notesOf(render(printed, "svg").extracted!!) shouldBe notesOf(first)
                }
            }
        }

        test("PAL-Z1: a far pin reports W010/W011 with the script line, never the note text") {
            for ((name, script) in mapOf("c4Frame" to c4Frame, "bpmnLanes" to bpmnLanes)) {
                val far = script.replace("gap = 10", "gap = 500")
                val findings = render(far, "svg").outcome.noteFindings
                withClue("$name $findings") {
                    findings.map { it.code } shouldContain "KUML-NOTE-W011"
                    findings.filter { it.code.startsWith("KUML-NOTE-W01") }.forEach {
                        it.message shouldNotContain "SECRET"
                        (it.sourceLine != null) shouldBe true
                    }
                }
                val near = render(script, "svg").outcome.noteFindings
                withClue("$name near $findings") { near.map { it.code } shouldNotContain "KUML-NOTE-W011" }
            }
        }
    })
