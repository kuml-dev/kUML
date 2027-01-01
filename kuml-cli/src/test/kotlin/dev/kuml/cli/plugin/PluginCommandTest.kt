package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import com.sun.net.httpserver.HttpServer
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginSignatureState
import dev.kuml.plugin.loader.manifest.ExtensionEntry
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.registry.PluginAssessor
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginCommandTest :
    StringSpec({
        // PluginInstallCommand/PluginRemoveCommand read/write PluginScanPath.userPluginDir
        // for real (see PluginCommand.kt) — redirect it to a temp dir so these tests never
        // touch the developer's actual ~/.kuml/plugins/. Same pattern as
        // PluginUpgradeCommandTest and AiAuditCommandTest's KumlHome sandboxing.
        lateinit var tempPluginsDir: java.nio.file.Path

        beforeSpec {
            tempPluginsDir = Files.createTempDirectory("kuml-plugin-command-test-")
            tempPluginsDir.toFile().deleteOnExit()
            PluginScanPath.overrideUserPluginDirForTest(tempPluginsDir)
        }

        afterSpec {
            PluginScanPath.clearTestOverride()
        }

        beforeEach {
            PluginRegistry.clearForTest()
            tempPluginsDir.toFile().listFiles()?.forEach { it.delete() }
        }
        afterEach { PluginRegistry.clearForTest() }

        // ── helpers ───────────────────────────────────────────────────────────────

        fun fakeManifest(
            id: String = "dev.kuml.plugin.test",
            name: String = "Test Plugin",
            version: String = "1.0.0",
            permissions: List<String> = emptyList(),
            category: String = "theme",
        ) = PluginManifest(
            schemaVersion = 1,
            id = id,
            name = name,
            version = version,
            kumlVersionRange = ">=0.1.0",
            pluginApiVersion = "1.0",
            extensions = listOf(ExtensionEntry(category = category, implementation = "test.Impl", id = id)),
            permissions = permissions,
        )

        fun installFakeJar(
            id: String = "dev.kuml.plugin.test",
            name: String = "Test Plugin",
            version: String = "1.0.0",
            permissions: List<String> = emptyList(),
            category: String = "theme",
            maintainer: String = "",
        ) {
            val manifest = fakeManifest(id, name, version, permissions, category).copy(maintainer = maintainer)
            writeManifestJar(jar = tempPluginsDir.resolve("$id.jar").toFile(), content = Json.encodeToString(manifest))
        }

        // ── kuml plugin list ──────────────────────────────────────────────────────

        "list: empty registry prints no-plugins message" {
            val result = PluginListCommand().test("")
            result.statusCode shouldBe 0
            result.output shouldContain "No plugins installed"
        }

        "list: shows installed plugin id and version" {
            installFakeJar(id = "dev.kuml.plugin.list-test", name = "List Test", version = "2.0.0")
            val result = PluginListCommand().test("")
            result.output shouldContain "dev.kuml.plugin.list-test"
            result.output shouldContain "2.0.0"
            result.output shouldContain "List Test"
        }

        "list: shows plugin count in header" {
            installFakeJar(id = "plugin.a", name = "A", category = "theme")
            installFakeJar(id = "plugin.b", name = "B", category = "codegen")
            val result = PluginListCommand().test("")
            result.output shouldContain "Installed plugins (2)"
        }

        "list: shows categories correctly" {
            installFakeJar(id = "cat-test", name = "Cat", category = "codegen")
            val result = PluginListCommand().test("")
            result.output shouldContain "codegen"
        }

        // ── kuml plugin info ──────────────────────────────────────────────────────

        "info: unknown id exits with PLUGIN_NOT_FOUND (40)" {
            val result = offlineInfoCommand().test("unknown.plugin.id")
            result.statusCode shouldBe 40
        }

        "info: known id shows id and version" {
            installFakeJar(id = "dev.kuml.plugin.info-test", name = "Info Test", version = "3.0.0")
            val result = offlineInfoCommand().test("dev.kuml.plugin.info-test")
            result.statusCode shouldBe 0
            result.output shouldContain "Info Test"
            result.output shouldContain "3.0.0"
            result.output shouldContain "dev.kuml.plugin.info-test"
        }

        "info: shows permissions when declared" {
            installFakeJar(id = "perm-test", permissions = listOf("fs.read", "fs.write"))
            val result = offlineInfoCommand().test("perm-test")
            result.output shouldContain "fs.read"
            result.output shouldContain "fs.write"
        }

        "info: shows 'none' for plugins without permissions" {
            installFakeJar(id = "no-perm-test")
            val result = offlineInfoCommand().test("no-perm-test")
            result.output shouldContain "Permissions:  none"
        }

        "info: shows maintainer when set" {
            installFakeJar(id = "maintainer-test", name = "Maintainer Test", maintainer = "Test Author <test@example.com>")
            val result = offlineInfoCommand().test("maintainer-test")
            result.output shouldContain "Test Author"
        }

        "info: a manifest without a key is named as such" {
            installFakeJar(id = "sig-test")
            val result = offlineInfoCommand().test("sig-test")
            result.output shouldContain "manifest names no key"
        }

        // ── kuml plugin permissions ───────────────────────────────────────────────

        "permissions: unknown id exits with PLUGIN_NOT_FOUND (40)" {
            val result = PluginPermissionsCommand().test("no.such.plugin")
            result.statusCode shouldBe 40
        }

        "permissions: plugin with no permissions prints none message" {
            installFakeJar(id = "no-perms", permissions = emptyList())
            val result = PluginPermissionsCommand().test("no-perms")
            result.statusCode shouldBe 0
            result.output shouldContain "No permissions declared"
        }

        "permissions: shows process.exec as HIGH RISK" {
            installFakeJar(id = "risky", permissions = listOf("process.exec"), category = "reverse")
            val result = PluginPermissionsCommand().test("risky")
            result.output shouldContain "HIGH RISK"
        }

        "permissions: shows network.http as NETWORK" {
            installFakeJar(id = "net-plugin", permissions = listOf("network.http"), category = "codegen")
            val result = PluginPermissionsCommand().test("net-plugin")
            result.output shouldContain "NETWORK"
        }

        "permissions: shows fs.read description" {
            installFakeJar(id = "fs-plugin", permissions = listOf("fs.read"), category = "codegen")
            val result = PluginPermissionsCommand().test("fs-plugin")
            result.output shouldContain "fs.read"
            result.output shouldContain "reads source files"
        }

        // ── kuml plugin remove ────────────────────────────────────────────────────

        "remove: unknown id exits with PLUGIN_NOT_FOUND (40)" {
            val result = PluginRemoveCommand().test("not.installed")
            result.statusCode shouldBe 40
        }

        "remove: known id removes from registry" {
            installFakeJar(id = "removable")
            val result = PluginRemoveCommand().test("removable")
            result.statusCode shouldBe 0
            PluginRegistry.get("removable") shouldBe null
        }

        "remove: output confirms removal" {
            installFakeJar(id = "to-remove")
            val result = PluginRemoveCommand().test("to-remove")
            result.output shouldContain "Removed"
            result.output shouldContain "to-remove"
        }

        // ── kuml plugin install ───────────────────────────────────────────────────

        "install: jar without manifest exits with PLUGIN_NOT_FOUND (40)" {
            val jar = createJarWithoutManifest()
            try {
                val result = PluginInstallCommand().test(listOf(jar.absolutePath))
                result.statusCode shouldBe 40
            } finally {
                jar.delete()
            }
        }

        "install: jar with invalid JSON manifest exits with PLUGIN_NOT_FOUND (40)" {
            val jar = createJarWithManifest("{invalid json}")
            try {
                val result = PluginInstallCommand().test(listOf(jar.absolutePath))
                result.statusCode shouldBe 40
            } finally {
                jar.delete()
            }
        }

        // ── kuml plugin search ───────────────────────────────────────────────────

        "search: lists all plugins when no query given" {
            val (server, port) = startMockRegistry(MOCK_INDEX_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "Available plugins (2)"
                result.output shouldContain "dev.kuml.plugin.pdv-theme"
                result.output shouldContain "dev.kuml.plugin.elk-layout"
            } finally {
                server.stop(0)
            }
        }

        "search: filters by query substring (case-insensitive)" {
            val (server, port) = startMockRegistry(MOCK_INDEX_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("elk")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "Matching plugins (1)"
                result.output shouldContain "dev.kuml.plugin.elk-layout"
                result.output shouldNotContain "pdv-theme"
            } finally {
                server.stop(0)
            }
        }

        "search: --category filter shows only matching category" {
            val (server, port) = startMockRegistry(MOCK_INDEX_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("--category theme")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "Matching plugins (1)"
                result.output shouldContain "dev.kuml.plugin.pdv-theme"
                result.output shouldNotContain "elk-layout"
            } finally {
                server.stop(0)
            }
        }

        "search: no results prints hint to broaden query" {
            val (server, port) = startMockRegistry(MOCK_INDEX_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("zzz-no-match")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "No plugins found"
                result.output shouldContain "without filters"
            } finally {
                server.stop(0)
            }
        }

        "search: shows kumlVersionRange when present" {
            val (server, port) = startMockRegistry(MOCK_INDEX_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("pdv")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain ">=0.13.0"
                result.output shouldContain "not installable (no release)"
            } finally {
                server.stop(0)
            }
        }

        "search: registry unreachable exits with ONLINE_ERROR (1)" {
            // Port 1 is privileged and never open → connection refused immediately
            val cmd = PluginSearchCommand(PluginRegistryClient(baseUrl = "http://127.0.0.1:1", timeoutSeconds = 2))
            val result = cmd.test("")
            result.statusCode shouldBe 1
        }

        "search: registry text cannot inject terminal control sequences" {
            // ESC, a bidi override and a line break, as JSON escapes
            val hostile = "x\\u001b[2J\\u202e\\ny"
            val fields =
                listOf("id", "category", "name", "version", "kumlVersionRange", "maintainer", "homepage")
                    .joinToString(",") { "\"$it\": \"$it-$hostile\"" }
            val (server, port) =
                startMockRegistry("""{"schemaVersion":1,"plugins":[{$fields,"manifest":"m","downloads":"d"}]}""")
            try {
                val result = PluginSearchCommand(mockRegistryClient(port)).test("")

                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "name-x?[2J??y"
                result.output shouldContain "homepage-x?[2J??y"
                result.output.none { it == 0x1b.toChar() || it == 0x202e.toChar() } shouldBe true
                result.output.lineSequence().none { it.startsWith("y") } shouldBe true
            } finally {
                server.stop(0)
            }
        }

        "search: a hostile error text is sanitised" {
            val (server, port) = startMockRegistry("{\"plugins\": " + 0x1b.toChar() + "[2J" + 0x202e.toChar())
            val captured = java.io.ByteArrayOutputStream()
            val original = System.err
            try {
                System.setErr(java.io.PrintStream(captured, true, "UTF-8"))
                PluginSearchCommand(mockRegistryClient(port)).test("").statusCode shouldBe 1
            } finally {
                System.setErr(original)
                server.stop(0)
            }

            val text = captured.toString(Charsets.UTF_8)
            text shouldContain "Could not reach the plugin registry"
            text.none { it == 0x1b.toChar() || it == 0x202e.toChar() } shouldBe true
        }

        // ── kuml plugin info: registry stats (V3.1.12) ───────────────────────

        "info: shows rating, download count and reviews from registry" {
            val indexWithStats =
                """
                {
                  "schemaVersion": 1,
                  "plugins": [
                    {
                      "id": "dev.kuml.plugin.info-stats",
                      "category": "theme",
                      "name": "Info Stats Plugin",
                      "version": "1.0.0",
                      "manifest": "plugins/info-stats/kuml-plugin.json",
                      "downloads": "plugins/info-stats/releases/",
                      "downloadCount": 1847,
                      "rating": 4.3,
                      "ratingCount": 12,
                      "reviews": [
                        { "author": "alice", "rating": 4, "comment": "Works great.", "date": "2026-06-20" },
                        { "author": "bob",   "rating": 5, "comment": "Fast.",        "date": "2026-06-18" },
                        { "author": "carol", "rating": 4, "comment": "Nice one.",    "date": "2026-06-15" },
                        { "author": "dave",  "rating": 4, "comment": "Solid.",       "date": "2026-06-10" }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            val (server, port) = startMockRegistry(indexWithStats)
            try {
                installFakeJar(id = "dev.kuml.plugin.info-stats", name = "Info Stats Plugin", version = "1.0.0")
                val cmd = PluginInfoCommand(client = mockRegistryClient(port))
                val result = cmd.test("dev.kuml.plugin.info-stats")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "4.3/5.0"
                result.output shouldContain "1,847"
                result.output shouldContain "alice"
                result.output shouldContain "... 1 more"
            } finally {
                server.stop(0)
            }
        }

        "info: registry unreachable still prints local info (graceful degradation)" {
            // No mock server — client will fail immediately
            installFakeJar(id = "dev.kuml.plugin.offline-test", name = "Offline Test", version = "2.0.0")
            val cmd = PluginInfoCommand(client = PluginRegistryClient(baseUrl = "http://127.0.0.1:1", timeoutSeconds = 2))
            val result = cmd.test("dev.kuml.plugin.offline-test")
            withClue(result.output) { result.statusCode shouldBe 0 }
            result.output shouldContain "Offline Test"
            result.output shouldContain "2.0.0"
            result.output shouldContain "dev.kuml.plugin.offline-test"
        }

        "info: plugin not in registry shows local info without stats block" {
            // Registry returns an empty index — plugin is not listed
            val emptyIndex =
                """{"schemaVersion":1,"plugins":[]}"""
            val (server, port) = startMockRegistry(emptyIndex)
            try {
                installFakeJar(id = "dev.kuml.plugin.not-listed", name = "Not Listed", version = "1.0.0")
                val cmd = PluginInfoCommand(client = mockRegistryClient(port))
                val result = cmd.test("dev.kuml.plugin.not-listed")
                withClue(result.output) { result.statusCode shouldBe 0 }
                result.output shouldContain "Not Listed"
                result.output shouldNotContain "Rating:"
                result.output shouldNotContain "Downloads:"
            } finally {
                server.stop(0)
            }
        }

        // ── kuml plugin info: warnings (wave P2) ─────────────────────────────

        // A verified record, so that the installation itself gives no warning.
        fun installVerified(
            id: String,
            signature: PluginSignatureState = PluginSignatureState.VERIFIED,
        ) {
            installFakeJar(id = id)
            PluginInstallStore(dir = tempPluginsDir).update {
                val record = adopt(tempPluginsDir.resolve("$id.jar").toFile())
                write(without(records = records(), fileNames = listOf(record.fileName)) + record.copy(signature = signature))
            }
        }

        fun listedEntry(
            id: String,
            extra: String = "",
        ) = """{"id":"$id","category":"theme","name":"N","version":"1.0.0","manifest":"m","downloads":"d"$extra}"""

        fun infoAgainst(
            entries: String,
            id: String,
            runtimeVersion: PluginVersion? = PluginVersion(major = 1, minor = 0, patch = 0),
        ): String {
            val (server, port) = startMockRegistry("""{"schemaVersion":1,"plugins":[$entries]}""")
            try {
                val result = PluginInfoCommand(client = mockRegistryClient(port), runtimeVersion = runtimeVersion).test(id)
                withClue(result.output) { result.statusCode shouldBe 0 }
                return result.stdout
            } finally {
                server.stop(0)
            }
        }

        "info: today's registry shape gives 'none found' and one note" {
            installVerified("w-listed")
            val out = infoAgainst(entries = listedEntry("w-listed"), id = "w-listed")
            out shouldContain "Warnings:     none found (local file and registry data; not a safety review)"
            out shouldContain "- Note: The registry lists no installable release."
            out.indexOf("Warnings:") shouldBeLessThan out.indexOf("ID:")
        }

        "info: a plugin that is not in the registry is unknown, not free of warnings" {
            installVerified("w-absent")
            infoAgainst(entries = "", id = "w-absent") shouldContain
                "Warnings:     unknown: not in the registry (no local problem found)"
        }

        "info: an unreadable entry is unknown" {
            installVerified("w-broken")
            infoAgainst(entries = """{"id":"w-broken"}""", id = "w-broken") shouldContain
                "Warnings:     unknown: the registry entry could not be read (no local problem found)"
        }

        "info: an unreachable registry is unknown and the reason goes to stderr" {
            installVerified("w-offline")
            val result = offlineInfoCommand().test("w-offline")
            result.statusCode shouldBe 0
            result.stdout shouldContain "Warnings:     unknown: the registry could not be loaded (no local problem found)"
            result.stderr shouldContain "Note: registry:"
        }

        "info: warnings are counted and listed, with and without the registry" {
            installVerified(id = "w-warned", signature = PluginSignatureState.CHECK_SKIPPED)
            val revoked =
                ",\"signingKeys\":[{\"publicKey\":\"p\",\"keyId\":\"k\",\"validFrom\":\"2025-01-01\",\"status\":\"REVOKED\"}]"
            val out = infoAgainst(entries = listedEntry(id = "w-warned", extra = revoked), id = "w-warned")
            out shouldContain "Warnings:     2"
            out shouldContain "! Installed with the signature check skipped."
            out shouldContain "! The registry lists no signing key that is usable today. (1 revoked)"

            offlineInfoCommand().test("w-warned").stdout shouldContain
                "Warnings:     1 (incomplete: the registry could not be loaded)"
        }

        "info: without a readable kUML version the range is named as not checked" {
            installVerified("w-range")
            val out = infoAgainst(entries = listedEntry("w-range"), id = "w-range", runtimeVersion = null)
            out shouldContain "Warnings:     none found, but not everything was checked"
            out shouldContain "- Not checked: kUML version range"
        }

        "info: hostile registry text stays neutralised" {
            installVerified("w-hostile")
            val release =
                """{"version":"1.0.0","pluginApiVersion":"1.0","url":"https://x.dev/p.jar","sha256":"0","size":1,""" +
                    """"permissions":[],"kumlVersionRange":">=9\u001b[31m\u202e"}"""
            val out = infoAgainst(entries = listedEntry(id = "w-hostile", extra = ",\"releases\":[$release]"), id = "w-hostile")
            out shouldNotContain "\u001b"
            out shouldNotContain "\u202e"
        }

        "warningsHeadline covers every registry state" {
            installVerified("w-head")
            val plugin = PluginInventory.scan(dirs = listOf(tempPluginsDir)).plugins.single()
            warningsHeadline(PluginAssessor.localOnly(plugin = plugin, runtimeVersion = null)) shouldBe
                "unknown: the registry was not asked (no local problem found)"
            warningsHeadline(PluginAssessor.ofInstalled(plugin = plugin, index = PluginRegistryIndex(), runtimeVersion = null)) shouldBe
                "unknown: not in the registry (no local problem found)"
            warningsHeadline(PluginAssessor.ofInstalled(plugin = plugin, index = null, runtimeVersion = null)) shouldBe
                "unknown: the registry could not be loaded (no local problem found)"
        }

        // ── kuml plugin search: --sort + stats (V3.1.12) ─────────────────────

        "search --sort=downloads orders by download count descending" {
            val (server, port) = startMockRegistry(MOCK_INDEX_WITH_STATS_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("--sort downloads")
                withClue(result.output) { result.statusCode shouldBe 0 }
                // elk-layout has 5000 downloads vs pdv-theme 1847 → elk appears first
                val elkPos = result.output.indexOf("elk-layout")
                val pdvPos = result.output.indexOf("pdv-theme")
                (elkPos < pdvPos) shouldBe true
            } finally {
                server.stop(0)
            }
        }

        "search --sort=rating orders highest rating first" {
            val (server, port) = startMockRegistry(MOCK_INDEX_WITH_STATS_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("--sort rating")
                withClue(result.output) { result.statusCode shouldBe 0 }
                // pdv-theme rating=4.8 > elk-layout rating=4.2 → pdv appears first
                val pdvPos = result.output.indexOf("pdv-theme")
                val elkPos = result.output.indexOf("elk-layout")
                (pdvPos < elkPos) shouldBe true
            } finally {
                server.stop(0)
            }
        }

        "search --sort=name (default) orders alphabetically by name" {
            val (server, port) = startMockRegistry(MOCK_INDEX_WITH_STATS_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("--sort name")
                withClue(result.output) { result.statusCode shouldBe 0 }
                // "ELK Layout Engine" < "PdV Branding Theme" alphabetically → elk first
                val elkPos = result.output.indexOf("elk-layout")
                val pdvPos = result.output.indexOf("pdv-theme")
                (elkPos < pdvPos) shouldBe true
            } finally {
                server.stop(0)
            }
        }

        "search shows stars and download count in output" {
            val (server, port) = startMockRegistry(MOCK_INDEX_WITH_STATS_JSON)
            try {
                val cmd = PluginSearchCommand(mockRegistryClient(port))
                val result = cmd.test("")
                withClue(result.output) { result.statusCode shouldBe 0 }
                // Should show star glyphs and the download arrow
                result.output shouldContain "▼"
                result.output shouldContain "★"
            } finally {
                server.stop(0)
            }
        }

        // ── kuml plugin reload ────────────────────────────────────────────────────

        "reload: runs without exception even with no plugins on disk" {
            val result = PluginReloadCommand().test("")
            result.statusCode shouldBe 0
            result.output shouldContain "reloaded"
        }

        "reload: reports plugin count after reload" {
            val result = PluginReloadCommand().test("")
            // Output must contain "plugin(s) loaded"
            result.output shouldContain "plugin(s) loaded"
        }
    })

// ── Test helpers ──────────────────────────────────────────────────────────────

/**
 * Minimal registry index served by [startMockRegistry] for `PluginSearchCommand` tests.
 * Contains two entries so both "all" and "filtered" paths can be exercised.
 */
private val MOCK_INDEX_JSON =
    """
    {
      "schemaVersion": 1,
      "baseUrl": "http://localhost",
      "plugins": [
        {
          "id": "dev.kuml.plugin.pdv-theme",
          "category": "theme",
          "name": "PdV Branding Theme",
          "version": "1.0.0",
          "kumlVersionRange": ">=0.13.0",
          "manifest": "plugins/dev.kuml.plugin.pdv-theme/kuml-plugin.json",
          "downloads": "plugins/dev.kuml.plugin.pdv-theme/releases/",
          "maintainer": "Partei der Vernunft"
        },
        {
          "id": "dev.kuml.plugin.elk-layout",
          "category": "layout",
          "name": "ELK Layout Engine",
          "version": "2.0.0",
          "manifest": "plugins/dev.kuml.plugin.elk-layout/kuml-plugin.json",
          "downloads": "plugins/dev.kuml.plugin.elk-layout/releases/"
        }
      ]
    }
    """.trimIndent()

/**
 * Extended mock registry JSON with V3.1.12 stats fields for testing ratings/downloads/sort.
 * pdv-theme: rating=4.8 (higher), downloadCount=1847 (lower)
 * elk-layout: rating=4.2 (lower), downloadCount=5000 (higher)
 */
private val MOCK_INDEX_WITH_STATS_JSON =
    """
    {
      "schemaVersion": 1,
      "baseUrl": "http://localhost",
      "plugins": [
        {
          "id": "dev.kuml.plugin.pdv-theme",
          "category": "theme",
          "name": "PdV Branding Theme",
          "version": "1.0.0",
          "kumlVersionRange": ">=0.13.0",
          "manifest": "plugins/dev.kuml.plugin.pdv-theme/kuml-plugin.json",
          "downloads": "plugins/dev.kuml.plugin.pdv-theme/releases/",
          "downloadCount": 1847,
          "rating": 4.8,
          "ratingCount": 20,
          "reviews": [],
          "maintainer": "Partei der Vernunft"
        },
        {
          "id": "dev.kuml.plugin.elk-layout",
          "category": "layout",
          "name": "ELK Layout Engine",
          "version": "2.0.0",
          "manifest": "plugins/dev.kuml.plugin.elk-layout/kuml-plugin.json",
          "downloads": "plugins/dev.kuml.plugin.elk-layout/releases/",
          "downloadCount": 5000,
          "rating": 4.2,
          "ratingCount": 10,
          "reviews": []
        }
      ]
    }
    """.trimIndent()

/**
 * Starts a lightweight in-process HTTP server on a random free port that serves
 * [indexJson] at `/plugins/index.json` (the path [PluginRegistryClient.fetchIndex] requests).
 *
 * @return Pair of the started [HttpServer] and the actual port number.
 *         Caller must call `server.stop(0)` in a `finally` block.
 */
private fun startMockRegistry(indexJson: String): Pair<HttpServer, Int> {
    // Loopback address on both sides: a wildcard bind reached through "localhost" may resolve differently.
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/plugins/index.json") { exchange ->
        val body = indexJson.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }
    server.start()
    return server to server.address.port
}

/** `plugin info` without network: the registry is on a closed port of an address the client refuses. */
private fun offlineInfoCommand(): PluginInfoCommand =
    PluginInfoCommand(client = PluginRegistryClient(baseUrl = "http://127.0.0.1:1", timeoutSeconds = 2))

/** Client for [startMockRegistry]; the generous timeout covers a loaded build machine. */
private fun mockRegistryClient(port: Int): PluginRegistryClient = LoopbackRegistryClient(port)

private fun writeManifestJar(
    jar: java.io.File,
    content: String,
) {
    ZipOutputStream(jar.outputStream()).use { zip ->
        zip.putNextEntry(ZipEntry("kuml-plugin.json"))
        zip.write(content.toByteArray())
        zip.closeEntry()
    }
}

private fun createJarWithoutManifest(): java.io.File {
    val jar = java.io.File.createTempFile("test-plugin-", ".jar")
    ZipOutputStream(jar.outputStream()).use { zip ->
        zip.putNextEntry(ZipEntry("META-INF/"))
        zip.closeEntry()
    }
    return jar
}

private fun createJarWithManifest(content: String): java.io.File {
    val jar = java.io.File.createTempFile("test-plugin-manifest-", ".jar")
    ZipOutputStream(jar.outputStream()).use { zip ->
        zip.putNextEntry(ZipEntry("kuml-plugin.json"))
        zip.write(content.toByteArray())
        zip.closeEntry()
    }
    return jar
}
