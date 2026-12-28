package dev.kuml.mcp.examples

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith

class StarterExamplesTest :
    FunSpec({
        test("ids are unique") {
            val ids = StarterExamples.all().map { it.id }
            ids.distinct() shouldBe ids
        }

        test("every (language, diagramType) pair of the catalog is offered, in catalog order") {
            val expected = ExampleCatalog.entries.map { "${it.language}/${it.diagramType}" }.distinct()
            StarterExamples.all().map { it.id } shouldBe expected
        }

        test("the default id exists") {
            StarterExamples.all().map { it.id } shouldContain StarterExamples.DEFAULT_ID
        }

        test("every preferred entry is a catalog entry of its pair") {
            for ((id, fileName) in StarterExamples.preferred) {
                val entry = ExampleCatalog.entries.single { it.fileName == fileName }
                "${entry.language}/${entry.diagramType}" shouldBe id
                StarterExamples.all().single { it.id == id }.description shouldBe entry.description
            }
        }

        test("every script loads, is not blank and ends with a newline") {
            for (example in StarterExamples.all()) {
                val script = StarterExamples.script(example.id)
                script.isNotBlank() shouldBe true
                script shouldEndWith "\n"
            }
        }

        test("an unknown id is rejected") {
            shouldThrow<IllegalArgumentException> { StarterExamples.script("uml/nope") }
        }
    })
