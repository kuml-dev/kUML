@file:Suppress("unused")

package dev.kuml.plugin.loader.apicheck

import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.loader.loader.PluginApiSurface
import dev.kuml.plugin.loader.manifest.PluginApiVersion
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.io.path.readText

// Fixtures for the rendering of signatures. Public, because the snapshot leaves out everything else.
class FixtureA

class FixtureB

interface ListOfA {
    fun items(): List<FixtureA>
}

interface ListOfB {
    fun items(): List<FixtureB>
}

interface NotNullName {
    fun name(value: String): String
}

interface NullableName {
    fun name(value: String?): String
}

interface OneParameter {
    fun run(first: String)
}

interface DefaultParameter {
    fun run(
        first: String,
        second: Int = 0,
    )
}

open class WithInternals {
    internal fun hidden() = Unit

    private fun alsoHidden() = Unit

    internal class HiddenNested

    fun visible(vararg values: String) = Unit

    var counter: Int = 0
        protected set

    companion object {
        const val TEXT: String = "a\n \"b\" | \\c"
    }
}

private val CURRENT: Set<ApiLine> by lazy { snapshotOf(pluginApiClasses()) }

private fun baselineDirectory(): Path {
    val url = checkNotNull(ListOfA::class.java.getResource("/plugin-api-baseline")) { "No baseline resources" }
    return Path.of(url.toURI())
}

private val BASELINES: List<Baseline> by lazy { readBaselines(baselineDirectory()) }

private fun PluginApiVersion.nextMinor() = PluginApiVersion(major = major, minor = minor + 1)

private fun PluginApiVersion.nextMajor() = PluginApiVersion(major = major + 1, minor = 0)

/** Errors if the real latest baseline is followed by [changed] as version [version]. */
private fun errorsAfter(
    changed: Set<ApiLine>,
    version: PluginApiVersion,
): List<String> {
    val latest = BASELINES.last()
    val history = if (version == latest.version) BASELINES else BASELINES + Baseline(version = version, lines = changed)
    return checkAgainst(baselines = history, currentVersion = version, current = changed)
}

private fun memberLine(
    owner: String,
    start: String,
): ApiLine = BASELINES.last().lines.single { it.owner == owner && it.signature.startsWith(start) }

private fun signatures(type: Class<*>): List<String> =
    snapshotOf(listOf(type))
        .map { it.signature }
        .filter { "fun items" in it || "fun name" in it || "fun run" in it }

private const val LAYOUT_ENGINE = "dev.kuml.layout.KumlLayoutEngine"
private const val GENERATOR = "dev.kuml.plugin.api.codegen.KumlPluginGenerator"

class PluginApiCompatibilityTest :
    FunSpec({

        test("the plugin API matches the baseline of the current version") {
            val version = checkNotNull(PluginApiVersion.parseOrNull(KumlPluginApi.VERSION))
            checkAgainst(baselines = BASELINES, currentVersion = version, current = CURRENT).shouldBeEmpty()
        }

        test("a removed member of a stabilising type needs a new major") {
            val latest = BASELINES.last().version
            val changed = CURRENT - memberLine(owner = LAYOUT_ENGINE, start = "abstract val id:")

            errorsAfter(changed = changed, version = latest).shouldNotBeEmpty()
            errorsAfter(changed = changed, version = latest.nextMinor())
                .single() shouldContain "need at least ${latest.nextMajor()}"
            errorsAfter(changed = changed, version = latest.nextMajor()).shouldBeEmpty()
        }

        test("a removed member of an experimental type needs a new minor") {
            val latest = BASELINES.last().version
            val changed = CURRENT - memberLine(owner = GENERATOR, start = "abstract val id:")

            errorsAfter(changed = changed, version = latest).single() shouldContain "at least version ${latest.nextMinor()}"
            errorsAfter(changed = changed, version = latest.nextMinor()).shouldBeEmpty()
        }

        test("a changed nullability is a breaking change") {
            val latest = BASELINES.last().version
            val stable = memberLine(owner = LAYOUT_ENGINE, start = "abstract val id:")
            val experimental = memberLine(owner = GENERATOR, start = "abstract val id:")
            val changedStable = CURRENT - stable + stable.copy(signature = stable.signature + "?")
            val changedExperimental = CURRENT - experimental + experimental.copy(signature = experimental.signature + "?")

            errorsAfter(changed = changedStable, version = latest.nextMinor())
                .single() shouldContain "need at least ${latest.nextMajor()}"
            errorsAfter(changed = changedExperimental, version = latest).shouldNotBeEmpty()
            errorsAfter(changed = changedExperimental, version = latest.nextMinor()).shouldBeEmpty()
        }

        test("a new final or open member needs a new minor") {
            val latest = BASELINES.last().version
            listOf("final fun extra(): kotlin.Unit", "open fun extra(): kotlin.Unit").forEach { signature ->
                val changed = CURRENT + ApiLine(owner = LAYOUT_ENGINE, signature = signature, requiredOfImplementers = false)

                errorsAfter(changed = changed, version = latest).shouldNotBeEmpty()
                errorsAfter(changed = changed, version = latest.nextMinor()).shouldBeEmpty()
            }
        }

        test("a new abstract member or supertype of an existing interface needs a new major") {
            val latest = BASELINES.last().version
            listOf("abstract fun extra(): kotlin.Unit", "supertype kotlin.AutoCloseable").forEach { signature ->
                val changed = CURRENT + ApiLine(owner = LAYOUT_ENGINE, signature = signature, requiredOfImplementers = true)

                errorsAfter(changed = changed, version = latest.nextMinor())
                    .single() shouldContain "need at least ${latest.nextMajor()}"
                errorsAfter(changed = changed, version = latest.nextMajor()).shouldBeEmpty()
            }
        }

        test("a completely new interface with abstract members is additive") {
            val latest = BASELINES.last().version
            val owner = "dev.kuml.layout.NewSpi"
            val changed =
                CURRENT +
                    ApiLine(owner = owner, signature = "abstract interface", requiredOfImplementers = false) +
                    ApiLine(owner = owner, signature = "abstract fun extra(): kotlin.Unit", requiredOfImplementers = true)

            errorsAfter(changed = changed, version = latest.nextMinor()).shouldBeEmpty()
        }

        test("abstract members of sealed types are not required of implementers") {
            val sealedOwner = CURRENT.filter { it.signature.startsWith("sealed interface") }.map { it.owner }
            sealedOwner.shouldNotBeEmpty()
            CURRENT.filter { it.owner in sealedOwner && it.requiredOfImplementers }.shouldBeEmpty()
            CURRENT.filter { it.owner == LAYOUT_ENGINE && it.requiredOfImplementers }.shouldNotBeEmpty()
        }

        test("every step of the baseline chain has to be large enough") {
            val line = ApiLine(owner = LAYOUT_ENGINE, signature = "abstract interface", requiredOfImplementers = false)
            val first = Baseline(version = PluginApiVersion(major = 1, minor = 0), lines = setOf(line))
            val second = Baseline(version = PluginApiVersion(major = 1, minor = 1), lines = emptySet())
            val third = Baseline(version = PluginApiVersion(major = 1, minor = 2), lines = emptySet())

            checkAgainst(baselines = listOf(third, first, second), currentVersion = third.version, current = emptySet())
                .single() shouldContain "Baseline 1.1 follows 1.0"
        }

        test("the version has to be the one of the latest baseline, in both directions") {
            val one = Baseline(version = PluginApiVersion(major = 1, minor = 1), lines = emptySet())

            listOf(PluginApiVersion(major = 1, minor = 0), PluginApiVersion(major = 1, minor = 2)).forEach { version ->
                checkAgainst(baselines = listOf(one), currentVersion = version, current = emptySet())
                    .single() shouldContain "latest baseline is 1.1"
            }
        }

        test("no baseline is an error") {
            checkAgainst(baselines = emptyList(), currentVersion = PluginApiVersion(major = 1, minor = 0), current = CURRENT)
                .single() shouldContain "No plugin API baseline"
        }

        test("generics are part of a signature") {
            signatures(ListOfA::class.java) shouldNotBe signatures(ListOfB::class.java)
            signatures(ListOfA::class.java)
                .single() shouldContain "kotlin.collections.List<dev.kuml.plugin.loader.apicheck.FixtureA>"
        }

        test("nullability is part of a signature") {
            signatures(NotNullName::class.java) shouldNotBe signatures(NullableName::class.java)
            signatures(NullableName::class.java).single() shouldContain "value: kotlin.String?"
        }

        test("an added default parameter changes the signature") {
            signatures(OneParameter::class.java) shouldNotBe signatures(DefaultParameter::class.java)
            signatures(DefaultParameter::class.java).single() shouldContain "second: kotlin.Int = ..."
        }

        test("internal and private declarations are invisible") {
            val lines = snapshotOf(listOf(WithInternals::class.java)).map { it.signature }

            lines.filter { "hidden" in it.lowercase() }.shouldBeEmpty()
            lines shouldContain "final fun visible(vararg values: kotlin.Array<out kotlin.String>): kotlin.Unit"
            lines shouldContain "final var(protected set) counter: kotlin.Int"
        }

        test("the API version constant is listed without its value") {
            memberLine(owner = KumlPluginApi::class.java.name, start = "final const val VERSION")
                .signature shouldNotContain "="
        }

        test("a baseline survives writing and reading") {
            val directory = tempdir().toPath()
            val constants = snapshotOf(listOf(WithInternals.Companion::class.java))
            constants.map { it.signature }.single { "TEXT" in it } shouldContain """= "a\u000a \"b\" | \\c""""
            val version = PluginApiVersion(major = 1, minor = 0)

            writeBaseline(directory = directory, version = version, current = CURRENT + constants)

            readBaselines(directory).single() shouldBe Baseline(version = version, lines = CURRENT + constants)
        }

        test("the committed baselines are in the written format") {
            BASELINES.forEach { baseline ->
                val text = baselineDirectory().resolve("${baseline.version}.txt").readText()
                formatBaseline(baseline.lines) shouldBe text
            }
        }

        test("the writer never overwrites a baseline") {
            val directory = tempdir().toPath()
            val version = PluginApiVersion(major = 1, minor = 0)
            val file = writeBaseline(directory = directory, version = version, current = CURRENT)
            val before = file.readText()

            shouldThrow<IllegalStateException> {
                writeBaseline(directory = directory, version = version, current = emptySet())
            }
            file.readText() shouldBe before
        }

        test("the writer refuses a version that is too low") {
            val directory = tempdir().toPath()
            val first = PluginApiVersion(major = 1, minor = 0)
            writeBaseline(directory = directory, version = first, current = CURRENT)
            val changed = CURRENT - CURRENT.first { it.owner == LAYOUT_ENGINE }

            shouldThrow<IllegalStateException> {
                writeBaseline(directory = directory, version = first.nextMinor(), current = changed)
            }.message shouldContain "at least 2.0"
            readBaselines(directory).shouldHaveSize(1)
            writeBaseline(directory = directory, version = first.nextMajor(), current = changed)
            readBaselines(directory).shouldHaveSize(2)
        }

        test("a wrong file name or a broken line is an error") {
            val wrongName = tempdir().toPath()
            Files.writeString(wrongName.resolve("v1.txt"), "")
            shouldThrow<IllegalArgumentException> { readBaselines(wrongName) }

            val brokenLine = tempdir().toPath()
            Files.writeString(brokenLine.resolve("1.0.txt"), "no separator\n")
            shouldThrow<IllegalArgumentException> { readBaselines(brokenLine) }
        }

        test("stabilising types do not refer to experimental types") {
            val reference = Regex("""dev\.kuml\.[A-Za-z0-9_.]+""")
            val leaks =
                CURRENT
                    .filterNot { isExperimental(it.owner) }
                    .flatMap { line ->
                        reference
                            .findAll(line.signature)
                            .map { it.value }
                            .filter { isExperimental(it) }
                            .map { line.owner to it }
                    }
            leaks.shouldBeEmpty()
        }

        test("the snapshot covers every listed host type and every plugin API package") {
            val owners = CURRENT.map { it.owner }.toSet()

            (PluginApiSurface.hostClasses - owners) shouldBe emptySet()
            PLUGIN_API_ANCHORS.forEach { anchor ->
                owners.filter { it.substringBeforeLast('.') == anchor.packageName }.shouldNotBeEmpty()
            }
        }

        test("classes are found in a directory and in a JAR") {
            val entries = listOf("a/b/C.class", "a/b/C\$D.class", "a/b/sub/E.class", "a/b/readme.txt")
            val directory = tempdir().toPath()
            entries.forEach { entry ->
                val file = directory.resolve(entry)
                Files.createDirectories(file.parent)
                Files.writeString(file, "")
            }
            val jar = tempdir().toPath().resolve("classes.jar")
            JarOutputStream(Files.newOutputStream(jar)).use { output ->
                entries.forEach { entry ->
                    output.putNextEntry(JarEntry(entry))
                    output.closeEntry()
                }
            }

            listOf(directory, jar).forEach { location ->
                topLevelClassNames(location = location, packages = setOf("a.b")) shouldBe setOf("a.b.C")
                topLevelClassNames(location = location, packages = setOf("x")) shouldBe emptySet()
            }
        }
    })
