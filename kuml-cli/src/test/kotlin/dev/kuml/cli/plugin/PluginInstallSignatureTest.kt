package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.TrustedKey
import dev.kuml.plugin.loader.signature.TrustedKeyring
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** S1/T3: a plugin's own manifest key is not a trust anchor; unsigned installs need an explicit flag. */
class PluginInstallSignatureTest :
    StringSpec({
        lateinit var pluginsDir: java.nio.file.Path

        beforeSpec {
            pluginsDir = Files.createTempDirectory("kuml-install-sig-test-")
            PluginScanPath.overrideUserPluginDirForTest(pluginsDir)
        }
        afterSpec { PluginScanPath.clearTestOverride() }
        beforeEach { PluginRegistry.clearForTest() }

        fun keyring(vararg keys: TrustedKey) =
            TrustedKeyring(Files.createTempDirectory("kuml-keyring").resolve("keys.json")).also { r -> keys.forEach { r.add(it) } }

        fun buildJar(
            id: String,
            manifestSignature: String? = null,
        ): File {
            val dir = Files.createTempDirectory("kuml-sigjar").toFile()
            val jar = File(dir, "$id.jar")
            val sigField = manifestSignature?.let { ""","signature":"$it"""" } ?: ""
            ZipOutputStream(jar.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(
                    """{"schemaVersion":1,"id":"$id","name":"P","version":"1.0.0","kumlVersionRange":">=0.1.0","pluginApiVersion":"1.0",
                    |"extensions":[{"category":"theme","implementation":"test.Stub","id":"$id-ext"}],"permissions":[]$sigField}
                    """.trimMargin().toByteArray(),
                )
                zip.closeEntry()
            }
            return jar
        }

        fun sign(
            jar: File,
            kp: java.security.KeyPair,
            tamperAfter: Boolean = false,
        ) {
            val digest = MessageDigest.getInstance("SHA-256").digest(jar.readBytes())
            val s = Signature.getInstance("Ed25519")
            s.initSign(kp.private)
            s.update(digest)
            File(jar.parentFile, jar.name + ".sig").writeText(Base64.getEncoder().encodeToString(s.sign()))
            if (tamperAfter) jar.appendBytes(byteArrayOf(0))
        }

        fun pub(kp: java.security.KeyPair) = Base64.getEncoder().encodeToString(kp.public.encoded)

        fun newKey() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

        fun install(
            jar: File,
            ring: TrustedKeyring,
            vararg extra: String,
        ) = PluginInstallCommand(keyring = ring).test(listOf(jar.absolutePath) + extra)

        "self-signed JAR (key from its own manifest) without a trusted key is refused" {
            val kp = newKey()
            val jar = buildJar("p.self", manifestSignature = pub(kp))
            sign(jar, kp)
            val r = install(jar, keyring())
            r.statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
            r.stderr shouldContain "unsigned plugin"
        }

        "JAR signed with a key from the keyring passes the signature check" {
            val kp = newKey()
            val jar = buildJar("p.trusted")
            sign(jar, kp)
            val r = install(jar, keyring(TrustedKey(keyId = "me", publicKey = pub(kp))))
            r.stdout shouldContain "Signature verified"
            r.statusCode shouldNotBe ExitCodes.PLUGIN_SIGNATURE_INVALID
        }

        "--trusted-key works without a keyring" {
            val kp = newKey()
            val jar = buildJar("p.cli")
            sign(jar, kp)
            val r = install(jar, keyring(), "--trusted-key", pub(kp))
            r.stdout shouldContain "Signature verified"
        }

        "JAR modified by one byte after signing is refused" {
            val kp = newKey()
            val jar = buildJar("p.tamper")
            sign(jar, kp, tamperAfter = true)
            val r = install(jar, keyring(TrustedKey(keyId = "me", publicKey = pub(kp))))
            r.statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
        }

        "a key trusted only for another plugin id does not verify this plugin" {
            val kp = newKey()
            val jar = buildJar("p.scoped")
            sign(jar, kp)
            val r = install(jar, keyring(TrustedKey(keyId = "other", publicKey = pub(kp), pluginIdPattern = "other.*")))
            r.statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
        }

        "missing .sig is refused, and accepted with --allow-unsigned" {
            val jar = buildJar("p.nosig")
            install(jar, keyring()).statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
            val r = install(jar, keyring(), "--allow-unsigned")
            r.stdout shouldContain "WARNING: no signature present"
            r.statusCode shouldNotBe ExitCodes.PLUGIN_SIGNATURE_INVALID
        }

        "an invalid signature stays an error even with --allow-unsigned" {
            val kp = newKey()
            val jar = buildJar("p.badsig")
            sign(jar, kp, tamperAfter = true)
            val r = install(jar, keyring(TrustedKey(keyId = "me", publicKey = pub(kp))), "--allow-unsigned")
            r.statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
        }
    })
