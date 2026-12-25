package dev.kuml.ai.privacy

import dev.kuml.ai.provider.BuiltInProviders
import dev.kuml.ai.spi.KumlProviderId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class PrivacyModeTest :
    FunSpec({

        test("LOCAL_PROVIDERS contains exactly Ollama") {
            PrivacyMode.LOCAL_PROVIDERS shouldContainExactly setOf(KumlProviderId.OLLAMA)
        }

        test("isLocal returns true for Ollama and false for cloud providers") {
            PrivacyMode.isLocal(KumlProviderId.OLLAMA) shouldBe true
            PrivacyMode.isLocal(KumlProviderId.OPENAI) shouldBe false
            PrivacyMode.isLocal(KumlProviderId.ANTHROPIC) shouldBe false
            PrivacyMode.isLocal(KumlProviderId.GOOGLE) shouldBe false
            PrivacyMode.isLocal(BuiltInProviders.gonka().providerId) shouldBe false
        }
    })
