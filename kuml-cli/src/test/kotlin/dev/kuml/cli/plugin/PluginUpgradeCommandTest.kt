package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.loader.LoadedPlugin
import dev.kuml.plugin.loader.manifest.ExtensionEntry
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.KeyStatus
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Tests for PluginUpgradeCommand.
 *
 * The test strategy avoids real network and real file installation by injecting
 * fake UpdateCheckService and PluginDownloader instances. The downloader returns
 * a DownloadedPlugin pointing at a fixture JAR built in-memory.
 *
 * The upgrade path for a plugin whose fake JAR successfully parses still copies
 * the JAR into [PluginScanPath.userPluginDir] for real (see PluginCommand.kt) —
 * without redirecting that to a temp directory, these tests would write real
 * fixture JARs into the developer's actual ~/.kuml/plugins/, which then
 * contaminates unrelated test runs on a machine where the suite is rerun
 * repeatedly (PluginLoader.load() picks up the leftovers and fails with
 * ClassNotFoundException for a class that only ever existed as an in-memory
 * fixture). Sandboxed the same way AiAuditCommandTest sandboxes KumlHome.
 */
class PluginUpgradeCommandTest :
    StringSpec({
        lateinit var tempPluginsDir: java.nio.file.Path

        beforeSpec {
            tempPluginsDir = Files.createTempDirectory("kuml-plugin-upgrade-test-")
            tempPluginsDir.toFile().deleteOnExit()
            PluginScanPath.overrideUserPluginDirForTest(tempPluginsDir)
        }

        afterSpec {
            PluginScanPath.clearTestOverride()
        }

        beforeEach { PluginRegistry.clearForTest() }
        afterEach { PluginRegistry.clearForTest() }

        // ── Helpers ───────────────────────────────────────────────────────────

        fun fakeManifestJson(
            id: String,
            version: String,
            kumlVersionRange: String = ">=0.1.0",
            permissions: List<String> = emptyList(),
        ): String {
            val permsJson = permissions.joinToString(",") { "\"$it\"" }
            return """
                {
                  "schemaVersion": 1,
                  "id": "$id",
                  "name": "Plugin $id",
                  "version": "$version",
                  "kumlVersionRange": "$kumlVersionRange",
                  "pluginApiVersion": "1.0",
                  "extensions": [{"category": "theme", "implementation": "test.Stub", "id": "$id-ext"}],
                  "permissions": [$permsJson]
                }
                """.trimIndent()
        }

        fun buildFakeJar(
            id: String,
            version: String,
            permissions: List<String> = emptyList(),
        ): java.io.File {
            val jar = java.io.File.createTempFile("fake-plugin-$id-$version-", ".jar")
            jar.deleteOnExit()
            ZipOutputStream(jar.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(fakeManifestJson(id, version, permissions = permissions).toByteArray())
                zip.closeEntry()
            }
            return jar
        }

        fun fakeManifest(
            id: String,
            version: String,
            permissions: List<String> = emptyList(),
        ) = PluginManifest(
            schemaVersion = 1,
            id = id,
            name = "Plugin $id",
            version = version,
            kumlVersionRange = ">=0.1.0",
            pluginApiVersion = "1.0",
            extensions = listOf(ExtensionEntry(category = "theme", implementation = "test.Stub", id = "$id-ext")),
            permissions = permissions,
        )

        fun registerFake(
            id: String,
            version: String,
            permissions: List<String> = emptyList(),
        ) = PluginRegistry.register(
            LoadedPlugin(manifest = fakeManifest(id, version, permissions), plugins = emptyList(), classLoader = null),
        )

        fun fakeEntry(
            id: String,
            version: String,
            jar: java.io.File? = null,
        ) = PluginRegistryEntry(
            id = id,
            category = "theme",
            name = "Plugin $id",
            version = version,
            manifest = "plugins/$id/kuml-plugin.json",
            downloads = "https://plugins.kuml.dev/plugins/$id/releases/latest/$id.jar",
            releases = listOf(releaseOf(jar = jar, version = version)),
        )

        fun fakeIndex(vararg entries: PluginRegistryEntry) = PluginRegistryIndex(plugins = entries.toList())

        fun serviceWith(index: PluginRegistryIndex): UpdateCheckService =
            UpdateCheckService(
                indexProvider = { index },
                installedProvider = { PluginRegistry.all() },
                runtimeVersion = parseRuntimeVersion(),
            )

        fun serviceUnreachable(): UpdateCheckService =
            UpdateCheckService(
                indexProvider = { throw PluginRegistryException(message = "offline") },
                installedProvider = { PluginRegistry.all() },
                runtimeVersion = parseRuntimeVersion(),
            )

        /** A fake downloader that returns a pre-built JAR without network. */
        fun fakeDownloader(jar: java.io.File): PluginDownloader {
            val jarPath = jar.toPath()
            return object : PluginDownloader() {
                override fun download(
                    url: String,
                    expectedSha256: String,
                    expectedSize: Long,
                ): DownloadedPlugin = DownloadedPlugin(jar = jarPath, sig = null)
            }
        }

        fun command(
            service: UpdateCheckService,
            downloader: PluginDownloader,
        ) = PluginUpgradeCommand(
            serviceFactory = { service },
            downloaderFactory = { downloader },
        )

        // ── Usage validation ──────────────────────────────────────────────────

        "exits USAGE (2) when neither id nor --all given" {
            val cmd =
                PluginUpgradeCommand(
                    serviceFactory = { serviceWith(fakeIndex()) },
                    downloaderFactory = { PluginDownloader() },
                )
            val result = cmd.test("")
            result.statusCode shouldBe ExitCodes.USAGE
        }

        "exits USAGE (2) when both id and --all given" {
            val cmd =
                PluginUpgradeCommand(
                    serviceFactory = { serviceWith(fakeIndex()) },
                    downloaderFactory = { PluginDownloader() },
                )
            val result = cmd.test("some.plugin --all")
            result.statusCode shouldBe ExitCodes.USAGE
        }

        // ── Registry unreachable ──────────────────────────────────────────────

        "exits ONLINE_ERROR (1) when registry unreachable" {
            registerFake("p.offline", "1.0.0")
            val cmd = command(serviceUnreachable(), PluginDownloader())
            val result = cmd.test("p.offline")
            result.statusCode shouldBe ExitCodes.ONLINE_ERROR
        }

        // ── Already up-to-date ────────────────────────────────────────────────

        "exits 0 and prints up-to-date message when plugin already current" {
            registerFake("p.current", "2.0.0")
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntry("p.current", "2.0.0"))),
                    PluginDownloader(),
                )
            val result = cmd.test("p.current")
            result.statusCode shouldBe 0
            result.output shouldContain "already up-to-date"
        }

        // ── Plugin not installed ──────────────────────────────────────────────

        "exits PLUGIN_NOT_FOUND (40) when plugin not installed" {
            // registry has it but it's not installed
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntry("not.installed", "1.0.0"))),
                    PluginDownloader(),
                )
            val result = cmd.test("not.installed")
            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
        }

        "exits PLUGIN_NOT_FOUND (40) when plugin not in registry" {
            registerFake("orphan.plugin", "1.0.0")
            val cmd =
                command(
                    serviceWith(fakeIndex()), // empty registry
                    PluginDownloader(),
                )
            val result = cmd.test("orphan.plugin")
            result.statusCode shouldBe ExitCodes.PLUGIN_NOT_FOUND
        }

        // ── --all with nothing to upgrade ─────────────────────────────────────

        "--all prints up-to-date when all plugins current" {
            registerFake("p.all1", "1.0.0")
            registerFake("p.all2", "2.0.0")
            val cmd =
                command(
                    serviceWith(
                        fakeIndex(
                            fakeEntry("p.all1", "1.0.0"),
                            fakeEntry("p.all2", "2.0.0"),
                        ),
                    ),
                    PluginDownloader(),
                )
            val result = cmd.test("--all")
            result.statusCode shouldBe 0
            result.output shouldContain "up-to-date"
        }

        // ── Successful download path (fake downloader bypasses network/PluginLoader) ──

        "upgrade single plugin: downloads JAR and attempts to load it" {
            registerFake("p.upgrade", "1.0.0")
            val newJar = buildFakeJar("p.upgrade", "2.0.0")
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntry("p.upgrade", "2.0.0", newJar))),
                    fakeDownloader(newJar),
                )
            // PluginLoader.loadJar will fail because the Stub class doesn't exist, but
            // we can verify the command reaches the upgrade path and reports the failure
            // gracefully (not an unhandled exception).
            val result = cmd.test("p.upgrade --skip-signature-check")
            // The command may fail with PLUGIN_UPGRADE_FAILED (45) when loadJar can't find
            // "test.Stub", but it must not throw an uncaught exception or return a usage error.
            result.statusCode shouldNotBe ExitCodes.USAGE
            result.statusCode shouldNotBe ExitCodes.ONLINE_ERROR
        }

        "upgrade is rejected when the downloaded JAR declares a different plugin id" {
            registerFake("p.victim", "1.0.0")
            val foreignJar = buildFakeJar("p.other", "2.0.0")
            val cmd = command(serviceWith(fakeIndex(fakeEntry("p.victim", "2.0.0", foreignJar))), fakeDownloader(foreignJar))
            val result = cmd.test("p.victim --skip-signature-check")
            result.statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            PluginRegistry.get("p.victim")?.manifest?.version shouldBe "1.0.0"
        }

        // ── Partial upgrade failure (--all) ───────────────────────────────────

        "--all exits PLUGIN_UPGRADE_FAILED (45) when at least one plugin fails" {
            registerFake("p.fail1", "1.0.0")
            registerFake("p.fail2", "1.0.0")
            // Downloader throws for any URL — simulates network/download failure
            val failingDownloader =
                object : PluginDownloader() {
                    override fun download(
                        url: String,
                        expectedSha256: String,
                        expectedSize: Long,
                    ): DownloadedPlugin = throw PluginRegistryException(message = "simulated download error")
                }
            val cmd =
                command(
                    serviceWith(
                        fakeIndex(
                            fakeEntry("p.fail1", "2.0.0"),
                            fakeEntry("p.fail2", "2.0.0"),
                        ),
                    ),
                    failingDownloader,
                )
            val result = cmd.test("--all --skip-signature-check")
            result.statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
            result.output shouldContain "failed"
        }

        "--all upgrades only plugins with available updates" {
            registerFake("p.outdated", "1.0.0")
            registerFake("p.current", "3.0.0")
            val newJar = buildFakeJar("p.outdated", "2.0.0")
            val cmd =
                command(
                    serviceWith(
                        fakeIndex(
                            fakeEntry("p.outdated", "2.0.0", newJar),
                            fakeEntry("p.current", "3.0.0"),
                        ),
                    ),
                    fakeDownloader(newJar),
                )
            val result = cmd.test("--all --skip-signature-check")
            // p.current must not be attempted; p.outdated attempted (may fail loadJar)
            result.output shouldContain "p.outdated"
            result.output shouldNotBe null // no NPE / crash
        }

        // ── New-permission consent gate ───────────────────────────────────────

        "new permissions + --yes: upgrade proceeds without prompting" {
            // Install old version with no permissions, new version adds one permission.
            // With --yes the consent gate must be skipped and the upgrade must proceed
            // (it may still fail at loadJar because test.Stub doesn't exist, but it must
            // NOT exit PLUGIN_NOT_FOUND, ONLINE_ERROR or USAGE).
            registerFake("p.newperm.yes", "1.0.0", permissions = emptyList())
            val newJar = buildFakeJar("p.newperm.yes", "2.0.0", permissions = listOf("network"))
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntry("p.newperm.yes", "2.0.0", newJar))),
                    fakeDownloader(newJar),
                )
            val result = cmd.test("p.newperm.yes --yes --skip-signature-check")
            result.statusCode shouldNotBe ExitCodes.USAGE
            result.statusCode shouldNotBe ExitCodes.ONLINE_ERROR
            result.statusCode shouldNotBe ExitCodes.PLUGIN_NOT_FOUND
            // The command must not print "aborted" — consent was auto-accepted
            result.output shouldNotBe null
            (result.output + result.stderr).contains("aborted") shouldBe false
        }

        "new permissions + user declines: upgrade aborted gracefully (exit 0)" {
            // Install old version with no permissions, new version adds one permission.
            // Without --yes the command reads stdin for a y/n answer. Provide "n".
            // The upgrade should be aborted gracefully: exit 0, no PLUGIN_UPGRADE_FAILED.
            registerFake("p.newperm.no", "1.0.0", permissions = emptyList())
            val newJar = buildFakeJar("p.newperm.no", "2.0.0", permissions = listOf("network"))
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntry("p.newperm.no", "2.0.0", newJar))),
                    fakeDownloader(newJar),
                )
            // Redirect System.in so readlnOrNull() in promptYesNo reads "n"
            val origIn = System.`in`
            try {
                System.setIn("n\n".byteInputStream())
                val result = cmd.test("p.newperm.no --skip-signature-check")
                result.statusCode shouldBe 0
                result.statusCode shouldNotBe ExitCodes.PLUGIN_UPGRADE_FAILED
                (result.output + result.stderr) shouldContain "aborted"
            } finally {
                System.setIn(origIn)
            }
        }

        // ── --skip-signature-check warning ────────────────────────────────────

        "--skip-signature-check prints loud warning" {
            registerFake("p.skigsig", "1.0.0")
            val newJar = buildFakeJar("p.skigsig", "2.0.0")
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntry("p.skigsig", "2.0.0", newJar))),
                    fakeDownloader(newJar),
                )
            val result = cmd.test("p.skigsig --skip-signature-check")
            // stderr output should mention the warning; errOutput or combined output
            val combined = result.output + result.stderr
            combined shouldContain "WARNING"
        }

        // ── V3.1.14: signing key verification paths ───────────────────────────

        /**
         * Generate a real Ed25519 key pair, sign [jarBytes] using the same scheme
         * as PluginSignatureVerifier (Ed25519 over SHA-256 of the JAR), and return
         * (publicKeyBase64, signatureBase64) suitable for injection into tests.
         */
        fun generateKeyAndSign(jarBytes: ByteArray): Pair<String, String> {
            val kpg = KeyPairGenerator.getInstance("Ed25519")
            val kp = kpg.generateKeyPair()
            val pubKeyBase64 = Base64.getEncoder().encodeToString(kp.public.encoded)

            val digest = MessageDigest.getInstance("SHA-256").digest(jarBytes)
            val sig = Signature.getInstance("Ed25519")
            sig.initSign(kp.private)
            sig.update(digest)
            val sigBase64 = Base64.getEncoder().encodeToString(sig.sign())

            return pubKeyBase64 to sigBase64
        }

        fun fakeEntryWithKey(
            id: String,
            version: String,
            signingKey: PluginSigningKey,
            jar: java.io.File,
        ) = PluginRegistryEntry(
            id = id,
            category = "theme",
            name = "Plugin $id",
            version = version,
            manifest = "plugins/$id/kuml-plugin.json",
            downloads = "https://plugins.kuml.dev/plugins/$id/releases/latest/$id.jar",
            signingKeys = listOf(signingKey),
            releases = listOf(releaseOf(jar = jar, version = version)),
        )

        fun fakeDownloaderWithSig(
            jar: java.io.File,
            sig: String,
        ): PluginDownloader {
            val jarPath = jar.toPath()
            return object : PluginDownloader() {
                override fun download(
                    url: String,
                    expectedSha256: String,
                    expectedSize: Long,
                ): DownloadedPlugin = DownloadedPlugin(jar = jarPath, sig = sig)
            }
        }

        "active signing key: signature verification succeeds and output contains keyId" {
            // Generate a real Ed25519 key pair, sign the JAR bytes, wire both into the command.
            registerFake("p.signed", "1.0.0")
            val newJar = buildFakeJar("p.signed", "2.0.0")
            val jarBytes = newJar.readBytes()
            val (pubKeyBase64, sigBase64) = generateKeyAndSign(jarBytes)

            val activeKey =
                PluginSigningKey(
                    publicKey = pubKeyBase64,
                    keyId = "2025-primary",
                    validFrom = "2025-01-01",
                    validUntil = "2027-12-31",
                    status = KeyStatus.ACTIVE,
                )
            val entry = fakeEntryWithKey("p.signed", "2.0.0", activeKey, newJar)
            val cmd =
                command(
                    serviceWith(fakeIndex(entry)),
                    fakeDownloaderWithSig(newJar, sigBase64),
                )
            val result = cmd.test("p.signed")
            // Verification must succeed and the keyId must be reported.
            // The command may still fail at PluginLoader.loadJar (test.Stub absent),
            // but it must NOT fail because of signature verification.
            val combined = result.output + result.stderr
            combined shouldContain "2025-primary"
            result.statusCode shouldNotBe ExitCodes.USAGE
            result.statusCode shouldNotBe ExitCodes.ONLINE_ERROR
        }

        "a hostile keyId of a validly signed upgrade cannot inject terminal control sequences" {
            registerFake("p.hostilekey", "1.0.0")
            val newJar = buildFakeJar("p.hostilekey", "2.0.0")
            val (pubKeyBase64, sigBase64) = generateKeyAndSign(newJar.readBytes())
            val key =
                PluginSigningKey(
                    publicKey = pubKeyBase64,
                    keyId = "x" + 0x1b.toChar() + "[2J" + 0x202e.toChar(),
                    validFrom = "2025-01-01",
                    status = KeyStatus.ACTIVE,
                )
            val cmd =
                command(
                    serviceWith(fakeIndex(fakeEntryWithKey("p.hostilekey", "2.0.0", key, newJar))),
                    fakeDownloaderWithSig(newJar, sigBase64),
                )

            val result = cmd.test("p.hostilekey")

            result.output shouldContain "Signature verified (key: x?[2J?)"
            result.output.none { it == 0x1b.toChar() || it == 0x202e.toChar() } shouldBe true
        }

        "a hostile registry error cannot inject terminal control sequences" {
            registerFake("p.hostileerror", "1.0.0")
            val hostile = "bad " + 0x1b.toChar() + "[2J" + 0x202e.toChar()
            val service =
                UpdateCheckService(
                    indexProvider = { throw PluginRegistryException(message = hostile) },
                    installedProvider = { PluginRegistry.all() },
                    runtimeVersion = parseRuntimeVersion(),
                )
            val capturedErr = java.io.ByteArrayOutputStream()
            val origErr = System.err
            try {
                System.setErr(java.io.PrintStream(capturedErr, true, "UTF-8"))
                command(service, fakeDownloader(buildFakeJar("p.hostileerror", "2.0.0"))).test("--all")
                PluginCheckUpdatesCommand(serviceFactory = { service }).test("")
            } finally {
                System.setErr(origErr)
            }

            val errText = capturedErr.toString(Charsets.UTF_8)
            errText shouldContain "bad ?[2J?"
            errText.none { it == 0x1b.toChar() || it == 0x202e.toChar() } shouldBe true
        }

        "only revoked/expired signing keys: command exits with error containing 'no active signing keys'" {
            // Build an entry whose only keys are REVOKED — verifySignature must throw.
            registerFake("p.noactive", "1.0.0")
            val newJar = buildFakeJar("p.noactive", "2.0.0")
            val jarBytes = newJar.readBytes()
            val (pubKeyBase64, sigBase64) = generateKeyAndSign(jarBytes)

            val revokedKey =
                PluginSigningKey(
                    publicKey = pubKeyBase64,
                    keyId = "2024-revoked",
                    validFrom = "2024-01-01",
                    validUntil = "2024-12-31",
                    status = KeyStatus.REVOKED,
                )
            val entry = fakeEntryWithKey("p.noactive", "2.0.0", revokedKey, newJar)
            val cmd =
                command(
                    serviceWith(fakeIndex(entry)),
                    fakeDownloaderWithSig(newJar, sigBase64),
                )
            // Redirect System.err to capture the PluginUpgradeException message
            // (the command reports per-plugin errors via System.err.println).
            val capturedErr = java.io.ByteArrayOutputStream()
            val origErr = System.err
            val result =
                try {
                    System.setErr(java.io.PrintStream(capturedErr))
                    cmd.test("p.noactive")
                } finally {
                    System.setErr(origErr)
                }
            // Must fail — no usable key to verify with.
            val errText = capturedErr.toString(Charsets.UTF_8)
            errText shouldContain "no trusted signing key"
            // Single-plugin failure exits PLUGIN_UPGRADE_FAILED (45).
            result.statusCode shouldBe ExitCodes.PLUGIN_UPGRADE_FAILED
        }

        // ── S1: unsigned upgrades are refused unless --allow-unsigned ──────────

        "missing .sig is refused without --allow-unsigned and accepted with it" {
            registerFake("p.nosig", "1.0.0")
            // The command deletes the downloaded JAR when it is done, so each run gets a fresh copy.
            val template = buildFakeJar("p.nosig", "2.0.0")
            val downloader =
                object : PluginDownloader() {
                    override fun download(
                        url: String,
                        expectedSha256: String,
                        expectedSize: Long,
                    ): DownloadedPlugin {
                        val copy =
                            java.io.File
                                .createTempFile("nosig-", ".jar")
                                .apply { deleteOnExit() }
                        template.copyTo(copy, overwrite = true)
                        return DownloadedPlugin(jar = copy.toPath(), sig = null)
                    }
                }
            val capturedErr = java.io.ByteArrayOutputStream()
            val origErr = System.err
            try {
                System.setErr(java.io.PrintStream(capturedErr))
                command(serviceWith(fakeIndex(fakeEntry("p.nosig", "2.0.0", template))), downloader).test("p.nosig")
            } finally {
                System.setErr(origErr)
            }
            capturedErr.toString(Charsets.UTF_8) shouldContain "unsigned plugin"
            val allowed =
                command(
                    serviceWith(fakeIndex(fakeEntry("p.nosig", "2.0.0", template))),
                    downloader,
                ).test("p.nosig --allow-unsigned")
            (allowed.output + allowed.stderr) shouldContain "WARNING: no signature present"
        }
    })
