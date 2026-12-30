package dev.kuml.cli.plugin

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import com.sun.net.httpserver.HttpServer
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.exitCodeFor
import dev.kuml.plugin.loader.install.PluginInstallSource
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginSignatureState
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.PluginRelease
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.TrustedKeyring
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val ID = "dev.kuml.test.plugin"

/** `install <id>` and the registry side of `upgrade`, `check-updates` and `search`; no test uses the network. */
class PluginRegistryInstallCommandTest :
    StringSpec({
        lateinit var root: File
        lateinit var pluginsDir: File
        var runsBefore = 0

        beforeEach {
            PluginRegistry.clearForTest()
            root =
                java.nio.file.Files
                    .createTempDirectory("kuml-plugin-registry-")
                    .toFile()
            pluginsDir = File(root, "plugins").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(pluginsDir.toPath())
            runsBefore = canaryRuns()
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            PluginRegistry.clearForTest()
            root.deleteRecursively()
        }

        fun jar(
            version: String = "1.0.0",
            id: String = ID,
            permissions: String = "[]",
            dir: File = File(root, "dl-$id-$version-${System.nanoTime()}"),
            fileName: String = "p.jar",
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
                            """"extensions":[{"category":"theme","implementation":"dev.kuml.cli.plugin.CanaryPlugin",""" +
                            """"id":"e"}],"permissions":$permissions}"""
                    ).toByteArray(),
                )
                zip.closeEntry()
            }
            return file
        }

        fun entry(
            vararg releases: PluginRelease,
            id: String = ID,
            keys: List<PluginSigningKey> = emptyList(),
        ) = PluginRegistryEntry(
            id = id,
            category = "theme",
            name = "P",
            version = "9.9.9",
            manifest = "plugins/$id/kuml-plugin.json",
            downloads = "plugins/$id/releases/",
            signingKeys = keys,
            releases = releases.toList(),
        )

        /** Serves a copy of the file registered for the URL, without checking anything. */
        fun downloader(
            files: Map<String, File>,
            signature: String? = null,
        ) = object : PluginDownloader() {
            override fun download(
                url: String,
                expectedSha256: String,
                expectedSize: Long,
            ): DownloadedPlugin {
                val source = files[url] ?: throw PluginRegistryException(message = "HTTP 404")
                val copy = File(root, "tmp-${System.nanoTime()}").apply { mkdirs() }.resolve("p.jar")
                source.copyTo(copy)
                return DownloadedPlugin(jar = copy.toPath(), sig = signature)
            }
        }

        fun url(version: String) = "https://plugins.kuml.dev/p-$version.jar"

        fun install(
            entry: PluginRegistryEntry?,
            files: Map<String, File>,
            vararg args: String,
            signature: String? = null,
        ) = PluginInstallCommand(
            keyring = TrustedKeyring(File(root, "keys.json").toPath()),
            indexProvider = { PluginRegistryIndex(plugins = listOfNotNull(entry)) },
            downloaderFactory = { downloader(files = files, signature = signature) },
        ).test(args.toList())

        fun records() = PluginInstallStore(dir = pluginsDir.toPath()).records()

        fun nothingHappened() {
            pluginsDir.pluginFiles() shouldBe emptyList()
            canaryRuns() shouldBe runsBefore
        }

        fun sign(
            file: File,
            pair: KeyPair,
        ): String =
            Signature.getInstance("Ed25519").run {
                initSign(pair.private)
                update(MessageDigest.getInstance("SHA-256").digest(file.readBytes()))
                Base64.getEncoder().encodeToString(sign())
            }

        fun keyOf(pair: KeyPair) =
            PluginSigningKey(
                publicKey = Base64.getEncoder().encodeToString(pair.public.encoded),
                keyId = "registry-key",
                validFrom = "2020-01-01",
            )

        "install by id records the registry as source and shows the permissions first" {
            val file = jar(permissions = """["fs.read"]""")
            val release = releaseOf(jar = file, version = "1.0.0", url = "${url("1.0.0")}?token=qqzz")

            val result = install(entry(release), mapOf(release.url to file), ID, "--allow-unsigned")

            result.statusCode shouldBe 0
            (result.output.indexOf("Declared permissions") < result.output.indexOf("Installed:")) shouldBe true
            val record = records().single()
            record.source shouldBe PluginInstallSource.REGISTRY
            record.origin shouldBe url("1.0.0")
            record.sha256 shouldBe release.sha256
            File(pluginsDir, record.fileName).readBytes() shouldBe file.readBytes()
        }

        "the newest release is installed, or exactly the requested one" {
            val old = jar("1.9.0")
            val new = jar("1.10.0")
            val entry =
                entry(
                    releaseOf(jar = old, version = "1.9.0", url = url("1.9.0")),
                    releaseOf(jar = new, version = "1.10.0", url = url("1.10.0")),
                )
            val files = mapOf(url("1.9.0") to old, url("1.10.0") to new)

            install(entry, files, ID, "--allow-unsigned").statusCode shouldBe 0
            records().single().version shouldBe "1.10.0"

            val again = install(entry, files, ID, "--allow-unsigned")
            again.statusCode shouldBe 1
            again.stderr shouldContain "kuml plugin upgrade $ID"

            install(entry, files, "$ID@1.9.0", "--allow-unsigned", "--force").statusCode shouldBe 0
            records().single().version shouldBe "1.9.0"
        }

        "exit codes: unreachable, unknown id, no release, unknown version, incompatible, failed download" {
            val file = jar()
            val release = releaseOf(jar = file, version = "1.0.0", url = url("1.0.0"))

            PluginInstallCommand(indexProvider = { throw PluginRegistryException(message = "offline") })
                .test(listOf(ID))
                .statusCode shouldBe ExitCodes.ONLINE_ERROR
            install(null, emptyMap(), ID).statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
            install(entry(), emptyMap(), ID).let {
                it.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
                it.stderr shouldContain "has no installable release"
            }
            install(entry(release), emptyMap(), "$ID@2.0.0").let {
                it.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
                it.stderr shouldContain "Available: 1.0.0"
            }
            install(entry(release.copy(kumlVersionRange = ">=999.0.0")), emptyMap(), ID).statusCode shouldBe
                ExitCodes.PLUGIN_VERSION_INCOMPATIBLE
            install(entry(release), emptyMap(), ID).statusCode shouldBe ExitCodes.PLUGIN_DOWNLOAD_FAILED
            nothingHappened()
        }

        "a JAR that is not what the index says is refused" {
            val file = jar(permissions = """["fs.read"]""")
            val good = releaseOf(jar = file, version = "1.0.0", url = url("1.0.0"))
            val wrong =
                mapOf(
                    "version" to good.copy(version = "1.0.1"),
                    "plugin API" to good.copy(pluginApiVersion = "0.9"),
                    "permissions" to good.copy(permissions = emptyList()),
                    "permissions " to good.copy(permissions = listOf("fs.read", "fs.write")),
                )
            wrong.forEach { (what, release) ->
                withClue(what) {
                    // An API version this kUML does not accept is refused before the download.
                    val expected =
                        if (what == "plugin API") ExitCodes.PLUGIN_VERSION_INCOMPATIBLE else ExitCodes.PLUGIN_DOWNLOAD_FAILED
                    install(entry(release), mapOf(release.url to file), ID, "--allow-unsigned").statusCode shouldBe expected
                    nothingHappened()
                }
            }
            val other = jar(id = "dev.kuml.test.other")
            install(
                entry(releaseOf(jar = other, version = "1.0.0", url = url("1.0.0"))),
                mapOf(url("1.0.0") to other),
                ID,
                "--allow-unsigned",
            ).let {
                it.statusCode shouldBe ExitCodes.PLUGIN_DOWNLOAD_FAILED
                it.stderr shouldContain "plugin id"
            }
            nothingHappened()
        }

        "the hash is checked before the JAR is opened" {
            val file = File(root, "broken.jar").apply { writeText("not a zip") }
            val release = releaseOf(jar = file, version = "1.0.0", url = url("1.0.0")).copy(sha256 = "0".repeat(64))

            val result = install(entry(release), mapOf(release.url to file), ID, "--allow-unsigned")

            result.statusCode shouldBe ExitCodes.PLUGIN_DOWNLOAD_FAILED
            result.stderr shouldContain "SHA-256"
            result.stderr shouldNotContain "manifest"
            nothingHappened()
        }

        "signatures: missing, invalid, and valid with the key of the registry entry" {
            val file = jar()
            val release = releaseOf(jar = file, version = "1.0.0", url = url("1.0.0"))
            val files = mapOf(release.url to file)
            val generator = KeyPairGenerator.getInstance("Ed25519")
            val pair = generator.generateKeyPair()
            val entry = entry(release, keys = listOf(keyOf(pair)))

            install(entry, files, ID).statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
            install(entry, files, ID, "--allow-unsigned", signature = sign(file, generator.generateKeyPair()))
                .statusCode shouldBe ExitCodes.PLUGIN_SIGNATURE_INVALID
            nothingHappened()

            install(entry, files, ID, signature = sign(file, pair)).statusCode shouldBe 0
            records().single().signature shouldBe PluginSignatureState.VERIFIED
        }

        "the argument is classified by its text" {
            installSourceOf("./x.jar").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("x.jar").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("/tmp/plugin").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("dir\\plugin").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("Not_An_Id").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("$ID@latest").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("$ID@").shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf("a".repeat(5000)).shouldBeInstanceOf<InstallSource.JarFile>()
            installSourceOf(ID) shouldBe InstallSource.Registry(id = ID, version = null)
            installSourceOf("$ID@1.2.3") shouldBe InstallSource.Registry(id = ID, version = "1.2.3")
        }

        "an id that is also a file name is never resolved silently" {
            val name = "kuml-test-ambiguous.${System.nanoTime().toString().let { "n$it" }}"
            val file = File(name).apply { writeText("x") }
            try {
                val result = install(entry(id = name), emptyMap(), name)

                result.statusCode shouldBe ExitCodes.USAGE
                result.stderr shouldContain "./$name"
            } finally {
                file.delete()
            }
        }

        "a missing file or a directory still exits with the I/O error code" {
            listOf(File(root, "missing.jar").absolutePath, root.absolutePath).forEach { path ->
                withClue(path) {
                    val error = runCatching { PluginInstallCommand().parse(listOf(path)) }.exceptionOrNull()
                    val clikt = error.shouldBeInstanceOf<CliktError>()
                    exitCodeFor(clikt) shouldBe ExitCodes.IO_ERROR
                    clikt.message.orEmpty() shouldContain "<id>[@version]"
                }
            }
        }

        fun service(vararg entries: PluginRegistryEntry) =
            UpdateCheckService(
                indexProvider = { PluginRegistryIndex(plugins = entries.toList()) },
                installedProvider = ::installedFromManifests,
                runtimeVersion = parseRuntimeVersion(),
            )

        fun installed(
            id: String = ID,
            version: String = "1.0.0",
        ): File {
            val file = jar(version = version, id = id, dir = pluginsDir, fileName = "$id.jar")
            adoptAll(pluginsDir)
            return file
        }

        fun upgrade(
            entries: List<PluginRegistryEntry>,
            files: Map<String, File>,
            vararg args: String,
            signature: String? = null,
        ): Pair<Int, String> {
            val captured = ByteArrayOutputStream()
            val original = System.err
            val command =
                PluginUpgradeCommand(
                    serviceFactory = { service(*entries.toTypedArray()) },
                    downloaderFactory = { downloader(files = files, signature = signature) },
                )
            val result =
                try {
                    System.setErr(PrintStream(captured, true, "UTF-8"))
                    command.test(args.toList())
                } finally {
                    System.setErr(original)
                }
            return result.statusCode to (result.output + captured.toString("UTF-8"))
        }

        "a failing or declined upgrade keeps the old JAR and its record" {
            val old = installed()
            val content = old.readBytes()
            val oldRecords = records()
            val new = jar("2.0.0", permissions = """["fs.write"]""")
            val good = releaseOf(jar = new, version = "2.0.0", url = url("2.0.0"))
            val files = mapOf(good.url to new)
            val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

            fun unchanged() {
                old.readBytes() shouldBe content
                records() shouldBe oldRecords
                pluginsDir.pluginFiles() shouldBe listOf("$ID.jar")
                canaryRuns() shouldBe runsBefore
            }

            listOf(good.copy(sha256 = "0".repeat(64)), good.copy(permissions = emptyList())).forEach { release ->
                upgrade(listOf(entry(release)), files, ID, "--yes", "--allow-unsigned").first shouldBe
                    ExitCodes.PLUGIN_UPGRADE_FAILED
                unchanged()
            }
            upgrade(listOf(entry(good, keys = listOf(keyOf(pair)))), files, ID, "--yes", signature = "AAAA").first shouldBe
                ExitCodes.PLUGIN_UPGRADE_FAILED
            unchanged()
            val input = System.`in`
            try {
                System.setIn("n\n".byteInputStream())
                upgrade(listOf(entry(good)), files, ID, "--allow-unsigned").let { (status, text) ->
                    status shouldBe 0
                    text shouldContain "aborted"
                }
            } finally {
                System.setIn(input)
            }
            unchanged()
        }

        "upgrade never downgrades, also not with --force, and reports why there is nothing" {
            installed(version = "3.0.0")
            val older = releaseOf(jar = null, version = "2.0.0", url = url("2.0.0"))

            upgrade(listOf(entry(older)), emptyMap(), ID, "--force").first shouldBe 0
            upgrade(listOf(entry()), emptyMap(), ID).first shouldBe ExitCodes.PLUGIN_NOT_FOUND
            upgrade(listOf(entry(older.copy(pluginApiVersion = "99.0"))), emptyMap(), ID).first shouldBe
                ExitCodes.PLUGIN_VERSION_INCOMPATIBLE
            upgrade(listOf(entry()), emptyMap(), "--all").let { (status, text) ->
                status shouldBe 0
                text shouldContain "No updates available."
            }
        }

        "upgrade --all goes on after a failure" {
            installed(id = "a.first")
            installed(id = "b.second")
            val second = jar("2.0.0", id = "b.second")
            val first = releaseOf(jar = null, version = "2.0.0", url = url("missing"))
            val release = releaseOf(jar = second, version = "2.0.0", url = url("2.0.0"))

            val (status, _) =
                upgrade(
                    listOf(entry(first, id = "a.first"), entry(release, id = "b.second")),
                    mapOf(release.url to second),
                    "--all",
                    "--allow-unsigned",
                )

            status shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            records().associate { it.id to it.version } shouldBe mapOf("a.first" to "1.0.0", "b.second" to "2.0.0")
        }

        "check-updates tells apart no release and no compatible release" {
            installed(id = "a.none")
            installed(id = "b.incompatible")
            val command =
                PluginCheckUpdatesCommand(
                    serviceFactory = {
                        service(
                            entry(id = "a.none"),
                            entry(releaseOf(jar = null, version = "2.0.0").copy(pluginApiVersion = "99.0"), id = "b.incompatible"),
                        )
                    },
                )

            val json = command.test("--json")
            json.statusCode shouldBe 0
            json.output shouldContain "\"status\":\"no-release\""
            json.output shouldContain "\"status\":\"no-compatible-release\""
            json.output shouldContain "\"latest\":null"

            val table = PluginCheckUpdatesCommand(serviceFactory = { service(entry(id = "a.none")) }).test("")
            table.output shouldContain "no release in the registry"
            table.output shouldContain "No updates available."
            table.output shouldNotContain "All plugins are up-to-date."
        }

        "search says what can be installed" {
            val index =
                PluginRegistryIndex(
                    plugins =
                        listOf(
                            entry(releaseOf(jar = null, version = "1.1.0"), id = "a.yes"),
                            entry(id = "b.none"),
                            entry(releaseOf(jar = null, version = "1.0.0").copy(pluginApiVersion = "99.0"), id = "c.incompatible"),
                        ),
                )
            val body = Json.encodeToString(PluginRegistryIndex.serializer(), index).toByteArray()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/plugins/index.json") { exchange ->
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            server.start()
            try {
                val client = LoopbackRegistryClient(server.address.port)
                val output = PluginSearchCommand(client = client).test("").output

                output shouldContain "Install:   v1.1.0"
                output shouldContain "not installable (no release)"
                output shouldContain "not installable (no compatible release)"
            } finally {
                server.stop(0)
            }
        }

        "an installed plugin is refused before the index or the JAR is fetched" {
            val file = jar()
            val release = releaseOf(jar = file, version = "1.0.0", url = url("1.0.0"))
            install(entry(release), mapOf(release.url to file), ID, "--allow-unsigned").statusCode shouldBe 0
            var fetched = 0
            var downloaders = 0
            val command = {
                PluginInstallCommand(
                    indexProvider = {
                        fetched++
                        PluginRegistryIndex(plugins = listOf(entry(release)))
                    },
                    downloaderFactory = {
                        downloaders++
                        downloader(files = mapOf(release.url to file))
                    },
                )
            }

            val refused = command().test(listOf(ID, "--allow-unsigned"))

            refused.statusCode shouldBe 1
            refused.stderr shouldContain "already installed"
            refused.stderr shouldContain "kuml plugin upgrade $ID"
            fetched shouldBe 0
            downloaders shouldBe 0

            command().test(listOf(ID, "--allow-unsigned", "--force")).statusCode shouldBe 0
            fetched shouldBe 1
            downloaders shouldBe 1
        }

        "registry warnings go to stderr, the JSON of check-updates stays as it is" {
            val warning = "Registry entry 1 ('x') was skipped: " + 0x1b.toChar() + "[2J"
            val command =
                PluginCheckUpdatesCommand(
                    serviceFactory = {
                        UpdateCheckService(
                            indexProvider = { PluginRegistryIndex(warnings = listOf(warning)) },
                            installedProvider = { emptyList() },
                            runtimeVersion = parseRuntimeVersion(),
                        )
                    },
                )

            val result = command.test("--json")

            result.statusCode shouldBe 0
            result.stderr shouldContain "Warning: Registry entry 1 ('x') was skipped: ?[2J"
            result.stdout.trim() shouldBe """{"registryReachable":true,"updateCount":0,"plugins":[]}"""
        }

        "with the real downloader: install end to end, a failure never shows the query" {
            val file = jar()
            val bytes = file.readBytes()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/") { exchange ->
                if (exchange.requestURI.path == "/p.jar") {
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                } else {
                    exchange.sendResponseHeaders(if (exchange.requestURI.path == "/gone.jar") 500 else 404, -1)
                    exchange.close()
                }
            }
            server.start()
            val local =
                object : PluginDownloader() {
                    override fun urlProblem(
                        scheme: String,
                        host: String,
                        port: Int,
                    ): String? = null

                    override fun resolve(host: String) = listOf(InetAddress.getByName("127.0.0.1"))

                    override fun isAddressAllowed(address: InetAddress) = true
                }
            try {
                fun command(path: String) =
                    PluginInstallCommand(
                        indexProvider = {
                            val url = "http://plugins.kuml.test:${server.address.port}$path?token=qqzz"
                            PluginRegistryIndex(plugins = listOf(entry(releaseOf(jar = file, version = "1.0.0", url = url))))
                        },
                        downloaderFactory = { local },
                    ).test(listOf(ID, "--allow-unsigned"))

                command("/gone.jar").let {
                    it.statusCode shouldBe ExitCodes.PLUGIN_DOWNLOAD_FAILED
                    (it.output + it.stderr) shouldNotContain "qqzz"
                }
                command("/p.jar").statusCode shouldBe 0
                records().single().origin shouldNotContain "qqzz"
            } finally {
                server.stop(0)
            }
        }
    })
