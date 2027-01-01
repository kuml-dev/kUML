package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginSignatureState
import dev.kuml.plugin.loader.loader.PluginJarSnapshot
import dev.kuml.plugin.loader.scan.InstalledPlugin
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.support.adoptAll
import dev.kuml.plugin.loader.support.manifestJson
import dev.kuml.plugin.loader.support.writeJar
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

private const val ID = "a.b"
private val TODAY: LocalDate = LocalDate.of(2026, 6, 23)
private val RUNTIME = PluginVersion(major = 3, minor = 5, patch = 0)
private val OTHER_SHA = "f".repeat(64)

private fun key(
    status: String = "ACTIVE",
    from: String = "2025-01-01",
    id: String = "k",
): String = """{"publicKey":"p","keyId":"$id","validFrom":"$from","status":"$status"}"""

private fun release(
    version: String = "1.0.0",
    sha256: String = OTHER_SHA,
    api: String = "1.0",
    range: String? = null,
): String =
    """{"version":"$version","pluginApiVersion":"$api","url":"https://x.dev/p.jar","sha256":"$sha256","size":1,""" +
        range?.let { """"kumlVersionRange":"$it",""" }.orEmpty() + """"permissions":[]}"""

private fun entry(
    releases: List<String> = listOf(release()),
    keys: List<String> = listOf(key()),
    id: String = ID,
): String =
    """{"id":"$id","category":"theme","name":"N","version":"1.0.0","manifest":"m","downloads":"d",""" +
        """"releases":[${releases.joinToString(",")}],"signingKeys":[${keys.joinToString(",")}]}"""

private fun index(vararg entries: String): PluginRegistryIndex =
    PluginRegistryIndexParser.parse("""{"schemaVersion":1,"plugins":[${entries.joinToString(",")}]}""")

private fun PluginAssessment.codes(): List<PluginWarningCode> = warnings.map { it.code }

private fun ofEntry(
    index: PluginRegistryIndex,
    runtime: PluginVersion? = RUNTIME,
): PluginAssessment = PluginAssessor.ofEntry(entry = index.plugins.first(), index = index, runtimeVersion = runtime, today = TODAY)

class PluginAssessmentTest :
    FunSpec({
        val dirs = mutableListOf<File>()

        afterSpec { dirs.forEach { it.deleteRecursively() } }

        fun installed(
            signature: PluginSignatureState? = PluginSignatureState.VERIFIED,
            manifest: String = manifestJson(id = ID, implementations = arrayOf("x.Y")),
        ): InstalledPlugin {
            val dir = Files.createTempDirectory("kuml-assess-").toFile().also { dirs += it }
            writeJar(file = File(dir, "p.jar"), entries = mapOf("kuml-plugin.json" to manifest.toByteArray()))
            if (signature != null) {
                adoptAll(dir)
                PluginInstallStore(dir = dir.toPath()).update { write(records().map { it.copy(signature = signature) }) }
            }
            return PluginInventory.scan(dirs = listOf(dir.toPath())).plugins.single()
        }

        fun InstalledPlugin.sha() = PluginJarSnapshot.readHashed(jar = jar).sha256

        fun assess(
            plugin: InstalledPlugin,
            index: PluginRegistryIndex?,
            runtime: PluginVersion? = RUNTIME,
        ) = PluginAssessor.ofInstalled(plugin = plugin, index = index, runtimeVersion = runtime, today = TODAY)

        test("a clean entry and a clean installation have no findings") {
            val plugin = installed()
            val registry = index(entry(releases = listOf(release(sha256 = plugin.sha()))))

            ofEntry(index = registry).codes() shouldBe emptyList()
            val result = assess(plugin = plugin, index = registry)
            result.codes() shouldBe emptyList()
            result.registry shouldBe RegistryCheck.CHECKED
            result.versionRangeChecked shouldBe true
        }

        test("the hash is compared ignoring case and a difference is reported") {
            val plugin = installed()
            assess(plugin = plugin, index = index(entry(releases = listOf(release(sha256 = plugin.sha().uppercase()))))).codes() shouldBe
                emptyList()
            assess(plugin = plugin, index = index(entry())).codes() shouldBe listOf(PluginWarningCode.REGISTRY_HASH_DIFFERS)
        }

        test("the signature state of the record is reported") {
            mapOf(
                PluginSignatureState.UNVERIFIED_ACCEPTED to PluginWarningCode.SIGNATURE_NOT_VERIFIED,
                PluginSignatureState.CHECK_SKIPPED to PluginWarningCode.SIGNATURE_CHECK_SKIPPED,
                PluginSignatureState.NOT_CHECKED to PluginWarningCode.SIGNATURE_NOT_CHECKED,
            ).forEach { (state, code) ->
                PluginAssessor.localOnly(plugin = installed(signature = state), runtimeVersion = RUNTIME).codes() shouldBe listOf(code)
            }
        }

        test("a JAR the loader refuses is reported and still compared with the registry") {
            val plugin = installed(signature = null)
            val result = assess(plugin = plugin, index = index(entry()))
            result.codes() shouldBe listOf(PluginWarningCode.LOCAL_NOT_LOADABLE, PluginWarningCode.REGISTRY_HASH_DIFFERS)
            result.warnings.first().detail shouldBe "not_recorded"
        }

        test("a modified and an unreadable JAR") {
            val modified = installed()
            modified.jar.appendBytes(byteArrayOf(0))
            PluginAssessor
                .localOnly(plugin = modified, runtimeVersion = RUNTIME)
                .warnings
                .single()
                .detail shouldBe "modified"

            val unreadable = installed()
            unreadable.jar.delete()
            unreadable.jar.mkdir()
            val result = assess(plugin = unreadable, index = index(entry()))
            result.codes() shouldBe listOf(PluginWarningCode.LOCAL_NOT_LOADABLE)
            result.warnings.single().detail shouldBe "unreadable_jar"
        }

        test("an incompatible plugin API is reported even without a readable kUML version") {
            val plugin = installed(manifest = manifestJson(id = ID, implementations = arrayOf("x.Y"), apiVersion = "7.0"))
            val result = PluginAssessor.localOnly(plugin = plugin, runtimeVersion = null)
            result.codes() shouldBe listOf(PluginWarningCode.LOCAL_INCOMPATIBLE)
            result.versionRangeChecked shouldBe false
            result.registry shouldBe RegistryCheck.NOT_CHECKED
        }

        test("without a kUML version only a declared range counts as not checked") {
            val registry = index(entry(releases = listOf(release(range = ">=99.0.0"))))
            ofEntry(index = registry).codes() shouldBe listOf(PluginWarningCode.REGISTRY_NO_COMPATIBLE_RELEASE)
            val unknown = ofEntry(index = registry, runtime = null)
            unknown.codes() shouldBe emptyList()
            unknown.versionRangeChecked shouldBe false
            ofEntry(index = index(entry()), runtime = null).versionRangeChecked shouldBe true
            ofEntry(index = index(entry(releases = listOf(release(api = "7.0")))), runtime = null).codes() shouldBe
                listOf(PluginWarningCode.REGISTRY_NO_COMPATIBLE_RELEASE)
        }

        test("the shape of today's registry gives one note and no warning") {
            val registry =
                index("""{"id":"$ID","category":"theme","name":"N","version":"1.0.0","manifest":"m","downloads":"d"}""")
            ofEntry(index = registry).codes() shouldBe listOf(PluginWarningCode.REGISTRY_NO_RELEASE)
            ofEntry(index = registry)
                .warnings
                .single()
                .code.severity shouldBe PluginWarningSeverity.NOTE
            assess(plugin = installed(), index = registry).codes() shouldBe listOf(PluginWarningCode.REGISTRY_NO_RELEASE)
        }

        test("signing keys") {
            ofEntry(index = index(entry(keys = emptyList()))).codes() shouldBe listOf(PluginWarningCode.REGISTRY_NO_SIGNING_KEY)

            val revokedOnly = ofEntry(index = index(entry(releases = emptyList(), keys = listOf(key(status = "REVOKED")))))
            revokedOnly.codes() shouldBe
                listOf(PluginWarningCode.REGISTRY_NO_USABLE_KEY, PluginWarningCode.REGISTRY_NO_RELEASE)
            revokedOnly.warnings.first().detail shouldBe "1 revoked"

            val rotated = ofEntry(index = index(entry(keys = listOf(key(status = "REVOKED", id = "old"), key()))))
            rotated.codes() shouldBe listOf(PluginWarningCode.REGISTRY_KEY_REVOKED)
            rotated.warnings
                .single()
                .code.severity shouldBe PluginWarningSeverity.NOTE
        }

        test("the installed version is missing or listed twice") {
            val plugin = installed()
            assess(plugin = plugin, index = index(entry(releases = listOf(release(version = "2.0.0"))))).codes() shouldBe
                listOf(PluginWarningCode.REGISTRY_VERSION_NOT_LISTED)
            assess(plugin = plugin, index = index(entry(releases = listOf(release(), release(version = "1.0"))))).codes() shouldBe
                listOf(PluginWarningCode.REGISTRY_VERSION_AMBIGUOUS)
        }

        test("unreadable releases suppress 'no release' and 'version not listed'") {
            val partly = ofEntry(index = index(entry(releases = listOf("null"), keys = emptyList())))
            partly.codes() shouldBe
                listOf(PluginWarningCode.REGISTRY_ENTRY_PARTLY_UNREADABLE, PluginWarningCode.REGISTRY_NO_SIGNING_KEY)
            assess(plugin = installed(), index = index(entry(releases = listOf("null", release(version = "2.0.0"))))).codes() shouldBe
                listOf(PluginWarningCode.REGISTRY_ENTRY_PARTLY_UNREADABLE)
        }

        test("an id once readable and once skipped is checked and reported as duplicate, in both orders") {
            val defective = entry(keys = listOf("""{"keyId":"broken"}"""))
            val plugin = installed()
            val good = entry(releases = listOf(release(sha256 = plugin.sha())))
            listOf(index(good, defective), index(defective, good)).forEach { registry ->
                ofEntry(index = registry).codes() shouldBe listOf(PluginWarningCode.REGISTRY_DUPLICATE_ID)
                ofEntry(index = registry).warnings.single().detail shouldBe "1 of them unreadable"
                val result = assess(plugin = plugin, index = registry)
                result.codes() shouldBe listOf(PluginWarningCode.REGISTRY_DUPLICATE_ID)
                result.registry shouldBe RegistryCheck.CHECKED
            }
            ofEntry(index = index(entry(), entry())).warnings.single().detail shouldBe null
        }

        test("every registry state") {
            val plugin = installed()
            assess(plugin = plugin, index = null).registry shouldBe RegistryCheck.UNAVAILABLE
            assess(plugin = plugin, index = index()).registry shouldBe RegistryCheck.NOT_LISTED
            assess(plugin = plugin, index = index(entry(id = "c.d"))).registry shouldBe RegistryCheck.NOT_LISTED
            assess(plugin = plugin, index = index(entry(keys = listOf("null")))).registry shouldBe RegistryCheck.UNREADABLE
            assess(plugin = plugin, index = index("17")).registry shouldBe RegistryCheck.UNREADABLE
        }

        test("warnings come before notes, then in the order of the codes") {
            val registry = index(entry(releases = emptyList(), keys = emptyList()))
            val result = assess(plugin = installed(signature = PluginSignatureState.NOT_CHECKED), index = registry)
            result.codes() shouldBe listOf(PluginWarningCode.SIGNATURE_NOT_CHECKED, PluginWarningCode.REGISTRY_NO_RELEASE)
        }

        test("hostile text in a detail is neutralised and bounded") {
            val hostile = "\\u001b[31m\\u202e" + "9".repeat(2000)
            val detail =
                ofEntry(index = index(entry(releases = listOf(release(range = hostile)))))
                    .warnings
                    .single()
                    .detail
            detail shouldNotBe null
            detail!!.none { it == '\u001b' || it == '\u202e' } shouldBe true
            (detail.length <= 300) shouldBe true
            detail shouldContain "?"
        }

        test("every code has a fixed english sentence") {
            PluginWarningCode.entries
                .map { PluginWarning(code = it, detail = null).englishText }
                .toSet()
                .size shouldBe
                PluginWarningCode.entries.size
        }
    })
