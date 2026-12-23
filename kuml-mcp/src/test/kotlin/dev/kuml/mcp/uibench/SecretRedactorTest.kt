package dev.kuml.mcp.uibench

import dev.kuml.llm.core.LlmBackend
import dev.kuml.llm.core.LlmException
import dev.kuml.llm.core.LlmMessage
import dev.kuml.llm.core.LlmResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class SecretRedactorTest :
    FunSpec({
        val fake = "sk-ant-FAKE1234567890"

        test("masks a known secret value anywhere") {
            SecretRedactor.redact(text = "token=$fake end", secrets = listOf(fake)) shouldBe "token=${SecretRedactor.MASK} end"
        }

        test("masks the key pattern without knowing the value") {
            SecretRedactor.redact(text = "body: $fake").shouldNotContain(fake)
        }

        test("masks whole x-api-key header lines") {
            SecretRedactor.redact(text = "a\nX-Api-Key: abc123\nb") shouldBe "a\n${SecretRedactor.MASK}\nb"
        }

        test("leaves other text unchanged") {
            SecretRedactor.redact(text = "plain text, sk-short") shouldBe "plain text, sk-short"
        }

        test("safe drops control characters and caps the length") {
            SecretRedactor.safe(text = "a\u0007b\nc") shouldBe "ab\nc"
            SecretRedactor.safe(text = "z".repeat(50), maxChars = 10) shouldBe "z".repeat(10) + "..."
        }

        test("a backend exception carrying the key never reaches the report, markdown or json") {
            val leaking =
                object : LlmBackend {
                    override val id = "leaky"
                    override val model = "m"

                    override fun complete(
                        messages: List<LlmMessage>,
                        systemPrompt: String?,
                    ): LlmResponse = throw LlmException(message = "Anthropic API error 401: {\"key\":\"$fake\"}")
                }
            val task = UiBenchTask(id = "ui-01", titleDe = "t", descriptionDe = "d")
            val report = UiBenchRunner.run(tasks = listOf(task), backend = leaking, checker = { error("unused") }, secrets = listOf(fake))
            report.outcomes.single().status shouldBe UiBenchStatus.FAILED_LLM
            listOf(report.toMarkdown(), report.toJson(), report.outcomes.toString()).forEach {
                it.shouldNotContain(fake)
            }
            report.toJson() shouldContain "llm-error"
        }
    })
