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
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlThemeProvider
import java.io.File
import java.util.ServiceLoader
import java.util.concurrent.atomic.AtomicInteger

// Fixture plugins. They are on the test classpath, so a JAR that only holds a manifest finds them through the
// parent class loader. Each class with a failing static initializer is used by exactly one test.

const val FIXTURE_THEME = "wave-a2-theme"

open class FixturePlugin : KumlPlugin {
    override val descriptor: PluginDescriptor get() = error("not used")
}

class GoodPlugin : FixturePlugin()

class CountingPlugin : FixturePlugin() {
    init {
        count.incrementAndGet()
    }

    companion object {
        val count = AtomicInteger()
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
    override fun themes(): List<KumlTheme> {
        val base =
            ServiceLoader
                .load(KumlThemeProvider::class.java)
                .first()
                .theme()
        return listOf(base.copy(name = FIXTURE_THEME))
    }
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

const val FIXTURE_REVERSE = "wave-b2b-reverse"

private class FixtureReverseEngine(
    override val includeGlobs: List<String>,
) : KumlPluginReverseEngine {
    override val id = FIXTURE_REVERSE
    override val description = "Fixture"

    override fun analyze(input: ReverseInput): ReverseOutput = ReverseOutput(model = null)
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
