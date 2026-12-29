@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.api.codegen

import dev.kuml.core.model.KumlDiagram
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

class KumlCodegenPluginTest :
    FunSpec({

        fun fakeGenerator(generatorId: String) =
            object : KumlPluginGenerator {
                override val id = generatorId
                override val displayName = "Fake Generator ($generatorId)"

                override fun generate(
                    diagram: KumlDiagram,
                    options: Map<String, String>,
                ): List<GeneratedFile> = listOf(GeneratedFile(path = "$id.txt", content = diagram.name))
            }

        val testDescriptor =
            PluginDescriptor(
                id = "test-codegen-plugin",
                name = "Test Codegen Plugin",
                version = PluginVersion(major = 1, minor = 0, patch = 0),
                kumlVersionRange = KumlVersionRange(">=3.0.27"),
                capabilities = setOf(PluginCapability.CODEGEN),
                requiredPermissions = emptySet(),
            )

        val testPlugin =
            object : KumlCodegenPlugin {
                override val descriptor = testDescriptor

                override fun generators() = listOf(fakeGenerator("test-kotlin"))
            }

        test("KumlCodegenPlugin generators() must not be empty") {
            testPlugin.generators().shouldNotBeEmpty()
        }

        test("a codegen plugin needs no file permissions") {
            testPlugin.descriptor.requiredPermissions.shouldBeEmpty()
        }

        test("a generator returns files as data") {
            val files =
                testPlugin.generators().single().generate(diagram = KumlDiagram(name = "Orders"), options = emptyMap())

            files.map { it.path to it.content } shouldBe listOf("test-kotlin.txt" to "Orders")
        }

        test("minimal KumlCodegenPlugin with fake generator is constructable") {
            val generators = testPlugin.generators()
            generators.size shouldBe 1
            generators.first().id shouldBe "test-kotlin"
            generators.first().displayName shouldBe "Fake Generator (test-kotlin)"
        }

        test("descriptor capabilities contains CODEGEN") {
            testPlugin.descriptor.capabilities shouldContain PluginCapability.CODEGEN
        }

        test("generator IDs are unique within a plugin") {
            val plugin =
                object : KumlCodegenPlugin {
                    override val descriptor = testDescriptor

                    override fun generators() =
                        listOf(
                            fakeGenerator("gen-a"),
                            fakeGenerator("gen-b"),
                        )
                }

            val ids = plugin.generators().map { it.id }
            ids.toSet().size shouldBe ids.size // all IDs are unique
        }
    })
