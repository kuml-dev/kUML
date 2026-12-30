package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.KumlCli
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class InstalledPluginsReverseTest :
    FunSpec({
        lateinit var root: File
        lateinit var plugins: File
        lateinit var sources: File

        beforeEach {
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-plugin-reverse-").toFile()
            plugins = File(root, "plugins").apply { mkdirs() }
            sources = File(root, "src").apply { mkdirs() }
            File(sources, "Order.foo").writeText("order")
            File(sources, "Customer.foo").writeText("customer")
            PluginScanPath.overrideUserPluginDirForTest(plugins.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(File(root, "system").toPath())
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            PluginRegistry.clearForTest()
            root.deleteRecursively()
        }

        fun classEntries(): Map<String, ByteArray> {
            val dir =
                File(
                    UsePlugin::class.java.protectionDomain.codeSource.location
                        .toURI(),
                )
            val path = UsePlugin::class.java.packageName.replace('.', '/')
            return File(dir, path)
                .listFiles()!!
                .filter { it.name.startsWith("Use") || it.name.startsWith("CanaryPluginKt") || it.name.startsWith("PluginUseFixtures") }
                .associate { "$path/${it.name}" to it.readBytes() }
        }

        fun install(
            id: String,
            implementation: String,
            record: Boolean = true,
        ): File {
            val file = File(plugins, "$id.jar")
            ZipOutputStream(file.outputStream()).use { zip ->
                classEntries().forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(
                    (
                        """{"schemaVersion":1,"id":"$id","name":"P","version":"1.0.0","pluginApiVersion":"1.0",""" +
                            """"extensions":[{"category":"reverse","implementation":"dev.kuml.cli.plugin.$implementation",""" +
                            """"id":"e"}]}"""
                    ).toByteArray(),
                )
                zip.closeEntry()
            }
            if (record) adoptAll(plugins)
            return file
        }

        fun reverse(
            lang: String,
            vararg extra: String,
        ) = KumlCli().test(listOf("reverse", sources.absolutePath, "--lang", lang) + extra)

        fun kotlinSources() = File(sources, "Plain.kt").writeText("class Plain")

        test("reverse uses the engine of an installed plugin and the script renders") {
            install(id = "r", implementation = "UseReversePlugin")

            val printed = reverse("use-rev")
            printed.statusCode shouldBe 0
            printed.stdout shouldContain "classOf(name = \"Order\""
            printed.stdout shouldContain "via 'use-rev' engine"

            val script = File(root, "out/model.kuml.kts")
            reverse("use-rev", "--output", script.absolutePath).statusCode shouldBe 0
            val svg = File(root, "model.svg")
            KumlCli().test(listOf("render", script.absolutePath, "-o", svg.absolutePath)).statusCode shouldBe 0
            svg.readText() shouldContain "Customer"
        }

        test("--include, --exclude and --model-name apply to a plugin engine") {
            install(id = "r", implementation = "UseReversePlugin")

            val included = reverse("use-rev", "--include", "Order.*", "--model-name", "Named")
            included.stdout shouldContain "classDiagram(name = \"Named\")"
            included.stdout shouldContain "Order"
            included.stdout shouldNotContain "Customer"

            val excluded = reverse("use-rev", "--exclude", "Order.*")
            excluded.stdout shouldContain "Customer"
            excluded.stdout shouldNotContain "Order"
        }

        test("a plugin cannot replace a built-in engine, and none of its code runs") {
            install(id = "r", implementation = "UseBuiltInNameReversePlugin")
            kotlinSources()
            val before = canaryRuns()

            listOf("kotlin", "auto").forEach { lang ->
                val result = reverse(lang)
                result.statusCode shouldBe 0
                result.stdout shouldContain "Plain"
                result.stdout shouldNotContain "Order"
            }
            val listed = KumlCli().test(listOf("reverse", "--list-engines"))
            listed.statusCode shouldBe 0
            listed.stdout shouldContain "--lang <engine id>"

            canaryRuns() shouldBe before
        }

        test("an unusable JAR does not disturb a built-in and is explained for an unknown id, without paths") {
            // The recorded one first: recording adopts every JAR that is there.
            install(id = "changed", implementation = "UseReversePlugin").appendText("x")
            install(id = "unrecorded", implementation = "UseReversePlugin", record = false)
            File(plugins, "corrupt.jar").writeText("nope")
            kotlinSources()

            reverse("kotlin").statusCode shouldBe 0

            val unknown = reverse("use-rev")
            unknown.statusCode shouldBe ExitCodes.REVERSE_ENGINE_NOT_FOUND
            unknown.stderr shouldContain "Unknown reverse engine 'use-rev'"
            unknown.stderr shouldContain "Available engines: "
            unknown.stderr shouldContain "corrupt.jar"
            unknown.stderr shouldContain "unrecorded.jar"
            unknown.stderr shouldNotContain root.name
        }

        test("two plugins with the same engine id are ambiguous") {
            install(id = "a", implementation = "UseReversePlugin")
            install(id = "b", implementation = "UseReversePlugin")

            val result = reverse("use-rev")

            result.statusCode shouldBe ExitCodes.REVERSE_ENGINE_NOT_FOUND
            result.stderr shouldContain "is provided by several plugins: a, b"
        }

        test("a hanging plugin ends with the time limit and writes no file") {
            install(id = "r", implementation = "UseReversePlugin")
            val script = File(root, "model.kuml.kts")

            val result = reverse("use-hang", "--plugin-timeout", "1", "--output", script.absolutePath)

            result.statusCode shouldBe ExitCodes.REVERSE_ANALYSIS_FAILED
            result.stderr shouldContain "REV-PLUG-011"
            result.stderr shouldContain "--plugin-timeout"
            script.exists() shouldBe false
            reverse("use-rev", "--plugin-timeout", "0").statusCode shouldNotBe 0
        }

        test("a failing engine or an unwritable model is an error without foreign text and without a file") {
            install(id = "r", implementation = "UseReversePlugin")
            val script = File(root, "model.kuml.kts")

            mapOf(
                "use-throw" to "REV-PLUG-007",
                "use-nodiagram" to "is not a diagram",
                "use-sequence" to "SEQUENCE",
                "use-broken-list" to "cannot be written (java.lang.IllegalStateException)",
            ).forEach { (engine, message) ->
                val result = reverse(engine, "--output", script.absolutePath)
                result.statusCode shouldBe ExitCodes.REVERSE_ANALYSIS_FAILED
                result.stderr shouldContain message
                result.stderr shouldNotContain "secret-text"
                script.exists() shouldBe false
            }
        }

        test("hostile names of a plugin model cannot become code of the script") {
            install(id = "r", implementation = "UseReversePlugin")
            val script = File(root, "model.kuml.kts")

            reverse("use-evil", "--output", script.absolutePath).statusCode shouldBe 0

            val text = script.readText()
            text.lines().filter { it.trimStart().startsWith("println") }.shouldBeEmpty()
            text shouldNotContain "\u001b"
            text shouldContain "\\u001b"
        }
    })
