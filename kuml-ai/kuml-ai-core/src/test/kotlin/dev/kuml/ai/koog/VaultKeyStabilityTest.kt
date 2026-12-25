package dev.kuml.ai.koog

import ai.koog.prompt.llm.LLMProvider
import dev.kuml.ai.spi.KumlProviderId
import dev.kuml.ai.vault.KeyVaultBackend
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * Wave K1 security pin: the vault key strings must be byte-identical to the pre-K1 ones
 * (`"kuml.ai.${LLMProvider::class.simpleName.lowercase()}.apiKey"`), otherwise existing OS
 * keychain entries would be orphaned and users would silently lose their API keys.
 */
class VaultKeyStabilityTest :
    FunSpec({

        test("vault key strings are frozen for all five built-in providers") {
            KeyVaultBackend.keyFor(KumlProviderId.OPENAI) shouldBe "kuml.ai.openaillmprovider.apiKey"
            KeyVaultBackend.keyFor(KumlProviderId.ANTHROPIC) shouldBe "kuml.ai.anthropicllmprovider.apiKey"
            KeyVaultBackend.keyFor(KumlProviderId.GOOGLE) shouldBe "kuml.ai.googlellmprovider.apiKey"
            KeyVaultBackend.keyFor(KumlProviderId.OLLAMA) shouldBe "kuml.ai.ollamallmprovider.apiKey"
            KeyVaultBackend.keyFor(KumlProviderId.GONKA) shouldBe "kuml.ai.gonkaprovidermarker.apiKey"
        }

        test("new keys equal the pre-K1 derivation from the Koog marker class") {
            val old = { p: LLMProvider -> "kuml.ai.${p::class.simpleName?.lowercase()}.apiKey" }
            KeyVaultBackend.keyFor(KumlProviderId.OPENAI) shouldBe old(LLMProvider.OpenAI)
            KeyVaultBackend.keyFor(KumlProviderId.ANTHROPIC) shouldBe old(LLMProvider.Anthropic)
            KeyVaultBackend.keyFor(KumlProviderId.GOOGLE) shouldBe old(LLMProvider.Google)
            KeyVaultBackend.keyFor(KumlProviderId.OLLAMA) shouldBe old(LLMProvider.Ollama)
            KeyVaultBackend.keyFor(KumlProviderId.GONKA) shouldBe old(KoogProviders.GONKA)
        }

        test("custom provider ids get their own distinct lowercase key") {
            KeyVaultBackend.keyFor(KumlProviderId(value = "Acme")) shouldBe "kuml.ai.acme.apiKey"
        }
    })
