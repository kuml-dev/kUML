@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import dev.kuml.layout.bridge.IbdNoteRoomProbe
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * PAL Welle Y14 gate on the classpath fixtures `pal-ibd/42, 46, 47`: a note on a connector between two top-level parts reserves
 * room at both end parts. The measurement behind it is [PalWelleY14ConnectorNoteRoomTest]. Structural asserts only (viewBox
 * sizes and decisions, never a fixed hash: the hashes depend on the fonts of the machine).
 */
class PalWelleY14ConnectorNoteRoomGateTest :
    FunSpec({
        timeout = 900_000L

        fun script(name: String): String =
            PalWelleY14ConnectorNoteRoomGateTest::class.java
                .getResourceAsStream("/pal-ibd/$name.kuml.kts")!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun viewBox(svg: String): List<Double> =
            Regex("""viewBox="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""")
                .find(svg)!!
                .groupValues
                .drop(1)
                .map { it.toDouble() }

        fun off(name: String): String = IbdNoteRoomProbe.collecting(gate = false) { VaultExampleRenderer.render(script(name)).svg!! }.first

        fun on(name: String) = IbdNoteRoomProbe.collecting(gate = true) { VaultExampleRenderer.render(script(name)).svg!! }

        test("42: the room at the connector is taken, the side strip of the note is gone and the drawing is not larger") {
            val (svg, decisions) = on("42-erhitzer-ibd")
            val d = decisions.single()
            d.takenB shouldBe true
            d.reservedNoteIds shouldBe listOf("a13e-42")
            val before = viewBox(off("42-erhitzer-ibd"))
            val after = viewBox(svg)
            (after[2] < before[2] - 1.0) shouldBe true
            (after[2] * after[3] <= before[2] * before[3] + 0.01) shouldBe true
            NoteHintClearance.report(svg, script("42-erhitzer-ibd")).widthPx shouldBe 0.0
            (NoteHintClearance.report(off("42-erhitzer-ibd"), script("42-erhitzer-ibd")).widthPx > 0.0) shouldBe true
        }

        test("47: the room would make the drawing larger, so the gate keeps the layout of today word for word") {
            val (svg, decisions) = on("47-erhitzer-stb-ibd")
            val d = decisions.single()
            d.takenB shouldBe false
            // same width as A (no strip gain), and a larger drawing: the gate names the missing gain first
            d.reason.startsWith("no fewer note misses") shouldBe true
            (d.areaB > d.areaA) shouldBe true
            svg shouldBe off("47-erhitzer-stb-ibd")
        }

        test("46 (no ABOVE or BELOW hint) never asks for a second layout and is byte identical") {
            val (svg, decisions) = on("46-erhitzer-sicherheit-ibd")
            decisions.isEmpty() shouldBe true
            svg shouldBe off("46-erhitzer-sicherheit-ibd")
        }
    })
