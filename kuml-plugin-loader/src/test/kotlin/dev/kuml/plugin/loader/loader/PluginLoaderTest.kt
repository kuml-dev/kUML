package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginLoaderTest :
    FunSpec({

        beforeEach { PluginRegistry.clearForTest() }

        fun makeJarWithoutManifest(): File {
            val jar = Files.createTempFile("no-manifest-plugin", ".jar").toFile()
            ZipOutputStream(jar.outputStream()).use { it.closeEntry() }
            return jar
        }

        fun makeJarWithManifest(json: String): File {
            val jar = Files.createTempFile("with-manifest-plugin", ".jar").toFile()
            ZipOutputStream(jar.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("kuml-plugin.json"))
                zos.write(json.toByteArray())
                zos.closeEntry()
            }
            return jar
        }

        test("loadJar with JAR missing kuml-plugin.json throws PluginLoadException") {
            val jar = makeJarWithoutManifest()
            try {
                val ex =
                    shouldThrow<PluginLoadException> {
                        PluginLoader.loadJar(
                            jar = jar,
                            runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 28),
                            expectedSha256 = null,
                        )
                    }
                ex.message shouldContain "kuml-plugin.json"
            } finally {
                jar.delete()
            }
        }

        test("loadJar with invalid manifest JSON throws ManifestParseException (wrapped or direct)") {
            val jar = makeJarWithManifest("not valid json")
            try {
                shouldThrow<ManifestParseException> {
                    PluginLoader.loadJar(jar = jar, runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 28), expectedSha256 = null)
                }
            } finally {
                jar.delete()
            }
        }

        test("loadJar with version mismatch throws VersionMismatchException") {
            val json =
                """
                {
                  "schemaVersion": 1,
                  "id": "old-plugin",
                  "name": "Old Plugin",
                  "version": "1.0.0",
                  "kumlVersionRange": ">=1.0.0, <2.0.0",
                  "pluginApiVersion": "1.0",
                  "extensions": [{ "category": "theme", "implementation": "X", "id": "x" }]
                }
                """.trimIndent()
            val jar = makeJarWithManifest(json)
            try {
                val ex =
                    shouldThrow<VersionMismatchException> {
                        PluginLoader.loadJar(
                            jar = jar,
                            runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 28),
                            expectedSha256 = null,
                        )
                    }
                ex.pluginId shouldBe "old-plugin"
                ex.message shouldContain "requires kUML >=1.0.0, <2.0.0 but this is kUML 3.0.28"
            } finally {
                jar.delete()
            }
        }

        test("loadBuiltInsViaServiceLoader runs without exception even with empty ServiceLoader") {
            // This just confirms the method runs; no built-in providers may be on the classpath here
            val tmpDir = Files.createTempDirectory("kuml-plugin-loader-test")
            PluginScanPath.overrideUserPluginDirForTest(tmpDir)
            try {
                shouldNotThrowAny {
                    PluginLoader.load(runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 28))
                }
            } finally {
                PluginScanPath.clearTestOverride()
                tmpDir.toFile().deleteRecursively()
            }
        }
    })
