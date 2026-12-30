package dev.kuml.plugin.loader.scan

import dev.kuml.plugin.loader.loader.CountingPlugin
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.loader.countingRuns
import dev.kuml.plugin.loader.support.manifestJar
import dev.kuml.plugin.loader.support.manifestJson
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

class PluginInventoryTest :
    FunSpec({
        lateinit var root: File

        beforeEach { root = Files.createTempDirectory("kuml-inventory-test").toFile() }
        afterEach { root.deleteRecursively() }

        fun jar(
            dir: String,
            name: String,
            id: String,
        ) = manifestJar(
            dir = File(root, dir).apply { mkdirs() },
            fileName = name,
            manifest = manifestJson(id = id, CountingPlugin::class.java.name),
        )

        test("precedence, duplicates and failures are reported without running plugin code") {
            jar("one", "a.jar", "dup")
            jar("two", "c.jar", "dup")
            jar("two", "b.jar", "dup")
            jar("two", "d.jar", "other")
            File(root, "one/broken.jar").writeText("nope")
            val before = countingRuns()

            val report = PluginInventory.scan(dirs = listOf(File(root, "one").toPath(), File(root, "two").toPath()))

            report.plugins.map { it.jar.name } shouldBe listOf("b.jar", "d.jar")
            report.duplicates.map { it.jar.name } shouldBe listOf("a.jar", "c.jar")
            report.failures.map { it.jar.name to it.reason } shouldBe
                listOf(
                    "a.jar" to PluginLoadFailureReason.DUPLICATE_ID,
                    "broken.jar" to PluginLoadFailureReason.UNREADABLE_JAR,
                    "c.jar" to PluginLoadFailureReason.DUPLICATE_ID,
                )
            countingRuns() shouldBe before
        }

        test("an oversized file is refused before the ZIP is opened, with the reason") {
            val file = File(root, "one").apply { mkdirs() }.resolve("huge.jar")
            // Sparse: only the length counts.
            RandomAccessFile(file, "rw").use { it.setLength(128L * 1024 * 1024 + 1) }

            val report = PluginInventory.scan(dirs = listOf(file.parentFile.toPath()))

            report.failures.map { it.reason to it.message } shouldBe
                listOf(PluginLoadFailureReason.UNREADABLE_JAR to "cannot use the JAR: it is larger than 128 MiB")
        }

        test("a directory listed twice keeps the precedence of its last position") {
            jar("one", "a.jar", "dup")
            jar("two", "b.jar", "dup")
            val one = File(root, "one").toPath()
            val two = File(root, "two").toPath()

            val report = PluginInventory.scan(dirs = listOf(one, two, one))

            report.plugins.map { it.jar.name } shouldBe listOf("a.jar")
            report.duplicates.map { it.jar.name } shouldBe listOf("b.jar")
        }

        test("a directory that does not exist is empty") {
            PluginInventory.scan(dirs = listOf(File(root, "missing").toPath())).plugins.size shouldBe 0
        }

        test("an invalid version range is an INVALID_MANIFEST failure that names the file") {
            manifestJar(dir = root, fileName = "range.jar", manifest = manifestJson(id = "r", "x", versionRange = "==1.0"))

            val report = PluginInventory.scan(dirs = listOf(root.toPath()))

            report.plugins.size shouldBe 0
            report.failures.map { it.jar.name to it.reason } shouldBe
                listOf("range.jar" to PluginLoadFailureReason.INVALID_MANIFEST)
        }
    })
