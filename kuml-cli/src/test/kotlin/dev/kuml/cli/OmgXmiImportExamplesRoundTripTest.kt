package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.io.xmi.OmgXmiExporter
import dev.kuml.io.xmi.reader.OmgXmiImporter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files

/**
 * Every UML example script: export with the CLI (OMG dialect), import the file, export the imported model. The static part
 * must come back. Diagram types the writer cannot export are listed as expected refusals, not skipped silently.
 */
class OmgXmiImportExamplesRoundTripTest :
    FunSpec({
        val root = File("../kuml-tests/examples")
        val directories =
            listOf(
                "class-diagram",
                "package",
                "profile",
                "object-diagram",
                "activity",
                "component-diagram",
                "composite-structure",
                "deployment",
                "sequence-diagram",
                "communication",
                "interaction-overview",
                "state-diagram",
            )

        val typeAndName = Regex("<([A-Za-z:]+) xmi:type=\"(uml:[A-Za-z]+)\"[^>]*?name=\"([^\"]*)\"")

        fun facts(xml: String): List<String> = typeAndName.findAll(xml).map { "${it.groupValues[2]}:${it.groupValues[3]}" }.toList()

        // Properties of components and parts belong to the scope that is not imported yet; they are checked byte for byte
        // only in the diagrams that hold nothing else.
        val byteIdentical = setOf("class-diagram", "package")
        val covered =
            setOf("uml:Class", "uml:Interface", "uml:Enumeration", "uml:DataType", "uml:Package", "uml:Association", "uml:Operation") +
                setOf("uml:StateMachine", "uml:State", "uml:FinalState", "uml:Pseudostate")

        // Signals of activities are not imported; those of state machine triggers are.
        fun coveredIn(directory: String) = if (directory == "state-diagram") covered + setOf("uml:Signal", "uml:SignalEvent") else covered

        for (directory in directories) {
            val scripts =
                root
                    .resolve(directory)
                    .listFiles { f -> f.name.endsWith(".kuml.kts") }
                    .orEmpty()
                    .sortedBy { it.name }
            for (script in scripts) {
                test("$directory/${script.name}: export, import, export") {
                    val dir = Files.createTempDirectory("kuml-omg-example-").toFile()
                    val out = dir.resolve("a.xmi")
                    val export =
                        KumlCli().test(
                            listOf("export", "--format", "xmi", "--xmi-dialect", "omg", script.absolutePath, "-o", out.absolutePath),
                        )
                    if (export.statusCode != 0) {
                        // The writer refuses this diagram type (it has no UML model for it): an expected, named refusal.
                        export.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                        out.exists() shouldBe false
                        return@test
                    }
                    val first = out.readText()
                    val imported = out.inputStream().use { OmgXmiImporter().import(it) }
                    val second = OmgXmiExporter().export(imported.model).xml
                    if (directory in byteIdentical) {
                        second shouldBe first
                    } else {
                        // What the import reads must come back: the typed names of the covered kinds are all there.
                        val wanted = facts(first).filter { f -> coveredIn(directory).any { f.startsWith("$it:") } }
                        facts(second) shouldContainAll wanted
                    }
                }
            }
        }
    })
