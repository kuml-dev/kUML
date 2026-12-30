package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.manifest.ExtensionEntry
import dev.kuml.plugin.loader.manifest.PluginApiVersion
import dev.kuml.plugin.loader.manifest.PluginManifest
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class PluginCompatibilityTest :
    FunSpec({

        fun host(text: String) = checkNotNull(PluginApiVersion.parseOrNull(text))

        fun reason(
            declared: String?,
            host: String,
        ) = PluginCompatibility.apiIncompatibility(id = "p", declared = declared, host = host(host))

        fun check(
            host: String,
            accepted: List<String>,
            rejected: List<String?>,
        ) {
            accepted.forEach { withClue("host $host accepts $it") { reason(declared = it, host = host).shouldBeNull() } }
            rejected.forEach { declared ->
                withClue("host $host rejects $declared") {
                    val message = reason(declared = declared, host = host).shouldNotBeNull()
                    message shouldContain "this kUML supports ${PluginCompatibility.describeSupported(host(host))}"
                    message shouldContain (declared ?: "declares no plugin API version")
                }
            }
        }

        test("host 1.0") {
            check(host = "1.0", accepted = listOf("1.0"), rejected = listOf("1.1", "2.0", "0.9", null))
        }

        test("host 1.3") {
            check(host = "1.3", accepted = listOf("1.0", "1.1", "1.2", "1.3"), rejected = listOf("1.4", "0.3", null))
        }

        test("host 2.1 also accepts every minor of the previous major") {
            check(host = "2.1", accepted = listOf("1.0", "1.99", "2.0", "2.1"), rejected = listOf("2.2", "3.0", "0.5", null))
        }

        test("host 3.0 rejects the major before the previous one") {
            check(host = "3.0", accepted = listOf("2.0", "3.0"), rejected = listOf("1.9"))
        }

        test("the advice says whether kUML or the plugin is too old") {
            reason(declared = "2.0", host = "1.0") shouldContain "A newer kUML is needed."
            reason(declared = "1.1", host = "1.0") shouldContain "A newer kUML is needed."
            reason(declared = "0.9", host = "1.0") shouldContain "The plugin has to be rebuilt."
        }

        test("supported versions are described") {
            PluginCompatibility.describeSupported(host("1.0")) shouldBe "1.0"
            PluginCompatibility.describeSupported(host("1.3")) shouldBe "1.0 to 1.3"
            PluginCompatibility.describeSupported(host("2.1")) shouldBe "1.x and 2.0 to 2.1"
            PluginCompatibility.describeSupported(host("2.0")) shouldBe "1.x and 2.0"
        }

        fun manifest(
            api: String?,
            range: String? = null,
            id: String = "p",
        ) = PluginManifest(
            id = id,
            name = "P",
            version = "1.0.0",
            kumlVersionRange = range,
            extensions = listOf(ExtensionEntry(category = "theme", implementation = "X", id = "x")),
            pluginApiVersion = api,
        )

        val runtime = PluginVersion(major = 3, minor = 0, patch = 28)

        fun incompatibility(manifest: PluginManifest) = PluginCompatibility.incompatibility(manifest = manifest, runtimeVersion = runtime)

        test("the current API version is accepted with and without a matching range") {
            incompatibility(manifest(api = KumlPluginApi.VERSION)).shouldBeNull()
            incompatibility(manifest(api = KumlPluginApi.VERSION, range = ">=3.0.0, <4.0.0")).shouldBeNull()
        }

        test("a range alone never makes a plugin compatible") {
            incompatibility(manifest(api = null, range = ">=0.0.0")) shouldContain "declares no plugin API version"
        }

        test("a compatible API version with a range that excludes this kUML is rejected") {
            incompatibility(manifest(api = KumlPluginApi.VERSION, range = ">=9.0")) shouldBe
                "Plugin 'p' requires kUML >=9.0 but this is kUML 3.0.28."
        }

        test("a manifest built without the parser with an unreadable value is rejected") {
            incompatibility(manifest(api = "garbage")) shouldContain "invalid plugin API version 'garbage'"
        }

        test("plugin-controlled texts are sanitised") {
            val hostile = "x\u001b[2J\u202e\ny"
            listOf(
                incompatibility(manifest(api = null, id = hostile)),
                incompatibility(manifest(api = hostile, id = hostile)),
                incompatibility(manifest(api = KumlPluginApi.VERSION, range = hostile, id = hostile)),
            ).forEach { message ->
                val text = message.shouldNotBeNull()
                text shouldNotContain 0x1b.toChar().toString()
                text shouldNotContain 0x202e.toChar().toString()
                text shouldNotContain "\n"
            }
        }
    })
