package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.loader.support.writeJar
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class PluginJarSnapshotTest :
    FunSpec({
        lateinit var dir: File

        beforeEach { dir = Files.createTempDirectory("kuml-snapshot-test").toFile() }
        afterEach { dir.deleteRecursively() }

        fun jar(entries: Map<String, ByteArray>) = writeJar(file = File(dir, "p.jar"), entries = entries)

        test("hash and entries come from the file") {
            val file = jar(mapOf("a.txt" to "a".toByteArray()))
            val snapshot = PluginJarSnapshot.read(jar = file)
            snapshot.sha256 shouldBe MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
            snapshot.entries.getValue("a.txt") shouldBe "a".toByteArray()
        }

        test("the limits for the JAR, the unpacked size and the entry count apply") {
            // Highly compressible: the JAR is small, the content is not.
            val file = jar(mapOf("zeros" to ByteArray(200_000), "b" to ByteArray(1)))
            shouldThrow<IOException> { PluginJarSnapshot.read(jar = file, limits = PluginJarSnapshot.Limits(jarBytes = 100)) }
            shouldThrow<IOException> { PluginJarSnapshot.read(jar = file, limits = PluginJarSnapshot.Limits(unpackedBytes = 100_000)) }
            shouldThrow<IOException> { PluginJarSnapshot.read(jar = file, limits = PluginJarSnapshot.Limits(entries = 1)) }
            PluginJarSnapshot.read(jar = file, limits = PluginJarSnapshot.Limits(unpackedBytes = 200_001, entries = 2))
        }

        test("the message names the limit and no path") {
            val file = jar(mapOf("zeros" to ByteArray(200_000), "b" to ByteArray(1)))

            fun message(
                limits: PluginJarSnapshot.Limits,
                target: File = file,
            ) = shouldThrow<PluginJarException> { PluginJarSnapshot.read(jar = target, limits = limits) }.message!!

            val messages =
                listOf(
                    message(PluginJarSnapshot.Limits(jarBytes = 100)) to "it is larger than 100 bytes",
                    message(PluginJarSnapshot.Limits(unpackedBytes = 100_000)) to "its unpacked content is larger than 100000 bytes",
                    message(PluginJarSnapshot.Limits(entries = 1)) to "it has more than 1 entries",
                    message(PluginJarSnapshot.Limits(), File(dir, "missing.jar")) to "it is not a regular file",
                    message(PluginJarSnapshot.Limits(), File(dir, "x.jar").apply { writeText("nope") }) to
                        "it is not a complete ZIP file",
                )
            messages.forEach { (actual, expected) ->
                actual shouldBe expected
                actual shouldNotContain dir.name
            }
            sizeText(128L * 1024 * 1024) shouldBe "128 MiB"
        }

        test("damaged ZIP data is named") {
            val bytes = jar(mapOf("a" to Random(1).nextBytes(5000))).readBytes()
            // The deflate stream of the first entry starts after the 30 byte header and the one byte name.
            for (i in 31 until 200) bytes[i] = 0xFF.toByte()
            val file = File(dir, "damaged.jar").apply { writeBytes(bytes) }

            shouldThrow<PluginJarException> { PluginJarSnapshot.read(jar = file) }.message shouldBe "the ZIP data is damaged"
        }

        test("running out of memory while reading is an unusable JAR, not a fatal error") {
            val failure =
                shouldThrow<PluginJarException> { PluginJarSnapshot.guarded<Unit> { throw OutOfMemoryError("fixture") } }

            failure.message shouldBe "there is not enough memory to read it"
        }

        test("the last of duplicate entries wins and directories are skipped") {
            val bytes = ByteArrayOutputStream()
            ZipOutputStream(bytes).use { zip ->
                listOf("d/" to "", "x.txt" to "first", "y.txt" to "second").forEach { (name, text) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
            }
            // ZipOutputStream refuses duplicates, so the name is patched afterwards.
            val patched = bytes.toString(Charsets.ISO_8859_1).replace("y.txt", "x.txt").toByteArray(Charsets.ISO_8859_1)
            val file = File(dir, "dup.jar").apply { writeBytes(patched) }
            val entries = PluginJarSnapshot.read(jar = file).entries
            entries.keys shouldBe setOf("x.txt")
            entries.getValue("x.txt") shouldBe "second".toByteArray()
        }

        test("multi-release entries up to the running version are applied") {
            val current = Runtime.version().feature()

            fun read(manifest: String) =
                PluginJarSnapshot
                    .read(
                        jar =
                            jar(
                                mapOf(
                                    "META-INF/MANIFEST.MF" to manifest.toByteArray(),
                                    "a.txt" to "base".toByteArray(),
                                    "META-INF/versions/$current/a.txt" to "current".toByteArray(),
                                    "META-INF/versions/9/a.txt" to "nine".toByteArray(),
                                    "META-INF/versions/${current + 1}/a.txt" to "future".toByteArray(),
                                    "META-INF/versions/9/META-INF/MANIFEST.MF" to "no".toByteArray(),
                                ),
                            ),
                    ).entries
            val multi = read("Manifest-Version: 1.0\nMulti-Release: true\n\n")
            multi.getValue("a.txt") shouldBe "current".toByteArray()
            multi.getValue("META-INF/MANIFEST.MF").toString(Charsets.UTF_8).startsWith("Manifest-Version") shouldBe true
            read("Manifest-Version: 1.0\n\n").getValue("a.txt") shouldBe "base".toByteArray()
        }

        test("garbage, an empty and a truncated file are refused") {
            val valid = jar(mapOf("a" to Random(1).nextBytes(5000), "b" to Random(2).nextBytes(5000))).readBytes()
            listOf(ByteArray(0), Random(3).nextBytes(500), valid.copyOf(valid.size / 2), valid.copyOf(valid.size - 30))
                .forEach { content ->
                    val file = File(dir, "bad.jar").apply { writeBytes(content) }
                    shouldThrow<IOException> { PluginJarSnapshot.read(jar = file) }
                }
        }
    })
