package dev.kuml.plugin.loader.manifest

import dev.kuml.plugin.loader.error.ManifestParseException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class PluginManifestParserTest :
    FunSpec({

        val minimalJson =
            """
            {
              "schemaVersion": 1,
              "id": "com.example.my-plugin",
              "name": "My Plugin",
              "version": "1.0.0",
              "kumlVersionRange": ">=3.0.0",
              "extensions": [
                { "category": "theme", "implementation": "com.example.MyThemePlugin", "id": "my-theme" }
              ]
            }
            """.trimIndent()

        test("parses a valid minimal JSON manifest") {
            val manifest = PluginManifestParser.parse(minimalJson)
            manifest.id shouldBe "com.example.my-plugin"
            manifest.name shouldBe "My Plugin"
            manifest.version shouldBe "1.0.0"
            manifest.kumlVersionRange shouldBe ">=3.0.0"
            manifest.extensions.size shouldBe 1
            manifest.extensions[0].category shouldBe "theme"
            manifest.extensions[0].implementation shouldBe "com.example.MyThemePlugin"
            manifest.extensions[0].id shouldBe "my-theme"
        }

        test("optional fields have correct defaults") {
            val manifest = PluginManifestParser.parse(minimalJson)
            manifest.schemaVersion shouldBe 1
            manifest.permissions shouldBe emptyList()
            manifest.maintainer shouldBe ""
            manifest.homepage shouldBe ""
            manifest.licenseSpdx shouldBe "Apache-2.0"
            manifest.signature shouldBe null
        }

        test("unknown JSON keys are ignored (forward compatibility)") {
            val json = minimalJson.replace("}", """, "unknownFutureKey": "ignored" }""")
            val manifest = PluginManifestParser.parse(json)
            manifest.id shouldBe "com.example.my-plugin"
        }

        test("schemaVersion != 1 throws ManifestParseException") {
            val json = minimalJson.replace(""""schemaVersion": 1""", """"schemaVersion": 2""")
            val ex = shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
            ex.message shouldContain "Unsupported schema version"
            ex.message shouldContain "2"
        }

        test("blank id throws ManifestParseException") {
            val json = minimalJson.replace(""""id": "com.example.my-plugin"""", """"id": "  """")
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
                .message shouldContain "'id'"
        }

        test("blank name throws ManifestParseException") {
            val json = minimalJson.replace(""""name": "My Plugin"""", """"name": "  """")
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
                .message shouldContain "'name'"
        }

        test("empty extensions array throws ManifestParseException") {
            val json =
                """
                {
                  "schemaVersion": 1,
                  "id": "com.example.my-plugin",
                  "name": "My Plugin",
                  "version": "1.0.0",
                  "kumlVersionRange": ">=3.0.0",
                  "extensions": []
                }
                """.trimIndent()
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
                .message shouldContain "'extensions'"
        }

        test("invalid extension category throws ManifestParseException") {
            val json = minimalJson.replace(""""category": "theme"""", """"category": "paint"""")
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
                .message shouldContain "paint"
        }

        test("blank implementation in extension throws ManifestParseException") {
            val json = minimalJson.replace(""""implementation": "com.example.MyThemePlugin"""", """"implementation": "  """")
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
                .message shouldContain "'implementation'"
        }

        test("blank extension id throws ManifestParseException") {
            val json = minimalJson.replace(""""id": "my-theme"""", """"id": "  """")
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(json) }
                .message shouldContain "Extension entry 'id'"
        }

        test("invalid JSON throws ManifestParseException") {
            shouldThrow<ManifestParseException> { PluginManifestParser.parse("not valid json {{{{") }
        }

        test("permissions list is parsed correctly") {
            val json =
                minimalJson.replace(
                    """"kumlVersionRange": ">=3.0.0"""",
                    """"kumlVersionRange": ">=3.0.0", "permissions": ["FS_READ", "NETWORK_HTTP"]""",
                )
            val manifest = PluginManifestParser.parse(json)
            manifest.permissions shouldBe listOf("FS_READ", "NETWORK_HTTP")
        }

        test("all optional fields are parsed when present") {
            val json =
                minimalJson.replace(
                    """"kumlVersionRange": ">=3.0.0"""",
                    """
                    "kumlVersionRange": ">=3.0.0",
                    "maintainer": "Alice",
                    "homepage": "https://example.com",
                    "licenseSpdx": "MIT",
                    "signature": "abc123"
                    """.trimIndent(),
                )
            val manifest = PluginManifestParser.parse(json)
            manifest.maintainer shouldBe "Alice"
            manifest.homepage shouldBe "https://example.com"
            manifest.licenseSpdx shouldBe "MIT"
            manifest.signature shouldBe "abc123"
        }

        fun withRange(range: String) = minimalJson.replace(""""kumlVersionRange": ">=3.0.0"""", """"kumlVersionRange": "$range"""")

        test("invalid kumlVersionRange throws ManifestParseException") {
            listOf(">=3.x", "==1.0", "3.0.0", "[1.0,)").forEach { range ->
                shouldThrow<ManifestParseException> { PluginManifestParser.parse(withRange(range)) }
                    .message shouldContain "'kumlVersionRange' is invalid"
            }
        }

        test("half-open kumlVersionRange is accepted") {
            PluginManifestParser.parse(withRange("[3.0.27,4.0.0)")).kumlVersionRange shouldBe "[3.0.27,4.0.0)"
        }

        fun withApiVersion(value: String) =
            minimalJson.replace(""""kumlVersionRange": ">=3.0.0"""", """"kumlVersionRange": ">=3.0.0", "pluginApiVersion": $value""")

        test("pluginApiVersion is parsed") {
            PluginManifestParser.parse(withApiVersion("\"1.0\"")).pluginApiVersion shouldBe "1.0"
        }

        test("a missing or null pluginApiVersion is parsable") {
            PluginManifestParser.parse(minimalJson).pluginApiVersion shouldBe null
            PluginManifestParser.parse(withApiVersion("null")).pluginApiVersion shouldBe null
        }

        test("a malformed pluginApiVersion throws ManifestParseException") {
            listOf("\"\"", "\"1\"", "\"1.0.0\"", "\"01.0\"", "\"x\"", "\" 1.0\"", "1.0", "1").forEach { value ->
                shouldThrow<ManifestParseException> { PluginManifestParser.parse(withApiVersion(value)) }
            }
        }

        test("a malformed pluginApiVersion is not echoed raw") {
            val message =
                shouldThrow<ManifestParseException> {
                    PluginManifestParser.parse(withApiVersion("\"\\u001b[2J" + "x".repeat(500) + "TAIL\""))
                }.message.orEmpty()
            message shouldContain "'pluginApiVersion' is invalid"
            message shouldNotContain 0x1b.toChar().toString()
            message shouldNotContain "TAIL"
        }

        test("a manifest without kumlVersionRange is valid, an empty one is not") {
            val without = minimalJson.lineSequence().filterNot { "kumlVersionRange" in it }.joinToString("\n")
            PluginManifestParser.parse(without).kumlVersionRange shouldBe null
            shouldThrow<ManifestParseException> { PluginManifestParser.parse(withRange("")) }
                .message shouldContain "'kumlVersionRange' must not be blank"
        }

        test("control characters and overlong input are not echoed raw") {
            val message =
                shouldThrow<ManifestParseException> {
                    PluginManifestParser.parse(withRange("\\u001b[2J\\u202e" + "x".repeat(500) + "TAIL"))
                }.message.orEmpty()
            message shouldNotContain 0x1b.toChar().toString()
            message shouldNotContain 0x202e.toChar().toString()
            message shouldNotContain "TAIL"
        }

        test("id and category are sanitised in messages") {
            val message =
                shouldThrow<ManifestParseException> {
                    PluginManifestParser.parse(
                        minimalJson
                            .replace("com.example.my-plugin", "evil\\u001b")
                            .replace(""""category": "theme"""", """"category": "paint\u202e""""),
                    )
                }.message.orEmpty()
            message shouldContain "paint?"
            message shouldContain "evil?"
        }
    })
