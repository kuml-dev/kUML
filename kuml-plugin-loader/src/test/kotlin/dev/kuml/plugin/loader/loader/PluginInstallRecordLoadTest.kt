package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.support.adoptAll
import dev.kuml.plugin.loader.support.fixtureClassEntries
import dev.kuml.plugin.loader.support.manifestJson
import dev.kuml.plugin.loader.support.writeJar
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

private const val PACKAGE = "dev.kuml.plugin.loader.loader."

class PluginInstallRecordLoadTest :
    FunSpec({
        val runtime = PluginVersion(major = 3, minor = 0, patch = 28)
        lateinit var root: File
        lateinit var user: File
        lateinit var system: File
        lateinit var extra: File

        beforeEach {
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-record-load-test").toFile()
            user = File(root, "user").apply { mkdirs() }
            system = File(root, "system").apply { mkdirs() }
            extra = File(root, "extra").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(user.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(system.toPath())
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            PluginRegistry.clearForTest()
            root.deleteRecursively()
        }

        fun jar(
            dir: File,
            id: String,
            fileName: String = "$id.jar",
            implementation: String = "GoodPlugin",
            more: Map<String, ByteArray> = emptyMap(),
        ) = writeJar(
            file = File(dir, fileName),
            entries =
                fixtureClassEntries(anchor = FixturePlugin::class.java) + more +
                    ("kuml-plugin.json" to manifestJson(id = id, PACKAGE + implementation).toByteArray()),
        )

        fun load() = PluginLoader.reload(runtimeVersion = runtime, extraPaths = listOf(extra.toPath()))

        fun PluginLoadReport.reasons() = failures.map { it.jar.name to it.reason }

        test("a recorded JAR loads, in every directory") {
            listOf(user to "u", system to "s", extra to "e").forEach { (dir, id) ->
                jar(dir = dir, id = id)
                adoptAll(dir)
            }
            val report = load()
            report.failures.shouldBeEmpty()
            report.loaded.map { it.id }.toSet() shouldBe setOf("u", "s", "e")
        }

        test("an unrecorded JAR is refused in every directory without running its code") {
            jar(dir = user, id = "u", implementation = "CountingPlugin")
            jar(dir = system, id = "s", implementation = "CountingPlugin")
            jar(dir = extra, id = "e", implementation = "CountingPlugin")
            val before = countingRuns()

            val report = load()

            report.loaded.shouldBeEmpty()
            report.failures.map { it.reason }.toSet() shouldBe setOf(PluginLoadFailureReason.NOT_RECORDED)
            val messages = report.failures.associate { it.jar.name to it.message }
            messages.getValue("u.jar") shouldContain "run: kuml plugin adopt u.jar"
            messages.getValue("s.jar") shouldContain "run: kuml plugin adopt --system s.jar"
            messages.getValue("e.jar") shouldBe "is not recorded in this directory"
            report.failures.forEach { it.message shouldNotContain root.name }
            countingRuns() shouldBe before
        }

        test("a changed byte is MODIFIED, the other JARs still load") {
            val changed = jar(dir = user, id = "changed", implementation = "CountingPlugin")
            jar(dir = user, id = "same")
            adoptAll(user)
            jar(dir = user, id = "changed", implementation = "CountingPlugin", more = mapOf("x" to ByteArray(1)))
            val before = countingRuns()

            val report = load()

            report.loaded.map { it.id } shouldBe listOf("same")
            report.reasons() shouldBe listOf(changed.name to PluginLoadFailureReason.MODIFIED)
            countingRuns() shouldBe before
        }

        test("a broken record refuses its directory only") {
            jar(dir = user, id = "u", implementation = "CountingPlugin")
            jar(dir = system, id = "s")
            adoptAll(system)
            File(user, PluginInstallStore.FILE_NAME).writeText("{")
            val before = countingRuns()

            val report = load()

            report.loaded.map { it.id } shouldBe listOf("s")
            report.reasons() shouldBe listOf("u.jar" to PluginLoadFailureReason.RECORD_UNUSABLE)
            countingRuns() shouldBe before
        }

        test("a refused user JAR falls back to the recorded system JAR of the same id") {
            jar(dir = system, id = "dup")
            adoptAll(system)
            jar(dir = user, id = "dup", implementation = "CountingPlugin")
            val before = countingRuns()

            val report = load()

            report.loaded.map { it.id } shouldContain "dup"
            report.reasons() shouldBe listOf("dup.jar" to PluginLoadFailureReason.NOT_RECORDED)
            countingRuns() shouldBe before
        }

        test("classes and resources keep coming from the checked bytes") {
            val file = jar(dir = user, id = "u", more = mapOf("data.txt" to "old".toByteArray()))
            adoptAll(user)
            load().failures.shouldBeEmpty()
            val loader =
                PluginRegistry
                    .get("u")
                    .shouldNotBeNull()
                    .classLoader
                    .shouldNotBeNull()

            writeJar(file = file, entries = mapOf("data.txt" to "new".toByteArray()))
            loader.getResourceAsStream("data.txt")!!.readBytes() shouldBe "old".toByteArray()
            file.delete()
            loader.loadClass("${PACKAGE}NotAPlugin").classLoader shouldBe loader
            loader.getResourceAsStream("data.txt")!!.readBytes() shouldBe "old".toByteArray()
        }

        test("a Class-Path in the JAR manifest is not followed") {
            writeJar(file = File(root, "other.jar"), entries = mapOf("other.txt" to ByteArray(1)))
            writeJar(file = File(user, "other.jar"), entries = mapOf("other.txt" to ByteArray(1)))
            val file =
                jar(
                    dir = user,
                    id = "u",
                    more = mapOf("META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\nClass-Path: other.jar\n\n".toByteArray()),
                )
            PluginClassLoader(snapshot = PluginJarSnapshot.read(jar = file)).use { it.getResource("other.txt") shouldBe null }
        }

        test("loadJar refuses another hash than the expected one") {
            val file = jar(dir = root, id = "x", implementation = "CountingPlugin")
            val before = countingRuns()
            shouldThrow<PluginLoadException> {
                PluginLoader.loadJar(jar = file, runtimeVersion = runtime, expectedSha256 = "0".repeat(64))
            }
            countingRuns() shouldBe before
            PluginLoader.loadJar(
                jar = file,
                runtimeVersion = runtime,
                expectedSha256 = PluginJarSnapshot.read(jar = file).sha256,
            )
        }
    })
