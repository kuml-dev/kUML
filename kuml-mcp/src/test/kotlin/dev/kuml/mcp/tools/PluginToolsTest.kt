package dev.kuml.mcp.tools

import dev.kuml.mcp.McpVersion
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files

private val RUNTIME = PluginVersion(major = 1, minor = 0, patch = 0)

private fun McpTool.run(arguments: JsonObject = JsonObject(emptyMap())): String = call(arguments).single().text!!

private fun McpTool.json(arguments: JsonObject = JsonObject(emptyMap())): JsonObject = Json.parseToJsonElement(run(arguments)).jsonObject

private fun args(
    name: String,
    value: String,
): JsonObject = buildJsonObject { put(name, value) }

private fun JsonObject.string(name: String): String? = this[name]?.jsonPrimitive?.content

private fun JsonObject.objects(name: String): List<JsonObject> = (this[name] as JsonArray).map { it.jsonObject }

private fun JsonObject.codes(): List<String> = objects("warnings").map { it.string("code")!! }

class PluginToolsTest :
    FunSpec({
        lateinit var dir: File

        beforeEach { dir = Files.createTempDirectory("kuml-mcp-plugin-tools-").toFile() }
        afterEach { dir.deleteRecursively() }

        fun context(
            runtime: PluginVersion? = RUNTIME,
            index: () -> PluginRegistryIndex = { error("the registry must not be fetched") },
        ) = PluginToolContext(fetchIndex = index, scanDirs = { listOf(dir.toPath()) }, runtimeVersion = { runtime })

        fun install(
            id: String,
            manifest: String = pluginManifest(id = id),
        ) = record(dir = dir, jars = arrayOf(pluginJar(dir = dir, fileName = "$id.jar", manifest = manifest)))

        test("the build carries a readable kUML version") {
            McpVersion.current.shouldNotBeNull()
        }

        // ── list ──────────────────────────────────────────────────────────────

        test("list shows installed plugins, their local warnings and unusable JARs") {
            install("a.clean")
            pluginJar(dir = dir, fileName = "b.jar", manifest = pluginManifest(id = "b.unrecorded"))
            File(dir, "z.jar").writeText("not a zip")

            val result = PluginListTool(context()).json()

            result.string("total") shouldBe "2"
            result.string("truncated") shouldBe "false"
            result.string("notice").shouldNotBeNull()
            val (clean, unrecorded) = result.objects("plugins")
            clean.string("file") shouldBe "a.clean.jar"
            clean.string("registry") shouldBe "not_checked"
            // Adopted: no signature was checked.
            clean.codes() shouldBe listOf("SIGNATURE_NOT_CHECKED")
            unrecorded.codes() shouldBe listOf("LOCAL_NOT_LOADABLE")
            result.objects("unusableJars").single().string("file") shouldBe "z.jar"
            result.toString() shouldNotContain dir.name
        }

        test("list is capped") {
            repeat(51) { pluginJar(dir = dir, fileName = "p$it.jar", manifest = pluginManifest(id = "p.n$it")) }
            repeat(21) { File(dir, "x$it.jar").writeText("x") }

            val result = PluginListTool(context()).json()

            result.objects("plugins").size shouldBe 50
            result.objects("unusableJars").size shouldBe 20
            result.string("total") shouldBe "51"
            result.string("truncated") shouldBe "true"
        }

        // ── info ──────────────────────────────────────────────────────────────

        test("info combines the local files and the registry") {
            install("a.b", pluginManifest(id = "a.b", permissions = "\"fs.read\""))
            val index = registryIndex(registryEntry(id = "a.b", extra = ",\"downloadCount\":7,\"rating\":4.5,\"ratingCount\":2"))

            val result = PluginInfoTool(context { index }).json(args(name = "id", value = "a.b"))

            result.string("registry") shouldBe "checked"
            result.string("permissionsEnforced") shouldBe "false"
            (result["declaredPermissions"] as JsonArray).map { it.jsonPrimitive.content } shouldBe listOf("fs.read")
            result["install"]!!.jsonObject.string("signature") shouldBe "not-checked"
            result.string("downloads") shouldBe "7"
            result.string("rating") shouldBe "4.5"
            result.codes() shouldBe listOf("SIGNATURE_NOT_CHECKED", "REGISTRY_NO_RELEASE")
        }

        test("info without a registry is a normal result") {
            install("a.b")
            val tool = PluginInfoTool(context { throw PluginRegistryException(message = "offline") })

            val result = tool.json(args(name = "id", value = "a.b"))

            result.string("registry") shouldBe "unavailable"
            result["downloads"].shouldBeNull()
        }

        test("info rejects what is not an installed plugin and does not repeat the input") {
            val tool = PluginInfoTool(context { registryIndex() })
            listOf(
                args(name = "id", value = "qqzz.absent"),
                args(name = "id", value = "q".repeat(201)),
                buildJsonObject { put("id", 5) },
                JsonObject(emptyMap()),
            ).forEach { arguments ->
                withClue(arguments) {
                    val message = shouldThrow<McpToolException> { tool.call(arguments) }.message!!
                    message shouldNotContain "qqzz"
                    message shouldNotContain "qqqq"
                }
            }
        }

        test("a failure of the host is reported with a fixed text") {
            install("a.b")
            val tool = PluginInfoTool(context { throw IllegalStateException("${dir.absolutePath}/secret") })

            shouldThrow<McpToolException> { tool.call(args(name = "id", value = "a.b")) }.message shouldBe
                "The plugin information could not be read."
        }

        test("hostile text is neutralised and no path or URL appears") {
            install("a.b", pluginManifest(id = "a.b", name = "x\\u001b[31m\\u202e" + "n".repeat(500)))
            val index = registryIndex(registryEntry(id = "a.b", extra = ",\"homepage\":\"https://qqzz.example\""))

            val output = PluginInfoTool(context { index }).run(args(name = "id", value = "a.b"))

            val name = Json.parseToJsonElement(output).jsonObject.string("name")!!
            (name.length <= 80) shouldBe true
            name.none { it == '\u001b' || it == '\u202e' } shouldBe true
            output shouldNotContain "qqzz"
            output shouldNotContain dir.absolutePath
        }

        test("without a kUML version an undeclared range is still checked") {
            install("a.b")
            PluginInfoTool(
                context(runtime = null) { registryIndex() },
            ).json(args(name = "id", value = "a.b")).string("versionRangeChecked") shouldBe
                "true"
        }

        // ── search ────────────────────────────────────────────────────────────

        test("search sorts by name, keeps the first entry of an id and counts skipped entries") {
            val index =
                registryIndex(
                    registryEntry(id = "z.z", name = "Alpha"),
                    registryEntry(id = "a.a", name = "beta"),
                    registryEntry(id = "a.a", name = "gamma"),
                    "17",
                )

            val result = PluginSearchTool(context { index }).json()

            result.objects("plugins").map { it.string("id") } shouldBe listOf("z.z", "a.a")
            result.string("total") shouldBe "2"
            result.string("returned") shouldBe "2"
            result.string("skippedEntries") shouldBe "1"
            result.objects("plugins")[1].codes() shouldBe listOf("REGISTRY_DUPLICATE_ID", "REGISTRY_NO_RELEASE")
        }

        test("search takes the limit as number or string and rejects the rest") {
            val index = registryIndex(*Array(25) { registryEntry(id = "p.n$it", name = "n$it") })
            val tool = PluginSearchTool(context { index })

            tool.json().string("returned") shouldBe "10"
            tool.json(buildJsonObject { put("limit", 20) }).string("returned") shouldBe "20"
            tool.json(args(name = "limit", value = "3")).string("returned") shouldBe "3"
            tool.json(args(name = "limit", value = "3")).string("truncated") shouldBe "true"
            listOf(
                JsonPrimitive(0),
                JsonPrimitive(21),
                JsonPrimitive(1.5),
                JsonPrimitive(true),
                JsonPrimitive("qqzz"),
                JsonArray(emptyList()),
            ).forEach { limit ->
                withClue(limit) {
                    val arguments = JsonObject(mapOf("limit" to limit))
                    shouldThrow<McpToolException> { tool.call(arguments) }.message!! shouldNotContain "qqzz"
                }
            }
        }

        test("search filters by query and category and bounds both") {
            val index = registryIndex(registryEntry(id = "a.theme", name = "Alpha"), registryEntry(id = "b.other", name = "Beta"))
            val tool = PluginSearchTool(context { index })

            tool.json(args(name = "query", value = "alp")).string("total") shouldBe "1"
            tool.json(args(name = "category", value = "THEME")).string("total") shouldBe "2"
            tool.json(args(name = "category", value = "layout")).string("total") shouldBe "0"
            shouldThrow<McpToolException> { tool.call(args(name = "query", value = "q".repeat(101))) }
            shouldThrow<McpToolException> { tool.call(args(name = "category", value = "q".repeat(101))) }
        }

        test("search takes the permissions from the release that would be installed") {
            fun release(
                version: String,
                permission: String,
                api: String,
            ) = """{"version":"$version","pluginApiVersion":"$api","url":"https://x.dev/p.jar","sha256":"0","size":1,""" +
                """"permissions":["$permission"]}"""
            val releases = ",\"releases\":[${release("1.0.0", "fs.read", "1.0")},${release("2.0.0", "process.exec", "7.0")}]"
            val index = registryIndex(registryEntry(id = "a.b", extra = releases))

            val plugin = PluginSearchTool(context { index }).json().objects("plugins").single()

            plugin["declaredPermissions"]!!.jsonArray.map { it.jsonPrimitive.content } shouldBe listOf("fs.read")
        }

        test("search without a registry is a tool error") {
            val tool = PluginSearchTool(context { throw PluginRegistryException(message = "qqzz") })

            shouldThrow<McpToolException> { tool.call(JsonObject(emptyMap())) }.message shouldBe
                "The plugin registry could not be loaded. Nothing is known about available plugins."
        }
    })
