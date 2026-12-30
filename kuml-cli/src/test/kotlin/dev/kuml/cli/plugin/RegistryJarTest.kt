package dev.kuml.cli.plugin

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.util.zip.CRC32
import java.util.zip.ZipEntry

class RegistryJarTest :
    FunSpec({
        val manifest = manifestJson()
        val other = "some other content".toByteArray()

        fun problem(
            jar: ByteArray,
            limits: RegistryJarLimits = RegistryJarLimits(),
        ): String = shouldThrow<ReleaseProblemException> { RegistryJar.readManifest(jar = jar, limits = limits) }.problem.message

        fun normal() =
            jarBytes(
                entries =
                    linkedMapOf(
                        "META-INF/" to ByteArray(0),
                        "a/B.class" to ByteArray(200_000) { (it % 7).toByte() },
                        "kuml-plugin.json" to manifest,
                        "empty" to ByteArray(0),
                    ),
            )

        test("reads the manifest of a JAR with deflated entries, data descriptors and a stored directory") {
            RegistryJar.readManifest(jar = normal()) shouldBe manifest
            RegistryJar.readManifest(jar = jarBytes(entries = mapOf("kuml-plugin.json" to manifest), method = ZipEntry.STORED)) shouldBe
                manifest
        }

        test("bytes in front, a comment and a truncated file are refused") {
            problem(byteArrayOf(1, 2, 3) + normal()) shouldContain "local file header"
            val commented = normal()
            commented[commented.size - 2] = 2
            problem(commented + byteArrayOf(0, 0)) shouldContain "end of central directory"
            problem(normal().copyOf(normal().size - 1)) shouldContain "end of central directory"
            problem(ByteArray(0)) shouldContain "local file header"
            problem(normal().copyOf(10)) shouldContain "local file header"
        }

        test("a duplicate entry and a second manifest are refused") {
            val twice = jarBytes(entries = linkedMapOf("kuml-plugin.json" to manifest, "kuml-plugin.jsoX" to other))
            problem(twice.patched(from = "kuml-plugin.jsoX", to = "kuml-plugin.json")) shouldContain "more than once"
            val entries = jarBytes(entries = linkedMapOf("a" to other, "b" to other, "kuml-plugin.json" to manifest))
            val patched = entries.toString(Charsets.ISO_8859_1)
            // Only the names of `b`, in its local header and in the central directory.
            val renamed =
                patched
                    .replace(Regex("(PK\u0003\u0004.{26})b", RegexOption.DOT_MATCHES_ALL), "$1a")
                    .replace(Regex("(PK\u0001\u0002.{42})b", RegexOption.DOT_MATCHES_ALL), "$1a")
            problem(renamed.toByteArray(Charsets.ISO_8859_1)) shouldContain "duplicate entry name"
            listOf("META-INF/versions/9/kuml-plugin.json", "meta-inf/VERSIONS/17/Kuml-Plugin.JSON", "KUML-plugin.json/")
                .forEach { shadow ->
                    problem(jarBytes(entries = linkedMapOf("kuml-plugin.json" to manifest, shadow to ByteArray(0)))) shouldContain
                        "shadowing"
                }
        }

        test("a JAR without a manifest at its root is refused") {
            problem(jarBytes(entries = mapOf("sub/kuml-plugin.json" to manifest))) shouldContain "no kuml-plugin.json"
        }

        test("a wrong CRC is refused, stored and deflated") {
            val stored = jarBytes(entries = mapOf("kuml-plugin.json" to manifest, "x" to other), method = ZipEntry.STORED)
            problem(stored.patched(from = "some other content", to = "same other content")) shouldContain "CRC mismatch"

            val deflated = jarBytes(entries = mapOf("kuml-plugin.json" to manifest))
            val crc = CRC32().apply { update(manifest) }.value
            val bytes = ByteArray(4) { (crc shr (8 * it)).toByte() }
            val wrong = bytes.copyOf().also { it[0] = (it[0] + 1).toByte() }
            // The data descriptor and the central directory agree on the wrong value.
            problem(
                deflated.patched(from = bytes.toString(Charsets.ISO_8859_1), to = wrong.toString(Charsets.ISO_8859_1)),
            ) shouldContain "CRC mismatch"
        }

        test("the limits are applied") {
            problem(normal(), RegistryJarLimits(maxEntries = 3)) shouldContain "more than 3 entries"
            problem(normal(), RegistryJarLimits(maxTotalSize = 1000)) shouldContain "more than 1000 bytes"
            problem(normal(), RegistryJarLimits(maxManifestSize = 10)) shouldContain "kuml-plugin.json is too large"
            RegistryJar.readManifest(jar = normal(), limits = RegistryJarLimits(maxEntries = 4, maxManifestSize = manifest.size)) shouldBe
                manifest
        }

        test("damage anywhere ends in a release problem, never in another exception or a hang") {
            val jar = jarBytes(entries = linkedMapOf("kuml-plugin.json" to manifest, "x" to other))
            for (at in jar.indices) {
                for (value in listOf(0x00, 0x7f, 0xff)) {
                    val damaged = jar.copyOf().also { it[at] = value.toByte() }
                    val error = runCatching { RegistryJar.readManifest(jar = damaged) }.exceptionOrNull()
                    if (error != null) (error is ReleaseProblemException) shouldBe true
                }
            }
        }
    })
