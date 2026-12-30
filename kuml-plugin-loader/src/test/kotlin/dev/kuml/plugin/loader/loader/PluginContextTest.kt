@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.codegen.reverse.ReverseResult
import dev.kuml.core.model.KumlDiagram
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.reverse.PluginReverseEngines
import dev.kuml.plugin.loader.support.HiddenHostBase
import dev.kuml.plugin.loader.support.compileFixture
import dev.kuml.plugin.loader.support.manifestJson
import dev.kuml.plugin.loader.support.writeJar
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

private const val HIDDEN = "dev.kuml.plugin.loader.support.HiddenHostBase"

/** Throws unless the context class loader is the one of the plugin, then touches a hidden host class. */
private const val PROBE =
    "if (Thread.currentThread().getContextClassLoader() != getClass().getClassLoader()) " +
        "throw new IllegalStateException(); new $HIDDEN();"

/** Adapters run plugin code with the plugin class loader as context loader and explain hidden classes. */
class PluginContextTest :
    FunSpec({
        lateinit var root: File

        beforeEach {
            CodeGenRegistry.clear()
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-context-test").toFile()
        }
        afterEach {
            CodeGenRegistry.clear()
            PluginRegistry.all().forEach { PluginRegistry.unload(it.manifest.id) }
            root.deleteRecursively()
        }

        fun loadPlugin(
            spi: Class<*>,
            body: String,
        ) {
            val source =
                "package a2fixture;\n" +
                    "public class Probe implements ${spi.name} {\n" +
                    "public dev.kuml.plugin.api.core.PluginDescriptor getDescriptor() { return null; }\n" +
                    "$body\n}"
            val entries =
                compileFixture(
                    workDir = File(root, "compile").apply { mkdirs() },
                    sources = mapOf("Probe" to source),
                    keep = listOf("Probe"),
                    classpath =
                        listOf(
                            KumlPlugin::class.java,
                            PluginDescriptor::class.java,
                            KumlPluginGenerator::class.java,
                            KumlPluginReverseEngine::class.java,
                            KumlDiagram::class.java,
                            HiddenHostBase::class.java,
                        ),
                )
            // Anonymous classes of the fixture are written next to it.
            val all =
                File(root, "compile/out/a2fixture")
                    .listFiles()
                    .orEmpty()
                    .associate { "a2fixture/${it.name}" to it.readBytes() }
            val manifest = manifestJson(id = "probe", "a2fixture.Probe")
            val jar = writeJar(file = File(root, "probe.jar"), entries = entries + all + ("kuml-plugin.json" to manifest.toByteArray()))
            PluginLoader.loadJar(jar = jar, runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 0), expectedSha256 = null)
        }

        test("generate runs in the plugin context and names a hidden class") {
            val generator = "dev.kuml.plugin.api.codegen.KumlPluginGenerator"
            loadPlugin(
                spi = Class.forName("dev.kuml.plugin.api.codegen.KumlCodegenPlugin"),
                body =
                    "public java.util.List<$generator> generators() { return java.util.List.of(new $generator() {\n" +
                        "public String getId() { return \"probe\"; }\n" +
                        "public String getDisplayName() { return \"Probe\"; }\n" +
                        "public java.util.List<dev.kuml.plugin.api.codegen.GeneratedFile> generate(" +
                        "dev.kuml.core.model.KumlDiagram d, java.util.Map<String, String> o) { $PROBE return null; }\n" +
                        "}); }",
            )
            val before = Thread.currentThread().contextClassLoader

            val failure =
                shouldThrow<CodeGenerationException> {
                    CodeGenRegistry
                        .get("probe")
                        .shouldNotBeNull()
                        .generate(diagram = KumlDiagram(name = "d"), outputDir = File(root, "out"), options = emptyMap())
                }

            failure.message.shouldNotBeNull() shouldContain "class $HIDDEN exists in the host"
            Thread.currentThread().contextClassLoader shouldBeSameInstanceAs before
        }

        test("analyze runs in the plugin context and names a hidden class") {
            val engine = "dev.kuml.plugin.api.reverse.KumlPluginReverseEngine"
            loadPlugin(
                spi = KumlReversePlugin::class.java,
                body =
                    "public java.util.List<$engine> engines() { return java.util.List.of(new $engine() {\n" +
                        "public String getId() { return \"probe\"; }\n" +
                        "public String getDescription() { return \"Probe\"; }\n" +
                        "public java.util.List<String> getIncludeGlobs() { return java.util.List.of(\"*.txt\"); }\n" +
                        "public java.util.List<String> getExcludeGlobs() { return java.util.List.of(); }\n" +
                        "public dev.kuml.plugin.api.reverse.ReverseOutput analyze(" +
                        "dev.kuml.plugin.api.reverse.ReverseInput input) { $PROBE return null; }\n" +
                        "}); }",
            )
            File(root, "src").apply { mkdirs() }.resolve("a.txt").writeText("a")
            val host = PluginReverseEngines.of(PluginRegistry.get("probe").shouldNotBeNull()).single()

            val result = runBlocking { host.analyze(ReverseRequest(sourceRoots = listOf(File(root, "src").toPath()))) }

            val error = result.shouldBeInstanceOf<ReverseResult.Failure>().errors.first()
            error.code shouldBe "REV-PLUG-007"
            error.message shouldContain "class $HIDDEN exists in the host"
        }
    })
