package dev.kuml.mcp.tools

import dev.kuml.plugin.loader.scan.PluginScanPath
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

private const val CANARY_PROPERTY = "kuml.mcp.plugin.canary"

/** Packed into a plugin JAR: counts every time its code runs. */
internal class PluginCanary {
    init {
        count()
    }

    companion object {
        init {
            count()
        }

        private fun count() {
            System.setProperty(CANARY_PROPERTY, (System.getProperty(CANARY_PROPERTY, "0").toInt() + 1).toString())
        }
    }
}

private fun snapshot(dir: File): List<String> =
    dir
        .listFiles()!!
        .sortedBy { it.name }
        .map { file ->
            val sha = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
            "${file.name} $sha ${file.lastModified()}"
        }

class PluginToolsReadOnlyTest :
    FunSpec({
        test("the three tools run no plugin code and change nothing in the plugin directories") {
            val user = Files.createTempDirectory("kuml-mcp-readonly-user-").toFile()
            val system = Files.createTempDirectory("kuml-mcp-readonly-system-").toFile()
            try {
                PluginScanPath.overrideUserPluginDirForTest(user.toPath())
                PluginScanPath.overrideSystemPluginDirForTest(system.toPath())
                val classes =
                    listOf("PluginCanary", "PluginCanary\$Companion").associate { name ->
                        val path = "dev/kuml/mcp/tools/$name.class"
                        path to javaClass.classLoader.getResourceAsStream(path)!!.use { it.readBytes() }
                    }
                listOf(user to "user.canary", system to "system.canary").forEach { (dir, id) ->
                    val manifest = pluginManifest(id = id, implementation = "dev.kuml.mcp.tools.PluginCanary")
                    record(dir = dir, jars = arrayOf(pluginJar(dir = dir, fileName = "$id.jar", manifest = manifest, classes = classes)))
                }
                System.clearProperty(CANARY_PROPERTY)
                val before = snapshot(user) + snapshot(system)

                var fetched = 0
                val index = registryIndex(registryEntry(id = "user.canary"))
                val context =
                    PluginToolContext(
                        fetchIndex = {
                            fetched++
                            index
                        },
                    )
                PluginListTool(context).call(JsonObject(emptyMap()))
                fetched shouldBe 0
                PluginInfoTool(context).call(buildJsonObject { put("id", "user.canary") })
                PluginInfoTool(context).call(buildJsonObject { put("id", "system.canary") })
                PluginSearchTool(context).call(JsonObject(emptyMap()))

                System.getProperty(CANARY_PROPERTY) shouldBe null
                snapshot(user) + snapshot(system) shouldBe before
                File(user, ".installed-plugins.lock").exists() shouldBe false
                File(system, ".installed-plugins.lock").exists() shouldBe false
            } finally {
                PluginScanPath.clearTestOverride()
                System.clearProperty(CANARY_PROPERTY)
                user.deleteRecursively()
                system.deleteRecursively()
            }
        }
    })
