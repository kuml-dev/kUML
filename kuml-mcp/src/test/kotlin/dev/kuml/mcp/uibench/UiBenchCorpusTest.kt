package dev.kuml.mcp.uibench

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

class UiBenchCorpusTest :
    FunSpec({
        val tasks = UiBenchCorpus.load()

        test("holds exactly 20 tasks with unique ids ui-01 to ui-20") {
            tasks.size shouldBe 20
            tasks.map { it.id } shouldBe (1..20).map { "ui-%02d".format(it) }
        }

        test("descriptions are non-empty German text of at most 400 characters") {
            tasks.forEach {
                it.descriptionDe.isNotBlank() shouldBe true
                (it.descriptionDe.length <= 400) shouldBe true
            }
        }

        test("descriptions leak no DSL vocabulary or code") {
            val forbidden = listOf("region(", "FieldKind", "elementRef", "ui(", "screen(", "lateinit", "RegionKind", "```")
            tasks.forEach { t -> forbidden.forEach { t.descriptionDe shouldNotContain it } }
        }

        test("validation rejects a wrong task count and duplicate ids") {
            shouldThrow<IllegalArgumentException> { UiBenchCorpus.validate(tasks.drop(1)) }
            shouldThrow<IllegalArgumentException> { UiBenchCorpus.validate(tasks.map { it.copy(id = "ui-01") }) }
        }
    })
