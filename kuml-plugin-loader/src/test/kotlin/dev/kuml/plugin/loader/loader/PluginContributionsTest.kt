package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.support.adoptAll
import dev.kuml.plugin.loader.support.categoryJar
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.Duration

class PluginContributionsTest :
    FunSpec({
        val runtime = PluginVersion(major = 3, minor = 0, patch = 28)
        lateinit var root: File
        lateinit var user: File

        fun reset() {
            PluginRegistry.clearForTest()
            ThemeRegistry.clear()
            LayoutEngineRegistry.clear()
            CodeGenRegistry.clear()
        }

        beforeEach {
            reset()
            root = Files.createTempDirectory("kuml-contributions-test").toFile()
            user = File(root, "user").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(user.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(File(root, "system").toPath())
            ThemeRegistry.loadFromClasspath()
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            reset()
            root.deleteRecursively()
        }

        fun contributions() = PluginContributions(runtimeVersion = runtime)

        fun PluginContributions.theme(name: String) = use(kind = PluginContributionKind.THEME, name = name)

        test("a built-in name runs no plugin code") {
            categoryJar(dir = user, id = "p", "theme" to "CountingThemePlugin")
            adoptAll(user)
            val before = twoKindsRuns()

            contributions().theme("kuml") shouldBe PluginUseResult.BuiltIn

            twoKindsRuns() shouldBe before
        }

        test("only the requested contribution is registered") {
            categoryJar(dir = user, id = "p", "theme" to "FixtureThemePlugin")
            categoryJar(dir = user, id = "k", "theme" to "KumlNamedThemePlugin")
            adoptAll(user)
            val kuml = ThemeRegistry.get("kuml")
            val names = ThemeRegistry.names()

            contributions().theme(FIXTURE_THEME).shouldBeInstanceOf<PluginUseResult.Registered>().pluginId shouldBe "p"

            ThemeRegistry.names().toSet() shouldBe (names + FIXTURE_THEME).toSet()
            ThemeRegistry.get("kuml") shouldBe kuml
        }

        test("plugins of another category are not loaded") {
            categoryJar(dir = user, id = "layout", "layout" to "CountingPlugin")
            adoptAll(user)
            val before = countingRuns()

            contributions().theme("missing").shouldBeInstanceOf<PluginUseResult.NotFound>()

            countingRuns() shouldBe before
        }

        test("a broken plugin next to the requested one does not matter, and is reported if the name is unknown") {
            categoryJar(dir = user, id = "good", "theme" to "FixtureThemePlugin")
            categoryJar(dir = user, id = "bad", "theme" to "ThrowingThemesPlugin")
            File(user, "corrupt.jar").writeText("nope")
            adoptAll(user)
            val source = contributions()

            val missing = source.theme("missing").shouldBeInstanceOf<PluginUseResult.NotFound>()
            missing.available shouldBe listOf(FIXTURE_THEME)
            missing.failures.map { it.jar.name }.toSet() shouldBe setOf("bad.jar", "corrupt.jar")
            missing.failures.forEach { it.message shouldNotContain root.name }

            source.theme(FIXTURE_THEME).shouldBeInstanceOf<PluginUseResult.Registered>()
        }

        test("an unrecorded or incompatible plugin is not used and runs no code") {
            categoryJar(dir = user, id = "u", "theme" to "CountingThemePlugin")
            val before = twoKindsRuns()

            val missing = contributions().theme(FIXTURE_THEME).shouldBeInstanceOf<PluginUseResult.NotFound>()

            missing.failures.map { it.reason } shouldBe listOf(PluginLoadFailureReason.NOT_RECORDED)
            twoKindsRuns() shouldBe before
            categoryJar(dir = user, id = "u", "theme" to "CountingThemePlugin", apiVersion = "99.0")
            adoptAll(user)
            val incompatible = contributions().theme(FIXTURE_THEME).shouldBeInstanceOf<PluginUseResult.NotFound>()

            incompatible.failures.map { it.reason } shouldBe listOf(PluginLoadFailureReason.INCOMPATIBLE_VERSION)
            twoKindsRuns() shouldBe before
        }

        test("two plugins with the same name are ambiguous and nothing is registered") {
            categoryJar(dir = user, id = "b", "theme" to "FixtureThemePlugin")
            categoryJar(dir = user, id = "a", "theme" to "FixtureThemePlugin")
            adoptAll(user)

            contributions().theme(FIXTURE_THEME).shouldBeInstanceOf<PluginUseResult.Ambiguous>().pluginIds shouldBe listOf("a", "b")

            ThemeRegistry.get(FIXTURE_THEME) shouldBe null
        }

        test("the built-ins have to be registered first") {
            shouldThrow<IllegalStateException> { contributions().use(kind = PluginContributionKind.CODEGEN, name = "x") }
        }

        test("a plugin with two categories is instantiated once") {
            categoryJar(dir = user, id = "two", "theme" to "CountingThemePlugin", "layout" to "FixtureLayoutPlugin")
            adoptAll(user)
            LayoutEngineRegistry.register(
                object : dev.kuml.layout.KumlLayoutEngineProvider {
                    override val id = dev.kuml.layout.LayoutEngineId("host.engine")

                    override fun engine() = FixtureEngine(id = id)
                },
            )
            val before = twoKindsRuns()
            val source = contributions()

            source.theme(FIXTURE_THEME).shouldBeInstanceOf<PluginUseResult.Registered>()
            source.use(kind = PluginContributionKind.LAYOUT, name = FIXTURE_LAYOUT).shouldBeInstanceOf<PluginUseResult.Registered>()

            twoKindsRuns() shouldBe before + 1
        }

        test("load() keeps built-in names, reports conflicts and does not report its own entries on reload") {
            categoryJar(dir = user, id = "a", "theme" to "FixtureThemePlugin")
            categoryJar(dir = user, id = "b", "theme" to "FixtureThemePlugin")
            categoryJar(dir = user, id = "k", "theme" to "KumlNamedThemePlugin")
            adoptAll(user)
            val kuml = ThemeRegistry.get("kuml")

            repeat(2) {
                val report = PluginLoader.reload(runtimeVersion = runtime)

                report.failures.shouldBeEmpty()
                report.loaded.map { it.id } shouldBe listOf("a", "b", "k")
                report.conflicts.map { it.pluginId to it.name } shouldBe listOf("b" to FIXTURE_THEME, "k" to "kuml")
                ThemeRegistry.get("kuml")?.colors shouldBe kuml?.colors
            }
        }

        fun PluginContributions.reverse(id: String) =
            reverseEngine(id = id, builtInIds = setOf("java", "kotlin", "auto"), timeout = Duration.ofSeconds(30))

        test("a built-in reverse engine id runs no plugin code") {
            categoryJar(dir = user, id = "p", "reverse" to "CountingThemePlugin")
            adoptAll(user)
            val before = twoKindsRuns()

            contributions().reverse("kotlin") shouldBe PluginUseResult.BuiltIn

            twoKindsRuns() shouldBe before
        }

        test("the reverse engine of a plugin is found by id and runs with the plugin context loader") {
            categoryJar(dir = user, id = "p", "reverse" to "FixtureReversePlugin")
            adoptAll(user)
            val sources = File(root, "src").apply { mkdirs() }
            File(sources, "a.txt").writeText("A")
            val caller = Thread.currentThread().contextClassLoader
            System.clearProperty(REVERSE_CONTEXT_PROPERTY)

            val found = contributions().reverse(FIXTURE_REVERSE).shouldBeInstanceOf<PluginUseResult.ReverseEngine>()

            found.pluginId shouldBe "p"
            found.engine.id shouldBe FIXTURE_REVERSE
            runBlocking { found.engine.analyze(ReverseRequest(sourceRoots = listOf(sources.toPath()))) }
            System.getProperty(REVERSE_CONTEXT_PROPERTY) shouldBe "plugin"
            Thread.currentThread().contextClassLoader shouldBe caller
        }

        test("an unknown or ambiguous reverse engine id") {
            categoryJar(dir = user, id = "b", "reverse" to "FixtureReversePlugin")
            categoryJar(dir = user, id = "a", "reverse" to "FixtureReversePlugin")
            categoryJar(dir = user, id = "theme", "theme" to "CountingThemePlugin")
            File(user, "corrupt.jar").writeText("nope")
            adoptAll(user)
            val before = twoKindsRuns()
            val source = contributions()

            source.reverse(FIXTURE_REVERSE).shouldBeInstanceOf<PluginUseResult.Ambiguous>().pluginIds shouldBe listOf("a", "b")
            val missing = source.reverse("missing").shouldBeInstanceOf<PluginUseResult.NotFound>()

            missing.available shouldBe listOf(FIXTURE_REVERSE)
            missing.failures.map { it.jar.name } shouldBe listOf("corrupt.jar")
            // Another category is not loaded.
            twoKindsRuns() shouldBe before
        }

        test("an unrecorded or incompatible reverse plugin is not used and runs no code") {
            categoryJar(dir = user, id = "u", "reverse" to "CountingThemePlugin")
            val before = twoKindsRuns()

            val missing = contributions().reverse(FIXTURE_REVERSE).shouldBeInstanceOf<PluginUseResult.NotFound>()
            missing.failures.map { it.reason } shouldBe listOf(PluginLoadFailureReason.NOT_RECORDED)

            categoryJar(dir = user, id = "u", "reverse" to "CountingThemePlugin", apiVersion = "99.0")
            adoptAll(user)
            val incompatible = contributions().reverse(FIXTURE_REVERSE).shouldBeInstanceOf<PluginUseResult.NotFound>()
            incompatible.failures.map { it.reason } shouldBe listOf(PluginLoadFailureReason.INCOMPATIBLE_VERSION)
            twoKindsRuns() shouldBe before
        }

        test("use() does not take reverse engines") {
            shouldThrow<IllegalArgumentException> {
                contributions().use(kind = PluginContributionKind.REVERSE, name = FIXTURE_REVERSE)
            }
        }

        test("load() reports a reverse engine id that is taken") {
            categoryJar(dir = user, id = "a", "reverse" to "FixtureReversePlugin")
            categoryJar(dir = user, id = "b", "reverse" to "FixtureReversePlugin")
            categoryJar(dir = user, id = "k", "reverse" to "AutoNamedReversePlugin")
            adoptAll(user)

            val report = PluginLoader.reload(runtimeVersion = runtime)

            report.failures.shouldBeEmpty()
            report.conflicts.map { it.pluginId to it.name } shouldBe listOf("b" to FIXTURE_REVERSE, "k" to "auto")
        }
    })
