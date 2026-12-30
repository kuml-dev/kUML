package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val PKG = "dev.kuml.cli.plugin."

class PluginFaultToleranceCommandTest :
    StringSpec({
        lateinit var root: File
        lateinit var pluginsDir: File
        lateinit var sourceDir: File

        beforeEach {
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-plugin-fault-cli-").toFile()
            pluginsDir = File(root, "plugins").apply { mkdirs() }
            sourceDir = File(root, "source").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(pluginsDir.toPath())
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            PluginRegistry.clearForTest()
            root.deleteRecursively()
        }

        fun jar(
            dir: File,
            fileName: String,
            id: String,
            implementation: String = "CanaryPlugin",
            name: String = "Canary",
            permissions: String = "[]",
            versionRange: String = ">=0.1.0",
            version: String = "1.0.0",
            apiVersion: String? = "1.0",
        ): File {
            val file = File(dir, fileName)
            ZipOutputStream(file.outputStream()).use { zip ->
                canaryClassEntries().forEach { (entry, bytes) ->
                    zip.putNextEntry(ZipEntry(entry))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                val api = apiVersion?.let { """"pluginApiVersion":"$it",""" }.orEmpty()
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(
                    (
                        """{"schemaVersion":1,"id":"$id","name":"$name","version":"$version","kumlVersionRange":"$versionRange",$api""" +
                            """"extensions":[{"category":"theme","implementation":"$PKG$implementation","id":"e"}],""" +
                            """"permissions":$permissions}"""
                    ).toByteArray(),
                )
                zip.closeEntry()
            }
            return file
        }

        fun corrupt(fileName: String = "corrupt.jar") = File(pluginsDir, fileName).apply { writeText("not a zip") }

        fun entry(
            id: String,
            download: File?,
        ) = PluginRegistryEntry(
            id = id,
            category = "theme",
            name = id,
            version = "2.0.0",
            manifest = "plugins/$id/kuml-plugin.json",
            downloads = "https://plugins.kuml.dev/plugins/$id/releases/latest/$id.jar",
            releases = listOf(releaseOf(jar = download, version = "2.0.0")),
        )

        fun service(
            id: String,
            download: File? = null,
        ) = UpdateCheckService(
            indexProvider = { PluginRegistryIndex(plugins = listOf(entry(id = id, download = download))) },
            installedProvider = ::installedFromManifests,
            runtimeVersion = parseRuntimeVersion(),
        )

        /** Runs `upgrade --all` with [downloaded] as the download; returns the exit code and `System.err`. */
        fun runUpgrade(
            downloaded: File,
            service: UpdateCheckService,
        ): Pair<Int, String> {
            val captured = ByteArrayOutputStream()
            val original = System.err
            val command =
                PluginUpgradeCommand(
                    serviceFactory = { service },
                    downloaderFactory = {
                        object : PluginDownloader() {
                            override fun download(
                                url: String,
                                expectedSha256: String,
                                expectedSize: Long,
                            ): DownloadedPlugin = DownloadedPlugin(jar = downloaded.toPath(), sig = null)
                        }
                    },
                )
            val result =
                try {
                    System.setErr(PrintStream(captured, true, "UTF-8"))
                    command.test("--all --yes --skip-signature-check")
                } finally {
                    System.setErr(original)
                }
            return result.statusCode to captured.toString("UTF-8")
        }

        fun assertNoControlCharacters(text: String) {
            text.filter { it != '\n' && Character.getType(it).toByte() in setOf(Character.CONTROL, Character.FORMAT) } shouldBe ""
        }

        "list, info, permissions, remove and check-updates run no plugin code, reload does" {
            jar(pluginsDir, "canary.jar", "canary")
            adoptAll(pluginsDir)
            val before = canaryRuns()

            PluginListCommand().test("").statusCode shouldBe 0
            PluginInfoCommand(client = offlineClient()).test("canary").statusCode shouldBe 0
            PluginPermissionsCommand().test("canary").statusCode shouldBe 0
            PluginCheckUpdatesCommand(serviceFactory = { service("canary") }).test("").statusCode shouldBe
                ExitCodes.PLUGIN_UPDATES_AVAILABLE
            canaryRuns() shouldBe before

            PluginReloadCommand().test("").statusCode shouldBe 0
            canaryRuns() shouldBe before + 1

            PluginRegistry.clearForTest()
            PluginRemoveCommand().test("canary").statusCode shouldBe 0
            canaryRuns() shouldBe before + 1
        }

        "list shows the good plugin and names a corrupt JAR on stderr without a path" {
            jar(pluginsDir, "canary.jar", "canary")
            corrupt()

            val result = PluginListCommand().test("")

            result.statusCode shouldBe 0
            result.stdout shouldContain "canary"
            result.stderr shouldContain "corrupt.jar"
            result.output shouldNotContain root.name
        }

        "remove deletes a plugin with a throwing constructor while other JARs are broken" {
            val broken = jar(pluginsDir, "broken.jar", "broken", implementation = "BrokenCanaryPlugin")
            val other = corrupt()

            PluginRemoveCommand().test("broken").statusCode shouldBe 0

            broken.exists() shouldBe false
            other.exists() shouldBe true
        }

        "remove accepts a JAR file name" {
            val other = corrupt()
            PluginRemoveCommand().test("corrupt.jar").statusCode shouldBe 0
            other.exists() shouldBe false
        }

        "remove never follows a path given by the user" {
            val outside = jar(root, "x.jar", "outside")

            PluginRemoveCommand().test(listOf("../x.jar")).statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            PluginRemoveCommand().test(listOf(outside.absolutePath)).statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND

            outside.exists() shouldBe true
        }

        "remove with a duplicate id deletes both and names them" {
            val first = jar(pluginsDir, "a.jar", "dup")
            val second = jar(pluginsDir, "b.jar", "dup")

            val result = PluginRemoveCommand().test("dup")

            result.statusCode shouldBe 0
            result.output shouldContain "a.jar, b.jar"
            first.exists() || second.exists() shouldBe false
        }

        "remove reports IO_ERROR when the JAR cannot be deleted" {
            val file = jar(pluginsDir, "locked.jar", "locked")
            val posix = runCatching { Files.getPosixFilePermissions(pluginsDir.toPath()) }.isSuccess
            if (posix && System.getProperty("user.name") != "root") {
                Files.setPosixFilePermissions(pluginsDir.toPath(), PosixFilePermissions.fromString("r-xr-xr-x"))
                try {
                    val result = PluginRemoveCommand().test("locked")
                    result.statusCode shouldBe ExitCodes.IO_ERROR
                    result.output shouldNotContain "Removed:"
                    file.exists() shouldBe true
                } finally {
                    Files.setPosixFilePermissions(pluginsDir.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"))
                }
            }
        }

        "manifest text cannot inject terminal control sequences" {
            val esc = "\\u001b[2J"
            val bidi = "\\u202e"
            val id = "evil$esc$bidi"
            val rawId = "evil" + 0x1b.toChar() + "[2J" + 0x202e.toChar()
            val source = jar(sourceDir, "evil.jar", id, name = "n$esc$bidi", permissions = """["p$esc$bidi"]""")

            val install = PluginInstallCommand().test(listOf("--skip-signature-check", source.absolutePath))
            install.statusCode shouldBe 0
            val list = PluginListCommand().test("")
            val info = PluginInfoCommand(client = offlineClient()).test(listOf(rawId))
            val permissions = PluginPermissionsCommand().test(listOf(rawId))
            val downloaded = jar(sourceDir, "evil-2.jar", id, name = "n$esc", permissions = """["p$esc$bidi","q$esc"]""", version = "2.0.0")
            val upgrade =
                PluginUpgradeCommand(
                    serviceFactory = { service(id = rawId, download = downloaded) },
                    downloaderFactory = {
                        object : PluginDownloader() {
                            override fun download(
                                url: String,
                                expectedSha256: String,
                                expectedSize: Long,
                            ): DownloadedPlugin = DownloadedPlugin(jar = downloaded.toPath(), sig = null)
                        }
                    },
                ).test("--all --yes --skip-signature-check")

            upgrade.statusCode shouldBe 0
            list.output shouldContain "evil?"
            listOf(install, list, info, permissions, upgrade).forEach { assertNoControlCharacters(it.output) }
        }

        "install refuses an installed id without --force and replaces the old JAR with it" {
            val old = jar(pluginsDir, "old.jar", "same")
            val source = jar(sourceDir, "new.jar", "same")

            PluginInstallCommand().test(listOf("--skip-signature-check", source.absolutePath)).statusCode shouldBe 1
            old.exists() shouldBe true

            PluginInstallCommand().test(listOf("--skip-signature-check", "--force", source.absolutePath)).statusCode shouldBe 0
            old.exists() shouldBe false
            File(pluginsDir, "new.jar").exists() shouldBe true
        }

        "install --force keeps the old JAR when the new one does not load" {
            val old = jar(pluginsDir, "old.jar", "same")
            val source = jar(sourceDir, "new.jar", "same", implementation = "BrokenCanaryPlugin")

            val result = PluginInstallCommand().test(listOf("--skip-signature-check", "--force", source.absolutePath))

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            old.exists() shouldBe true
            File(pluginsDir, "new.jar").exists() shouldBe false
        }

        "install --force restores a JAR of the same name when the new one does not load" {
            val old = jar(pluginsDir, "p.jar", "same")
            val content = old.readBytes()
            val source = jar(sourceDir, "p.jar", "same", implementation = "BrokenCanaryPlugin")

            PluginInstallCommand().test(listOf("--skip-signature-check", "--force", source.absolutePath)).statusCode shouldBe
                ExitCodes.PLUGIN_NOT_FOUND

            old.readBytes().contentEquals(content) shouldBe true
        }

        "install keeps the installed JAR when copying the new one fails" {
            val old = jar(pluginsDir, "p.jar", "same")
            val content = old.readBytes()
            val source = jar(sourceDir, "p.jar", "same")
            val failingCopy: (File, File) -> Unit = { _, target ->
                target.writeText("partial")
                throw IOException("disk full")
            }

            val result =
                PluginInstallCommand(installer = PluginInstaller(copyJar = failingCopy))
                    .test(listOf("--skip-signature-check", "--force", source.absolutePath))

            result.statusCode shouldBe ExitCodes.IO_ERROR
            old.readBytes().contentEquals(content) shouldBe true
            pluginsDir.pluginFiles() shouldBe listOf("p.jar")

            old.delete()
            PluginInstallCommand(installer = PluginInstaller(copyJar = failingCopy))
                .test(listOf("--skip-signature-check", source.absolutePath))
                .statusCode shouldBe ExitCodes.IO_ERROR
            pluginsDir.pluginFiles() shouldBe emptyList()
        }

        "remove does not delete a plugin that is installed system-wide only" {
            val systemDir = File(root, "system").apply { mkdirs() }
            PluginScanPath.overrideSystemPluginDirForTest(systemDir.toPath())
            val shared = jar(systemDir, "shared.jar", "shared")

            val result = PluginRemoveCommand().test("shared")

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            result.stderr shouldContain "system-wide only"
            result.output shouldNotContain "Removed:"
            shared.exists() shouldBe true
        }

        "remove deletes the user copy and says that the system-wide copy remains" {
            val systemDir = File(root, "system").apply { mkdirs() }
            PluginScanPath.overrideSystemPluginDirForTest(systemDir.toPath())
            val shared = jar(systemDir, "shared.jar", "shared")
            val own = jar(pluginsDir, "own.jar", "shared")

            val result = PluginRemoveCommand().test("shared")

            result.statusCode shouldBe 0
            result.output shouldContain "system-wide copy in"
            own.exists() shouldBe false
            shared.exists() shouldBe true
        }

        "reload exits 40 for a defective JAR and still loads the good one" {
            jar(pluginsDir, "canary.jar", "canary")
            adoptAll(pluginsDir)
            corrupt()

            val result = PluginReloadCommand().test("")

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            result.output shouldContain "1 plugin(s) loaded"
            result.stderr shouldContain "corrupt.jar"
        }

        "reload exits 40 and names the JAR and the hidden host class" {
            jar(pluginsDir, "hidden.jar", "hidden", implementation = "HiddenHostClassPlugin")
            adoptAll(pluginsDir)

            val result = PluginReloadCommand().test("")

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            result.stderr shouldContain "hidden.jar"
            result.stderr shouldContain "dev.kuml.renderer.theme.core.ThemeRegistry"
            result.stderr shouldContain "not visible to plugins"
        }

        "install of a JAR that needs a hidden host class fails and keeps the old version" {
            val old = jar(pluginsDir, "old.jar", "same")
            val content = old.readBytes()
            val source = jar(sourceDir, "new.jar", "same", implementation = "HiddenHostClassPlugin")

            val result = PluginInstallCommand().test(listOf("--skip-signature-check", "--force", source.absolutePath))

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            result.stderr shouldContain "ThemeRegistry"
            old.readBytes().contentEquals(content) shouldBe true
            File(pluginsDir, "new.jar").exists() shouldBe false
        }

        "list names a JAR with an invalid version range on stderr and exits 0" {
            jar(pluginsDir, "range.jar", "range", versionRange = ">=3.x")

            val result = PluginListCommand().test("")

            result.statusCode shouldBe 0
            result.stderr shouldContain "range.jar"
            result.stderr shouldContain "kumlVersionRange"
        }

        "install refuses an invalid version range and keeps the installed version, also with --force" {
            val old = jar(pluginsDir, "old.jar", "same")
            val content = old.readBytes()
            val source = jar(sourceDir, "new.jar", "same", versionRange = "==1.0")

            listOf(emptyList(), listOf("--force")).forEach { extra ->
                val result = PluginInstallCommand().test(listOf("--skip-signature-check") + extra + source.absolutePath)
                result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
                result.stderr shouldContain "Invalid manifest in 'new.jar'"
            }

            File(pluginsDir, "new.jar").exists() shouldBe false
            old.readBytes().contentEquals(content) shouldBe true
        }

        "upgrade to a JAR with an invalid version range fails and keeps the old JAR" {
            val old = jar(pluginsDir, "old.jar", "same")
            val content = old.readBytes()
            val downloaded = jar(sourceDir, "new.jar", "same", versionRange = "[1.0,)")

            val capturedErr = ByteArrayOutputStream()
            val origErr = System.err
            val upgrade =
                PluginUpgradeCommand(
                    serviceFactory = { service(id = "same", download = downloaded) },
                    downloaderFactory = {
                        object : PluginDownloader() {
                            override fun download(
                                url: String,
                                expectedSha256: String,
                                expectedSize: Long,
                            ): DownloadedPlugin = DownloadedPlugin(jar = downloaded.toPath(), sig = null)
                        }
                    },
                )
            val result =
                try {
                    System.setErr(PrintStream(capturedErr, true, "UTF-8"))
                    upgrade.test("--all --yes --skip-signature-check")
                } finally {
                    System.setErr(origErr)
                }

            result.statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            capturedErr.toString("UTF-8") shouldContain "Invalid manifest in downloaded JAR"
            old.readBytes().contentEquals(content) shouldBe true
            pluginsDir.pluginFiles() shouldBe listOf("old.jar")
        }

        listOf(null, "2.0").forEach { declared ->
            "install refuses plugin API version $declared with 41 and runs no plugin code, also with --force" {
                val old = jar(pluginsDir, "old.jar", "same")
                val content = old.readBytes()
                val source = jar(sourceDir, "new.jar", "same", apiVersion = declared)
                val before = canaryRuns()

                listOf(emptyList(), listOf("--force")).forEach { extra ->
                    val result = PluginInstallCommand().test(listOf("--skip-signature-check") + extra + source.absolutePath)
                    result.statusCode shouldBe ExitCodes.PLUGIN_VERSION_INCOMPATIBLE
                    result.stderr shouldContain "this kUML supports 1.0"
                }

                canaryRuns() shouldBe before
                pluginsDir.pluginFiles() shouldBe listOf("old.jar")
                old.readBytes().contentEquals(content) shouldBe true
            }
        }

        "upgrade to a JAR without a plugin API version fails and keeps the old JAR" {
            val old = jar(pluginsDir, "old.jar", "same")
            val content = old.readBytes()
            val downloaded = jar(sourceDir, "new.jar", "same", version = "2.0.0", apiVersion = null)
            val before = canaryRuns()

            val (status, err) = runUpgrade(downloaded = downloaded, service = service(id = "same", download = downloaded))

            status shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            err shouldContain "declares no plugin API version"
            canaryRuns() shouldBe before
            old.readBytes().contentEquals(content) shouldBe true
            pluginsDir.pluginFiles() shouldBe listOf("old.jar")
        }

        "upgrade replaces an installed JAR without a plugin API version" {
            jar(pluginsDir, "old.jar", "same", apiVersion = null)
            val downloaded = jar(sourceDir, "new.jar", "same", version = "2.0.0")
            val content = downloaded.readBytes()

            val (status, _) = runUpgrade(downloaded = downloaded, service = service(id = "same", download = downloaded))

            status shouldBe 0
            pluginsDir.pluginFiles() shouldBe listOf("new.jar")
            File(pluginsDir, "new.jar").readBytes().contentEquals(content) shouldBe true
        }

        "install --force replaces an installed JAR without a plugin API version" {
            jar(pluginsDir, "old.jar", "same", apiVersion = null)
            val source = jar(sourceDir, "new.jar", "same", version = "2.0.0")

            val result = PluginInstallCommand().test(listOf("--skip-signature-check", "--force", source.absolutePath))

            result.statusCode shouldBe 0
            pluginsDir.pluginFiles() shouldBe listOf("new.jar")
        }

        "list, info, reload and remove handle an installed JAR without a plugin API version" {
            jar(pluginsDir, "old.jar", "old", apiVersion = null)
            val before = canaryRuns()

            val list = PluginListCommand().test("")
            list.statusCode shouldBe 0
            list.stdout shouldContain "Plugin API:  none declared"
            list.stdout shouldContain "Incompatible: Plugin 'old' declares no plugin API version"

            val info = PluginInfoCommand(client = offlineClient()).test("old")
            info.statusCode shouldBe 0
            info.stdout shouldContain "Plugin API:   none declared (not supported, this kUML supports 1.0)"

            val reload = PluginReloadCommand().test("")
            reload.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            reload.stderr shouldContain "declares no plugin API version"
            canaryRuns() shouldBe before

            PluginRemoveCommand().test("old").statusCode shouldBe 0
            pluginsDir.pluginFiles() shouldBe emptyList()
        }

        "info shows a supported plugin API version" {
            jar(pluginsDir, "ok.jar", "ok")

            val info = PluginInfoCommand(client = offlineClient()).test("ok")

            info.stdout shouldContain "Plugin API:   1.0 (supported)"
        }

        "reload exits 40 for a JAR with an invalid version range" {
            jar(pluginsDir, "range.jar", "range", versionRange = "3.0.0")

            val result = PluginReloadCommand().test("")

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            result.stderr shouldContain "range.jar"
        }
    })

private fun offlineClient() =
    dev.kuml.plugin.loader.registry
        .PluginRegistryClient(baseUrl = "http://127.0.0.1:1", timeoutSeconds = 2)
