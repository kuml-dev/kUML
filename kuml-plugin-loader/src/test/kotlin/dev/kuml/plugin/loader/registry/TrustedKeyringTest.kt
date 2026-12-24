package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.loader.signature.TrustedKey
import dev.kuml.plugin.loader.signature.TrustedKeyring
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files

class TrustedKeyringTest :
    FunSpec({
        fun ring() = TrustedKeyring(Files.createTempDirectory("kuml-keyring").resolve("keys.json"))

        test("a missing file means no trusted keys") {
            ring().load() shouldBe emptyList()
            ring().keysFor("any.plugin") shouldBe emptyList()
        }

        test("a corrupt file fails closed") {
            val dir = Files.createTempDirectory("kuml-keyring")
            val f = dir.resolve("keys.json")
            Files.writeString(f, "{not json")
            shouldThrow<IllegalStateException> { TrustedKeyring(f).load() }
        }

        test("pluginIdPattern restricts which plugins a key may sign") {
            val r = ring()
            r.add(TrustedKey(keyId = "all", publicKey = "AAAA"))
            r.add(TrustedKey(keyId = "kuml", publicKey = "BBBB", pluginIdPattern = "dev.kuml.*"))
            r.add(TrustedKey(keyId = "one", publicKey = "CCCC", pluginIdPattern = "x.exact"))
            r.keysFor("dev.kuml.theme").map { it.keyId }.sorted() shouldBe listOf("all", "kuml")
            r.keysFor("x.exact").map { it.keyId }.sorted() shouldBe listOf("all", "one")
            r.keysFor("other").map { it.keyId } shouldBe listOf("all")
        }

        test("adding a key id twice replaces the old entry") {
            val r = ring()
            r.add(TrustedKey(keyId = "k", publicKey = "AAAA"))
            r.add(TrustedKey(keyId = "k", publicKey = "BBBB"))
            r.load().map { it.publicKey } shouldBe listOf("BBBB")
        }
    })
