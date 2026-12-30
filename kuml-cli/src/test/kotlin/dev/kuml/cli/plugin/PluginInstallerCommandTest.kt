package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import com.sun.net.httpserver.HttpServer
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Both `install` and `upgrade` go through [PluginInstaller]; every case checks bytes and the full file list. */
class PluginInstallerCommandTest :
    StringSpec({
        lateinit var root: File
        lateinit var pluginsDir: File

        beforeEach {
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-plugin-installer-").toFile()
            pluginsDir = File(root, "plugins").apply { mkdirs() }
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
            version: String = "1.0.0",
            implementation: String = "CanaryPlugin",
            permissions: String = "[]",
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
                        """{"schemaVersion":1,"id":"$id","name":"P","version":"$version","kumlVersionRange":">=0.1.0",""" +
                            """"pluginApiVersion":"1.0",""" +
                            """"extensions":[{"category":"theme","implementation":"dev.kuml.cli.plugin.$implementation","id":"e"}],""" +
                            """"permissions":$permissions}"""
                    ).toByteArray(),
                )
                zip.closeEntry()
            }
            return file
        }

        fun installed(
            fileName: String,
            id: String = "same",
            version: String = "1.0.0",
        ) = jar(dir = pluginsDir, fileName = fileName, id = id, version = version)

        fun downloaded(
            fileName: String,
            id: String = "same",
            version: String = "2.0.0",
            implementation: String = "CanaryPlugin",
            permissions: String = "[]",
        ) = jar(
            dir = File(root, "dl"),
            fileName = fileName,
            id = id,
            version = version,
            implementation = implementation,
            permissions = permissions,
        )

        fun upgradeCommand(
            download: File,
            registryVersion: String = "2.0.0",
            signature: String? = null,
            keys: List<PluginSigningKey> = emptyList(),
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
                                        version = registryVersion,
                                        manifest = "plugins/same/kuml-plugin.json",
                                        downloads = "https://plugins.kuml.dev/same.jar",
                                        signingKeys = keys,
                                        releases = listOf(releaseOf(jar = download, version = registryVersion)),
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
                    ): DownloadedPlugin = DownloadedPlugin(jar = download.toPath(), sig = signature)
                }
            },
            installer = installer,
        )

        fun upgrade(
            download: File,
            installer: PluginInstaller = PluginInstaller(),
        ) = upgradeCommand(download = download, installer = installer).test("same --skip-signature-check")

        fun install(
            source: File,
            vararg extra: String,
            installer: PluginInstaller = PluginInstaller(),
        ) = PluginInstallCommand(installer = installer)
            .test(listOf("--skip-signature-check") + extra + source.absolutePath)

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

        // Without the install record and its lock file; `.tmp` and `.bak` files stay visible.
        fun files() = pluginsDir.pluginFiles()

        fun File.has(bytes: ByteArray) = readBytes().contentEquals(bytes)

        fun move(
            source: File,
            target: File,
        ) {
            Files.move(source.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }

        "upgrade replaces the old JAR with one of another file name" {
            installed("old.jar")
            val download = downloaded("new.jar")
            val content = download.readBytes()

            upgrade(download).statusCode shouldBe 0

            files() shouldBe listOf("new.jar")
            File(pluginsDir, "new.jar").has(content) shouldBe true
            PluginListCommand().test("").stdout shouldContain "same  v2.0.0"
        }

        "upgrade to a JAR that does not load keeps the old JAR byte for byte" {
            listOf("old.jar", "new.jar").forEach { downloadName ->
                pluginsDir.listFiles()?.forEach { it.delete() }
                val old = installed("old.jar")
                val content = old.readBytes()

                val result = upgrade(downloaded(fileName = downloadName, implementation = "BrokenCanaryPlugin"))

                result.statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
                files() shouldBe listOf("old.jar")
                old.has(content) shouldBe true
            }
        }

        "a partially written copy leaves the old JAR untouched" {
            val old = installed("p.jar")
            val content = old.readBytes()
            val installer =
                PluginInstaller(copyJar = { _, target ->
                    target.writeText("partial")
                    throw IOException("disk full")
                })

            upgrade(download = downloaded("p.jar"), installer = installer).statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED

            files() shouldBe listOf("p.jar")
            old.has(content) shouldBe true
        }

        "a silently truncated copy is refused" {
            val old = installed("p.jar")
            val content = old.readBytes()
            val installer =
                PluginInstaller(copyJar = { source, target ->
                    target.writeBytes(source.readBytes().copyOf(source.length().toInt() - 1))
                })

            upgrade(download = downloaded("p.jar"), installer = installer).statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED

            files() shouldBe listOf("p.jar")
            old.has(content) shouldBe true
        }

        "a failing rename into place keeps the previous state" {
            listOf("old.jar", "new.jar").forEach { downloadName ->
                pluginsDir.listFiles()?.forEach { it.delete() }
                val old = installed("old.jar")
                val content = old.readBytes()
                val installer =
                    PluginInstaller(moveJar = { source, target ->
                        if (source.name.endsWith(".tmp")) throw IOException("move failed")
                        move(source = source, target = target)
                    })

                upgrade(download = downloaded(downloadName), installer = installer).statusCode shouldBe
                    ExitCodes.PLUGIN_UPGRADE_FAILED

                files() shouldBe listOf("old.jar")
                old.has(content) shouldBe true
            }
        }

        "if the second old JAR cannot be moved away, both old JARs are restored" {
            val first = installed("a.jar")
            val second = installed(fileName = "b.jar", version = "1.1.0")
            val contents = listOf(first.readBytes(), second.readBytes())
            val installer =
                PluginInstaller(moveJar = { source, target ->
                    if (source.name == "b.jar") throw IOException("locked")
                    move(source = source, target = target)
                })

            val result = install(downloaded("new.jar"), "--force", installer = installer)

            result.statusCode shouldBe ExitCodes.IO_ERROR
            files() shouldBe listOf("a.jar", "b.jar")
            first.has(contents[0]) shouldBe true
            second.has(contents[1]) shouldBe true
        }

        "if restoring fails too, the backup is kept and named" {
            val first = installed("a.jar")
            installed(fileName = "b.jar", version = "1.1.0")
            val content = first.readBytes()
            val installer =
                PluginInstaller(moveJar = { source, target ->
                    if (source.name == "b.jar" || target.name == "a.jar") throw IOException("locked")
                    move(source = source, target = target)
                })

            val result = install(downloaded("new.jar"), "--force", installer = installer)

            result.statusCode shouldBe ExitCodes.IO_ERROR
            val backup = files().single { it.endsWith(".bak") }
            files() shouldBe listOf(backup, "b.jar")
            File(pluginsDir, backup).has(content) shouldBe true
            result.stderr shouldContain backup
            result.stderr shouldContain "a.jar"
        }

        "upgrade refuses a validly signed JAR whose manifest version differs from the registry version" {
            val old = installed("old.jar")
            val content = old.readBytes()
            val download = downloaded(fileName = "new.jar", version = "1.0.0")
            val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
            val signature =
                Signature.getInstance("Ed25519").run {
                    initSign(keys.private)
                    update(MessageDigest.getInstance("SHA-256").digest(download.readBytes()))
                    Base64.getEncoder().encodeToString(sign())
                }
            val key =
                PluginSigningKey(
                    publicKey = Base64.getEncoder().encodeToString(keys.public.encoded),
                    keyId = "k",
                    validFrom = "2020-01-01",
                )

            val (status, err) =
                captureErr {
                    upgradeCommand(download = download, signature = signature, keys = listOf(key)).test("same").statusCode
                }

            status shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            err shouldContain "declares version '1.0.0' but the registry lists '2.0.0'"
            files() shouldBe listOf("old.jar")
            old.has(content) shouldBe true
        }

        "versions are compared by meaning, unreadable ones as text" {
            sameVersion(registry = "2.0", manifest = "2.0.0") shouldBe true
            sameVersion(registry = "2.0.0-rc.1", manifest = "2.0.0") shouldBe false
            sameVersion(registry = "foo", manifest = "bar") shouldBe false
            sameVersion(registry = "foo", manifest = "foo") shouldBe true
        }

        "an installed id is detected under another file name in a fresh process" {
            install(downloaded("one.jar")).statusCode shouldBe 0
            PluginRegistry.clearForTest()

            install(downloaded("two.jar")).statusCode shouldBe 1

            files() shouldBe listOf("one.jar")
        }

        "--force leaves exactly one JAR, also with two older ones" {
            installed("a.jar")
            install(downloaded("new.jar"), "--force").statusCode shouldBe 0
            files() shouldBe listOf("new.jar")

            installed("a.jar")
            installed("b.jar")
            install(downloaded("third.jar"), "--force").statusCode shouldBe 0
            files() shouldBe listOf("third.jar")
        }

        "install --force never overwrites the JAR of another plugin" {
            val foreign = installed(fileName = "p.jar", id = "other")
            val content = foreign.readBytes()

            install(downloaded("p.jar"), "--force").statusCode shouldBe ExitCodes.IO_ERROR

            files() shouldBe listOf("p.jar")
            foreign.has(content) shouldBe true
        }

        "a file without a usable manifest is overwritten only with --force" {
            val broken = File(pluginsDir, "p.jar").apply { writeText("not a zip") }

            install(downloaded("p.jar")).statusCode shouldBe ExitCodes.IO_ERROR
            broken.readText() shouldBe "not a zip"

            install(downloaded("p.jar"), "--force").statusCode shouldBe 0
            files() shouldBe listOf("p.jar")
        }

        "upgrade falls back to the id as file name if the download is named like a foreign JAR" {
            installed("old.jar")
            val foreign = installed(fileName = "plugin.jar", id = "other")
            val content = foreign.readBytes()

            upgrade(downloaded("plugin.jar")).statusCode shouldBe 0

            files() shouldBe listOf("plugin.jar", "same.jar")
            foreign.has(content) shouldBe true
        }

        "a file name without .jar is replaced by the id, so that the plugin is found" {
            listOf("p.zip", "P.JAR").forEach { name ->
                pluginsDir.listFiles()?.forEach { it.delete() }
                install(downloaded(name)).statusCode shouldBe 0
                files() shouldBe listOf("same.jar")
                PluginListCommand().test("").stdout shouldContain "same"
            }

            pluginsDir.listFiles()?.forEach { it.delete() }
            installed("old.jar")
            upgrade(downloaded("download")).statusCode shouldBe 0
            files() shouldBe listOf("same.jar")
        }

        "installing the installed file itself with --force keeps it" {
            val file = installed("p.jar")
            val content = file.readBytes()

            install(file, "--force").statusCode shouldBe 0

            files() shouldBe listOf("p.jar")
            file.has(content) shouldBe true
        }

        "file names that differ only in case leave one working JAR" {
            installed("Canary.jar")
            val source = downloaded("canary.jar")
            val content = source.readBytes()

            install(source, "--force").statusCode shouldBe 0

            files().size shouldBe 1
            File(pluginsDir, files().single()).has(content) shouldBe true
        }

        "a symlinked JAR of the same id does not survive next to its replacement" {
            val real = installed("b.jar")
            val link = File(pluginsDir, "a.jar").toPath()
            val linked = runCatching { Files.createSymbolicLink(link, real.toPath().fileName) }.isSuccess
            if (linked) {
                install(downloaded("a.jar"), "--force").statusCode shouldBe 0

                files() shouldBe listOf("a.jar")
                Files.isSymbolicLink(link) shouldBe false
            }
        }

        "declined new permissions are not counted as an upgrade" {
            val old = installed("old.jar")
            val content = old.readBytes()
            val download = downloaded(fileName = "new.jar", permissions = """["fs.write"]""")
            val originalIn = System.`in`
            val result =
                try {
                    System.setIn("n\n".byteInputStream())
                    upgrade(download)
                } finally {
                    System.setIn(originalIn)
                }

            result.statusCode shouldBe 0
            result.stdout shouldContain "Upgrade complete: 0 upgraded, 1 declined."
            files() shouldBe listOf("old.jar")
            old.has(content) shouldBe true
        }

        "staging and backup files live in the plugin directory and are never scanned" {
            installed("p.jar")
            val seen = mutableListOf<List<String>>()
            val targets = mutableListOf<File>()
            val installer =
                PluginInstaller(
                    copyJar = { source, target ->
                        targets += target
                        source.copyTo(target, overwrite = true)
                    },
                    moveJar = { source, target ->
                        seen += files()
                        move(source = source, target = target)
                    },
                )

            upgrade(download = downloaded("p.jar"), installer = installer).statusCode shouldBe 0

            targets.single().parentFile shouldBe pluginsDir
            targets.single().name.endsWith(".tmp") shouldBe true
            val duringCommit = seen.first()
            duringCommit.filter { it.endsWith(".jar") } shouldBe listOf("p.jar")
            duringCommit.count { it.endsWith(".tmp") } shouldBe 1
            duringCommit.count { it.endsWith(".bak") } shouldBe 1
            files() shouldBe listOf("p.jar")
        }

        fun upgradeAll(
            downloader: PluginDownloader,
            urls: Map<String, String>,
            jars: Map<String, File>,
        ) = PluginUpgradeCommand(
            serviceFactory = {
                UpdateCheckService(
                    indexProvider = {
                        PluginRegistryIndex(
                            plugins =
                                urls.map { (id, url) ->
                                    PluginRegistryEntry(
                                        id = id,
                                        category = "theme",
                                        name = id,
                                        version = "2.0.0",
                                        manifest = "plugins/$id/kuml-plugin.json",
                                        downloads = url,
                                        releases = listOf(releaseOf(jar = jars.getValue(id), version = "2.0.0", url = url)),
                                    )
                                },
                        )
                    },
                    installedProvider = ::installedFromManifests,
                    runtimeVersion = parseRuntimeVersion(),
                )
            },
            downloaderFactory = { downloader },
        ).test("--all --skip-signature-check")

        // The failing plugin must come first, otherwise the test does not show that --all goes on.
        fun String.shouldUpgradeFirstBeforeSecond() {
            (indexOf("Upgrading first:") in 0 until indexOf("Upgrading second:")) shouldBe true
        }

        "a registry URL with an invalid file name does not stop upgrade --all" {
            installed(fileName = "a.jar", id = "first")
            installed(fileName = "b.jar", id = "second")
            val jars =
                mapOf(
                    "first" to downloaded(fileName = "first-2.jar", id = "first"),
                    "second" to downloaded(fileName = "second-2.jar", id = "second"),
                )
            val contents =
                mapOf(
                    "/first/a%00b.jar" to jars.getValue("first").readBytes(),
                    "/second/second.jar" to jars.getValue("second").readBytes(),
                )
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/") { exchange ->
                val body = contents[exchange.requestURI.rawPath]
                if (body == null) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                } else {
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
            }
            server.start()
            val loopback =
                object : PluginDownloader(timeoutSeconds = 10) {
                    override fun urlProblem(
                        scheme: String,
                        host: String,
                        port: Int,
                    ): String? = if (scheme == "http" && host == "127.0.0.1") null else "not the test server"
                }
            try {
                val base = "http://127.0.0.1:${server.address.port}"

                val result =
                    upgradeAll(
                        downloader = loopback,
                        urls = mapOf("first" to "$base/first/a%00b.jar", "second" to "$base/second/second.jar"),
                        jars = jars,
                    )

                result.statusCode shouldBe 0
                result.stdout.shouldUpgradeFirstBeforeSecond()
                files() shouldBe listOf("first.jar", "second.jar")
                File(pluginsDir, "first.jar").has(contents.getValue("/first/a%00b.jar")) shouldBe true
                File(pluginsDir, "second.jar").has(contents.getValue("/second/second.jar")) shouldBe true
            } finally {
                server.stop(0)
            }
        }

        "an unexpected download exception fails only that plugin" {
            val first = installed(fileName = "a.jar", id = "first")
            installed(fileName = "b.jar", id = "second")
            val content = first.readBytes()
            val download = downloaded(fileName = "second.jar", id = "second")
            val newContent = download.readBytes()
            val downloader =
                object : PluginDownloader() {
                    override fun download(
                        url: String,
                        expectedSha256: String,
                        expectedSize: Long,
                    ): DownloadedPlugin {
                        if ("first" in url) throw InvalidPathException("x", "Nul character not allowed")
                        return DownloadedPlugin(jar = download.toPath(), sig = null)
                    }
                }
            var stdout = ""

            val (status, err) =
                captureErr {
                    val result =
                        upgradeAll(
                            downloader = downloader,
                            urls =
                                mapOf(
                                    "first" to "https://plugins.kuml.dev/first.jar",
                                    "second" to "https://plugins.kuml.dev/second.jar",
                                ),
                            jars = mapOf("first" to download, "second" to download),
                        )
                    stdout = result.stdout
                    result.statusCode
                }

            status shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            err shouldContain "Failed to upgrade first: Download failed"
            stdout shouldContain "1 upgraded, 1 failed"
            stdout.shouldUpgradeFirstBeforeSecond()
            first.has(content) shouldBe true
            files() shouldBe listOf("a.jar", "second.jar")
            File(pluginsDir, "second.jar").has(newContent) shouldBe true
        }

        "a manifest larger than 1 MiB is refused" {
            val source = File(root, "big.jar")
            ZipOutputStream(source.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(ByteArray(1024 * 1024 + 1) { ' '.code.toByte() })
                zip.closeEntry()
            }

            val result = install(source)

            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            result.stderr shouldContain "larger than 1 MiB"
            files() shouldBe emptyList()
        }
    })
