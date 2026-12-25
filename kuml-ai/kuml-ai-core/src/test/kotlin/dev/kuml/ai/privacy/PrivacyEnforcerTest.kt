package dev.kuml.ai.privacy

import dev.kuml.ai.KumlAiException
import dev.kuml.ai.spi.KumlProviderId
import io.kotest.assertions.throwables.shouldNotThrow
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class PrivacyEnforcerTest :
    FunSpec({

        test("cloud providers are blocked when privacy mode is on") {
            val enforcer = PrivacyEnforcer(privacyMode = true)
            val ex =
                shouldThrow<KumlAiException.PrivacyModeViolation> {
                    enforcer.guard(KumlProviderId.OPENAI)
                }
            ex.attemptedProvider shouldBe KumlProviderId.OPENAI
            ex.message shouldContain "KUML-AI-E-001"
        }

        test("ollama is always allowed regardless of mode") {
            val enforcerOn = PrivacyEnforcer(privacyMode = true)
            shouldNotThrow<KumlAiException.PrivacyModeViolation> {
                enforcerOn.guard(KumlProviderId.OLLAMA)
            }

            val enforcerOff = PrivacyEnforcer(privacyMode = false)
            shouldNotThrow<KumlAiException.PrivacyModeViolation> {
                enforcerOff.guard(KumlProviderId.OLLAMA)
            }
        }

        test("cloud providers are allowed when privacy mode is off") {
            val enforcer = PrivacyEnforcer(privacyMode = false)
            shouldNotThrow<KumlAiException> {
                enforcer.guard(KumlProviderId.ANTHROPIC)
            }
            enforcer.isAllowed(KumlProviderId.OPENAI).shouldBeTrue()
        }

        test("isAllowed returns false for cloud when privacy mode is on") {
            val enforcer = PrivacyEnforcer(privacyMode = true)
            enforcer.isAllowed(KumlProviderId.OPENAI).shouldBeFalse()
            enforcer.isAllowed(KumlProviderId.ANTHROPIC).shouldBeFalse()
            enforcer.isAllowed(KumlProviderId.OLLAMA).shouldBeTrue()
        }

        test("custom and unknown provider ids are blocked in privacy mode (unknown is not local)") {
            val enforcer = PrivacyEnforcer(privacyMode = true)
            enforcer.isAllowed(KumlProviderId(value = "acme-local")).shouldBeFalse()
            shouldThrow<KumlAiException.PrivacyModeViolation> {
                enforcer.guard(KumlProviderId(value = "acme-local"))
            }
            // Gonka is a cloud provider and stays blocked as well.
            enforcer.isAllowed(KumlProviderId.GONKA).shouldBeFalse()
        }

        test("only ollama is allowed in privacy mode across all five built-ins") {
            val enforcer = PrivacyEnforcer(privacyMode = true)
            KumlProviderId.BUILT_IN.filter { enforcer.isAllowed(it) } shouldBe listOf(KumlProviderId.OLLAMA)
        }
    })
