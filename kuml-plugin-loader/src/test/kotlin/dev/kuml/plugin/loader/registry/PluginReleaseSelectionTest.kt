package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.api.core.PluginVersion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

class PluginReleaseSelectionTest :
    FunSpec({
        val runtime = PluginVersion(major = 1, minor = 0, patch = 0)

        fun release(
            version: String,
            range: String? = null,
            api: String = "1.0",
        ) = PluginRelease(
            version = version,
            pluginApiVersion = api,
            kumlVersionRange = range,
            url = "https://plugins.kuml.dev/p-$version.jar",
            sha256 = "0".repeat(64),
            size = 1,
            permissions = emptyList(),
        )

        fun entry(vararg releases: PluginRelease) =
            PluginRegistryEntry(
                id = "p",
                category = "theme",
                name = "p",
                version = "0.0.1",
                manifest = "m",
                downloads = "d",
                releases = releases.toList(),
            )

        fun choose(
            entry: PluginRegistryEntry,
            version: String? = null,
        ) = PluginReleaseSelection.choose(entry = entry, runtimeVersion = runtime, version = version)

        fun PluginReleaseChoice.found() = (this as PluginReleaseChoice.Found).release.version

        test("versions are ordered as versions, not as text or by position") {
            choose(entry(release("1.9.0"), release("1.10.0"), release("1.2.0"))).found() shouldBe "1.10.0"
            choose(entry(release("1.10.0"), release("1.9.0"))).found() shouldBe "1.10.0"
        }

        test("an incompatible newest release is skipped") {
            val older = release("1.0.0")
            choose(entry(older, release("2.0.0", api = "2.0"))).found() shouldBe "1.0.0"
            choose(entry(older, release("2.0.0", range = ">=99.0.0"))).found() shouldBe "1.0.0"
            choose(entry(older, release("2.0.0", range = "nonsense"))).found() shouldBe "1.0.0"
        }

        test("the reason is that of the newest candidate") {
            val choice = choose(entry(release("1.0.0", api = "7.0"), release("2.0.0", range = ">=99.0.0")))
            choice.shouldBeInstanceOf<PluginReleaseChoice.Incompatible>().reason shouldContain ">=99.0.0"
        }

        test("no releases and unknown versions") {
            choose(entry()) shouldBe PluginReleaseChoice.NoReleases
            choose(entry(release("1.0.0"), release("1.1.0")), version = "3.0.0") shouldBe
                PluginReleaseChoice.UnknownVersion(available = listOf("1.1.0", "1.0.0"))
        }

        test("a requested version is never replaced by another one") {
            val choice = choose(entry(release("1.0.0"), release("2.0.0", api = "2.0")), version = "2.0.0")
            choice.shouldBeInstanceOf<PluginReleaseChoice.Incompatible>()
            choose(entry(release("1.0.0"), release("2.0.0")), version = "1.0.0").found() shouldBe "1.0.0"
        }

        test("a large entry is decided in reasonable time").config(timeout = 60.seconds) {
            val many = entry(*Array(40_000) { release(version = "1.0.$it", api = "7.0") })
            choose(many).shouldBeInstanceOf<PluginReleaseChoice.Incompatible>()
        }

        test("a version listed twice is not usable") {
            val twice = entry(release("1.0.0"), release("2.0.0"), release("2.0.0"))
            choose(twice).found() shouldBe "1.0.0"
            choose(twice, version = "2.0.0").shouldBeInstanceOf<PluginReleaseChoice.Incompatible>().reason shouldContain
                "more than once"
        }

        test("unreadable versions are ignored") {
            choose(entry(release("latest"), release("1.0.0"))).found() shouldBe "1.0.0"
            choose(entry(release("latest"))) shouldBe
                PluginReleaseChoice.Incompatible(reason = "no release has a readable version")
        }
    })
