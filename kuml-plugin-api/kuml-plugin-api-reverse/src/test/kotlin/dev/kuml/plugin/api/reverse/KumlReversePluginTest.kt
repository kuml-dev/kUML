@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.api.reverse

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginCapability
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginVersion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe

class KumlReversePluginTest :
    FunSpec({

        fun fakeEngine(engineId: String) =
            object : KumlPluginReverseEngine {
                override val id = engineId
                override val description = "Fake Reverse Engine ($engineId)"
                override val includeGlobs = listOf("*.txt")

                override fun analyze(input: ReverseInput): ReverseOutput {
                    val diagram =
                        KumlDiagram(id = input.modelName, name = input.files.joinToString { it.path }, type = DiagramType.CLASS)
                    return ReverseOutput(
                        model =
                            KumlModel(
                                root = diagram,
                                language = ModelingLanguage.UML,
                                level = ModelLevel.PIM,
                                name = input.modelName,
                            ),
                    )
                }
            }

        val testDescriptor =
            PluginDescriptor(
                id = "test-reverse-plugin",
                name = "Test Reverse Plugin",
                version = PluginVersion(major = 1, minor = 0, patch = 0),
                kumlVersionRange = KumlVersionRange(">=3.0.27"),
                capabilities = setOf(PluginCapability.REVERSE),
            )

        val testPlugin =
            object : KumlReversePlugin {
                override val descriptor = testDescriptor

                override fun engines() = listOf(fakeEngine("test-java"))
            }

        test("KumlReversePlugin engines() must not be empty") {
            testPlugin.engines().shouldNotBeEmpty()
        }

        test("a reverse plugin needs no file permissions") {
            testPlugin.descriptor.requiredPermissions.shouldBeEmpty()
        }

        test("an engine turns files into a model") {
            val output =
                fakeEngine("test-java").analyze(
                    ReverseInput(files = listOf(SourceFile(path = "a/B.txt", content = "x")), modelName = "M"),
                )

            output.model?.name shouldBe "M"
            (output.model?.root as KumlDiagram).name shouldBe "a/B.txt"
            output.diagnostics.shouldBeEmpty()
        }

        test("an engine excludes nothing by default") {
            fakeEngine("test-java").excludeGlobs.shouldBeEmpty()
        }

        test("minimal KumlReversePlugin with fake engine is constructable") {
            val engines = testPlugin.engines()
            engines.size shouldBe 1
            engines.first().id shouldBe "test-java"
            engines.first().description shouldBe "Fake Reverse Engine (test-java)"
        }

        test("descriptor capabilities contains REVERSE") {
            testPlugin.descriptor.capabilities shouldContain PluginCapability.REVERSE
        }

        test("engine IDs are unique within a plugin") {
            val plugin =
                object : KumlReversePlugin {
                    override val descriptor = testDescriptor

                    override fun engines() =
                        listOf(
                            fakeEngine("engine-java"),
                            fakeEngine("engine-kotlin"),
                        )
                }

            val ids = plugin.engines().map { it.id }
            ids.toSet().size shouldBe ids.size // all IDs are unique
        }
    })
