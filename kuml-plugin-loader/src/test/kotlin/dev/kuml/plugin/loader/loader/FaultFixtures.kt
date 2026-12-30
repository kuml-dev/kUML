@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.KumlCodeGenerator
import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.codegen.reverse.ReverseResult
import dev.kuml.core.model.KumlDiagram
import dev.kuml.plugin.api.codegen.GeneratedFile
import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.renderer.theme.core.KumlBorders
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlColors
import dev.kuml.renderer.theme.core.KumlFont
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlTypography
import java.io.File

// Fixture plugins. A plugin sees no host classes, so the JARs of the tests carry a copy of this package (see
// manifestJar). Each class with a failing static initializer is used by exactly one test.

const val FIXTURE_THEME = "wave-a2-theme"

open class FixturePlugin : KumlPlugin {
    override val descriptor: PluginDescriptor get() = error("not used")
}

class GoodPlugin : FixturePlugin()

private const val COUNTING_RUNS = "kuml.test.countingPluginRuns"

/** A JDK-wide property: the class of the plugin loader is not the one of the test, so statics would not be shared. */
fun countingRuns(): Int = System.getProperty(COUNTING_RUNS, "0").toInt()

class CountingPlugin : FixturePlugin() {
    init {
        System.setProperty(COUNTING_RUNS, (countingRuns() + 1).toString())
    }
}

class ThrowingConstructorPlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw IllegalStateException("boom")
    }
}

class EscapeMessagePlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw IllegalStateException("\u001b[2Jsecret-text")
    }
}

class HostileMessageException : RuntimeException() {
    override val message: String get() = throw IllegalStateException("getMessage must not be called")

    override fun toString(): String = throw IllegalStateException("toString must not be called")
}

class HostileExceptionPlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw HostileMessageException()
    }
}

class StaticInitExceptionPlugin : FixturePlugin() {
    companion object {
        init {
            if (descriptorFails()) throw IllegalStateException("static")
        }
    }
}

class OomConstructorPlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw OutOfMemoryError("fixture-oom-constructor")
    }
}

class OomStaticInitPlugin : FixturePlugin() {
    companion object {
        init {
            if (descriptorFails()) throw OutOfMemoryError("fixture-oom-static")
        }
    }
}

class OomStaticInitForLoadJarPlugin : FixturePlugin() {
    companion object {
        init {
            if (descriptorFails()) throw OutOfMemoryError("fixture-oom-static-jar")
        }
    }
}

class NotAPlugin

class FixtureThemePlugin :
    FixturePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> = listOf(fixtureTheme())
}

private fun fixtureTheme(): KumlTheme {
    val color = KumlColor(rgb = 0x123456)
    val font = KumlFont(family = "Inter", sizePt = 10f)
    return KumlTheme(
        name = FIXTURE_THEME,
        colors =
            KumlColors(
                background = color,
                foreground = color,
                border = color,
                muted = color,
                accent = color,
                edge = color,
                edgeMuted = color,
            ),
        typography = KumlTypography(title = font, subtitle = font, body = font, small = font, stereotype = font),
        borders = KumlBorders(thinPx = 1f, regularPx = 2f, thickPx = 3f, cornerRadiusPx = 4f),
    )
}

class ThrowingThemesPlugin :
    FixturePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> = throw IllegalStateException("themes")
}

const val FIXTURE_GENERATOR = "wave-b2-generator"

class FixtureCodegenPlugin :
    FixturePlugin(),
    KumlCodegenPlugin {
    override fun generators(): List<KumlPluginGenerator> =
        listOf(
            object : KumlPluginGenerator {
                override val id = FIXTURE_GENERATOR
                override val displayName = "Fixture"

                override fun generate(
                    diagram: KumlDiagram,
                    options: Map<String, String>,
                ): List<GeneratedFile> = listOf(GeneratedFile(path = "out/${diagram.name}.txt", content = "generated"))
            },
        )
}

/** A plugin built against the previous SPI: erasure lets it load, but it hands out host generators. */
class LegacyCodegenPlugin :
    FixturePlugin(),
    KumlCodegenPlugin {
    @Suppress("UNCHECKED_CAST")
    override fun generators(): List<KumlPluginGenerator> {
        val legacy =
            object : KumlCodeGenerator {
                override val id = "wave-b2-legacy"
                override val displayName = "Legacy"

                override fun generate(
                    diagram: KumlDiagram,
                    outputDir: File,
                    options: Map<String, String>,
                ): List<File> = emptyList()
            }
        return listOf<Any>(legacy) as List<KumlPluginGenerator>
    }
}

/** Contributes something that is no generator at all. */
class WrongElementCodegenPlugin :
    FixturePlugin(),
    KumlCodegenPlugin {
    @Suppress("UNCHECKED_CAST")
    override fun generators(): List<KumlPluginGenerator> = listOf<Any>("not a generator") as List<KumlPluginGenerator>
}

/** Contributes something that is no engine at all. */
class WrongElementReversePlugin :
    FixturePlugin(),
    KumlReversePlugin {
    @Suppress("UNCHECKED_CAST")
    override fun engines(): List<KumlPluginReverseEngine> = listOf<Any>("not an engine") as List<KumlPluginReverseEngine>
}

const val FIXTURE_REVERSE = "wave-b2b-reverse"

/** "plugin" if the context loader of the last `analyze()` was the one of the engine. */
const val REVERSE_CONTEXT_PROPERTY = "kuml.test.fixtureReverseContextLoader"

private class FixtureReverseEngine(
    override val includeGlobs: List<String>,
    override val id: String = FIXTURE_REVERSE,
) : KumlPluginReverseEngine {
    override val description = "Fixture"

    override fun analyze(input: ReverseInput): ReverseOutput {
        val own = Thread.currentThread().contextClassLoader === javaClass.classLoader
        System.setProperty(REVERSE_CONTEXT_PROPERTY, if (own) "plugin" else "other")
        return ReverseOutput(model = null)
    }
}

/** Claims the CLI keyword `auto`. */
class AutoNamedReversePlugin :
    FixturePlugin(),
    KumlReversePlugin {
    override fun engines(): List<KumlPluginReverseEngine> = listOf(FixtureReverseEngine(includeGlobs = listOf("*.txt"), id = "auto"))
}

class FixtureReversePlugin :
    FixturePlugin(),
    KumlReversePlugin {
    override fun engines(): List<KumlPluginReverseEngine> = listOf(FixtureReverseEngine(includeGlobs = listOf("*.txt")))
}

class NoGlobReversePlugin :
    FixturePlugin(),
    KumlReversePlugin {
    override fun engines(): List<KumlPluginReverseEngine> = listOf(FixtureReverseEngine(includeGlobs = emptyList()))
}

/** A plugin built against the previous SPI: erasure lets it load, but it hands out host engines. */
class LegacyReversePlugin :
    FixturePlugin(),
    KumlReversePlugin {
    @Suppress("UNCHECKED_CAST")
    override fun engines(): List<KumlPluginReverseEngine> {
        val legacy =
            object : KumlReverseEngine {
                override val id = "wave-b2b-legacy"
                override val description = "Legacy"

                override suspend fun analyze(request: ReverseRequest): ReverseResult = ReverseResult.Failure(errors = emptyList())
            }
        return listOf<Any>(legacy) as List<KumlPluginReverseEngine>
    }
}

private fun descriptorFails(): Boolean = true
