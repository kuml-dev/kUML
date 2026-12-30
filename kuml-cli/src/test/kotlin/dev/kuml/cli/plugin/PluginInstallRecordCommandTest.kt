package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.install.PluginInstallRecord
import dev.kuml.plugin.loader.install.PluginInstallSource
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginSignatureState
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginInstallRecordCommandTest :
    StringSpec({
        lateinit var root: File
        lateinit var pluginsDir: File
        lateinit var systemDir: File

        beforeEach {
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-plugin-record-").toFile()
            pluginsDir = File(root, "plugins").apply { mkdirs() }
            systemDir = File(root, "system").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(pluginsDir.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(systemDir.toPath())
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            PluginRegistry.clearForTest()
            root.deleteRecursively()
        }

        fun jar(
            dir: File,
            fileName: String,
            id: String = "same",
            version: String = "1.0.0",
            permissions: String = "[]",
            implementation: String = "CanaryPlugin",
        ): File {
            dir.mkdirs()
            val file = File(dir, fileName)
            ZipOutputStream(file.outputStream()).use { zip ->
                canaryClassEntries().forEach { (entry, bytes) ->
                    zip.putNextEntry(ZipEntry(entry))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(
                    (
                        """{"schemaVersion":1,"id":"$id","name":"P","version":"$version","pluginApiVersion":"1.0",""" +
                            """"extensions":[{"category":"theme","implementation":"dev.kuml.cli.plugin.$implementation","id":"e"}],""" +
                            """"permissions":$permissions}"""
                    ).toByteArray(),
                )
                zip.closeEntry()
            }
            return file
        }

        fun source(
            fileName: String = "p.jar",
            id: String = "same",
            version: String = "1.0.0",
            permissions: String = "[]",
        ) = jar(dir = File(root, "src-$version"), fileName = fileName, id = id, version = version, permissions = permissions)

        fun records(dir: File = pluginsDir): List<PluginInstallRecord> = PluginInstallStore(dir = dir.toPath()).records()

        fun recordFile() = File(pluginsDir, PluginInstallStore.FILE_NAME)

        fun sha256(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()

        fun install(
            file: File,
            vararg extra: String,
            installer: PluginInstaller = PluginInstaller(),
        ) = PluginInstallCommand(installer = installer).test(listOf(*extra) + file.absolutePath)

        fun installSkipping(
            file: File,
            installer: PluginInstaller = PluginInstaller(),
        ) = install(file, "--skip-signature-check", "--force", installer = installer)

        fun upgradeCommand(
            download: File,
            url: String = "https://plugins.kuml.dev/same.jar",
            installer: PluginInstaller = PluginInstaller(),
        ) = PluginUpgradeCommand(
            serviceFactory = {
                UpdateCheckService(
                    indexProvider = {
                        PluginRegistryIndex(
                            plugins =
                                listOf(
                                    PluginRegistryEntry(
                                        id = "same",
                                        category = "theme",
                                        name = "same",
                                        version = "2.0.0",
                                        manifest = "plugins/same/kuml-plugin.json",
                                        downloads = url,
                                        releases = listOf(releaseOf(jar = download, version = "2.0.0", url = url)),
                                    ),
                                ),
                        )
                    },
                    installedProvider = ::installedFromManifests,
                    runtimeVersion = parseRuntimeVersion(),
                )
            },
            downloaderFactory = {
                object : PluginDownloader() {
                    override fun download(
                        url: String,
                        expectedSha256: String,
                        expectedSize: Long,
                    ): DownloadedPlugin = DownloadedPlugin(jar = download.toPath(), sig = null)
                }
            },
            installer = installer,
        )

        fun captureErr(block: () -> Int): Pair<Int, String> {
            val captured = ByteArrayOutputStream()
            val original = System.err
            val status =
                try {
                    System.setErr(PrintStream(captured, true, "UTF-8"))
                    block()
                } finally {
                    System.setErr(original)
                }
            return status to captured.toString("UTF-8")
        }

        fun info(id: String = "same") =
            PluginInfoCommand(client = PluginRegistryClient(baseUrl = "http://127.0.0.1:1", timeoutSeconds = 2)).test(id)

        fun reload() = PluginReloadCommand().test("")

        /** Fails on the [failing]th write of the record. */
        fun failingWrites(failing: Int): PluginInstaller {
            var calls = 0
            return PluginInstaller(
                writeRecords = { records ->
                    if (++calls == failing) throw IOException("cannot write installed-plugins.json (test)")
                    write(records)
                },
            )
        }

        "install records hash, source, signature state and permissions" {
            val file = source(permissions = """["fs.write"]""")

            installSkipping(file).statusCode shouldBe 0

            val record = records().single()
            record.fileName shouldBe "p.jar"
            record.sha256 shouldBe sha256(file)
            record.source shouldBe PluginInstallSource.FILE
            record.origin shouldBe "p.jar"
            record.signature shouldBe PluginSignatureState.CHECK_SKIPPED
            record.declaredPermissions shouldBe listOf("fs.write")
            info().stdout shouldContain "Installed:    file, signature check-skipped"
            reload().statusCode shouldBe 0
        }

        "install records an accepted unsigned and a verified signature" {
            install(source(), "--allow-unsigned").statusCode shouldBe 0
            records().single().signature shouldBe PluginSignatureState.UNVERIFIED_ACCEPTED

            val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
            val file = source(version = "1.1.0")
            val signature =
                Signature.getInstance("Ed25519").run {
                    initSign(pair.private)
                    update(MessageDigest.getInstance("SHA-256").digest(file.readBytes()))
                    Base64.getEncoder().encodeToString(sign())
                }
            File("${file.absolutePath}.sig").writeText(signature)
            val key = Base64.getEncoder().encodeToString(pair.public.encoded)

            install(file, "--force", "--trusted-key", key).statusCode shouldBe 0

            records().single().signature shouldBe PluginSignatureState.VERIFIED
        }

        "upgrade records the registry URL without user info, query and fragment" {
            jar(pluginsDir, "same.jar")
            val download = jar(File(root, "dl"), "same.jar", version = "2.0.0")
            val content = sha256(download)

            upgradeCommand(download = download, url = "https://user:secret@plugins.kuml.dev/same.jar?token=qqzz#frag")
                .test("same --skip-signature-check")
                .statusCode shouldBe 0

            val record = records().single()
            record.source shouldBe PluginInstallSource.REGISTRY
            record.origin shouldBe "https://plugins.kuml.dev/same.jar"
            record.sha256 shouldBe content
            // Not hex digits: the record also holds a SHA-256.
            recordFile().readText() shouldNotContain "qqzz"
            recordFile().readText() shouldNotContain "secret"
        }

        listOf(1, 2).forEach { failing ->
            "if write $failing of the record fails, the old plugin is unchanged and still loads" {
                installSkipping(source()).statusCode shouldBe 0
                val old = File(pluginsDir, "p.jar").readBytes()
                val oldRecords = records()

                val result = installSkipping(source(fileName = "new.jar", version = "2.0.0"), installer = failingWrites(failing))

                result.statusCode shouldBe ExitCodes.IO_ERROR
                pluginsDir.pluginFiles() shouldBe listOf("p.jar")
                File(pluginsDir, "p.jar").readBytes().contentEquals(old) shouldBe true
                records() shouldBe oldRecords
                PluginRegistry.clearForTest()
                reload().statusCode shouldBe 0
            }

            "if write $failing of the record fails during an upgrade, the old plugin still loads" {
                installSkipping(source()).statusCode shouldBe 0
                val old = File(pluginsDir, "p.jar").readBytes()
                val download = jar(File(root, "dl"), "p.jar", version = "2.0.0")

                val (status, _) =
                    captureErr {
                        upgradeCommand(download = download, installer = failingWrites(failing))
                            .test("same --skip-signature-check")
                            .statusCode
                    }

                status shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
                File(pluginsDir, "p.jar").readBytes().contentEquals(old) shouldBe true
                PluginRegistry.clearForTest()
                reload().statusCode shouldBe 0
            }
        }

        "with a broken record install, upgrade and adopt change nothing, list and info work, remove deletes" {
            val installed = jar(pluginsDir, "p.jar")
            val content = installed.readBytes()
            recordFile().writeText("{ broken")

            val install = installSkipping(source(fileName = "new.jar", version = "2.0.0"))
            install.statusCode shouldBe ExitCodes.IO_ERROR
            install.stderr shouldContain "installed-plugins.json cannot be used"
            val download = jar(File(root, "dl"), "p.jar", version = "2.0.0")
            captureErr { upgradeCommand(download = download).test("same --skip-signature-check").statusCode }
                .first shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            PluginAdoptCommand().test("p.jar").statusCode shouldBe ExitCodes.IO_ERROR

            pluginsDir.pluginFiles() shouldBe listOf("p.jar")
            installed.readBytes().contentEquals(content) shouldBe true
            recordFile().readText() shouldBe "{ broken"

            val list = PluginListCommand().test("")
            list.statusCode shouldBe 0
            list.stdout shouldContain "Not loaded:   the install record"
            info().statusCode shouldBe 0
            info().stdout shouldContain "Not loaded:"

            val remove = PluginRemoveCommand().test("same")
            remove.statusCode shouldBe 0
            remove.stderr shouldContain "record was not updated"
            pluginsDir.pluginFiles().shouldBeEmpty()
            recordFile().readText() shouldBe "{ broken"
        }

        "a JAR copied by hand is refused until it is adopted, and again after a change" {
            val file = jar(pluginsDir, "p.jar", permissions = """["fs.read"]""")
            reload().statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            reload().stderr shouldContain "kuml plugin adopt p.jar"
            PluginListCommand().test("").stdout shouldContain "Not loaded:   not installed"

            val before = canaryRuns()
            val adopt = PluginAdoptCommand().test("p.jar")

            adopt.statusCode shouldBe 0
            adopt.stdout shouldContain "Adopted: same v1.0.0"
            adopt.stdout shouldContain sha256(file)
            adopt.stdout shouldContain "not enforced"
            adopt.stderr shouldContain "signature was not checked"
            canaryRuns() shouldBe before
            records().single().source shouldBe PluginInstallSource.ADOPTED
            records().single().signature shouldBe PluginSignatureState.NOT_CHECKED
            reload().statusCode shouldBe 0

            PluginAdoptCommand().test("p.jar").stdout shouldContain "already recorded"

            jar(pluginsDir, "p.jar", version = "1.0.1")
            reload().stderr shouldContain "SHA-256 does not match"
            PluginAdoptCommand().test("p.jar").stdout shouldContain "differs from the recorded file"
            records().single().version shouldBe "1.0.1"
            reload().statusCode shouldBe 0
        }

        "adopt --system records in the system-wide directory" {
            jar(systemDir, "s.jar")

            PluginAdoptCommand().test("s.jar").statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            PluginAdoptCommand().test("--system s.jar").statusCode shouldBe 0

            records(systemDir).single().fileName shouldBe "s.jar"
            reload().statusCode shouldBe 0
        }

        "adopt only takes a file name of the directory and a readable manifest" {
            val outside = jar(root, "x.jar")
            File(pluginsDir, "junk.jar").writeText("not a zip")

            listOf("../x.jar", outside.absolutePath, "missing.jar", "junk.jar").forEach {
                PluginAdoptCommand().test(listOf(it)).statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            }
            recordFile().exists() shouldBe false
        }

        "adopt prints no control characters" {
            jar(pluginsDir, "p.jar", id = """bad\u001b[2J""", permissions = """["a\u001b[31m"]""")

            val result = PluginAdoptCommand().test("p.jar")

            result.statusCode shouldBe 0
            result.output shouldNotContain "\u001b"
        }

        "remove drops the record, so the same JAR copied back is refused" {
            val file = source()
            installSkipping(file).statusCode shouldBe 0

            PluginRemoveCommand().test("same").statusCode shouldBe 0

            records().shouldBeEmpty()
            file.copyTo(File(pluginsDir, "p.jar"))
            PluginRegistry.clearForTest()
            reload().statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
        }

        "an upgrade of an unrecorded JAR asks for all permissions" {
            jar(pluginsDir, "same.jar", permissions = """["fs.write"]""")
            val download = jar(File(root, "dl"), "same.jar", version = "2.0.0", permissions = """["fs.write"]""")
            val originalIn = System.`in`
            val result =
                try {
                    System.setIn("n\n".byteInputStream())
                    upgradeCommand(download = download).test("same --skip-signature-check")
                } finally {
                    System.setIn(originalIn)
                }

            result.stdout shouldContain "1 declined"
            records().shouldBeEmpty()
        }

        "a file name that differs only in case still loads after --force" {
            installSkipping(source(fileName = "Canary.jar")).statusCode shouldBe 0
            installSkipping(source(fileName = "canary.jar", version = "2.0.0")).statusCode shouldBe 0

            pluginsDir.pluginFiles().size shouldBe 1
            PluginRegistry.clearForTest()
            reload().statusCode shouldBe 0
        }
    })
