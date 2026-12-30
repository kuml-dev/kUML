package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import com.sun.net.httpserver.HttpServer
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.registry.PluginRelease
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest

private const val URL = "https://example.com/releases/p-1.2.0.jar"

class PluginReleaseEntryCommandTest :
    FunSpec({
        lateinit var dir: File

        beforeEach {
            dir =
                java.nio.file.Files
                    .createTempDirectory("kuml-release-entry-")
                    .toFile()
        }
        afterEach { dir.deleteRecursively() }

        fun jar(manifest: ByteArray): File =
            File(dir, "p.jar").apply { writeBytes(jarBytes(entries = canaryClassEntries() + ("kuml-plugin.json" to manifest))) }

        fun entry(
            file: File,
            url: String = URL,
        ) = PluginReleaseEntryCommand().test(listOf(file.absolutePath, "--url", url))

        test("prints exactly one release as JSON, with hash and size of the file") {
            val file = jar(manifestJson("permissions" to """["fs.read","fs.read"]"""))
            val runs = canaryRuns()

            val result = entry(file)

            withClue(result.output) { result.statusCode shouldBe 0 }
            val release = Json.decodeFromString(PluginRelease.serializer(), result.stdout)
            release shouldBe
                PluginRelease(
                    version = "1.2.0",
                    pluginApiVersion = "1.0",
                    url = URL,
                    sha256 =
                        MessageDigest
                            .getInstance("SHA-256")
                            .digest(file.readBytes())
                            .joinToString("") { "%02x".format(it) },
                    size = file.length(),
                    permissions = listOf("fs.read"),
                )
            result.stdout shouldNotContain "kumlVersionRange"
            result.stderr shouldContain "Plugin id: dev.kuml.test.plugin"
            result.stderr shouldContain "was not fetched"
            canaryRuns() shouldBe runs
        }

        test("a range that starts after 0.60.0 is fine, also if this kUML is older") {
            val result = entry(jar(manifestJson("kumlVersionRange" to "\">=999.0.0\"")))

            result.statusCode shouldBe 0
            Json.decodeFromString(PluginRelease.serializer(), result.stdout).kumlVersionRange shouldBe ">=999.0.0"
            result.stderr shouldContain "would not install it"
        }

        test("every broken rule ends with exit code 5 and nothing on stdout") {
            val cases =
                mapOf(
                    manifestJson("kumlVersionRange" to "\">=0.12.0\"") to "does not exclude kUML 0.60.0",
                    manifestJson("kumlVersionRange" to "\"^1\"") to "not a valid range",
                    manifestJson("permissions" to null) to "\"permissions\"",
                    manifestJson("permissions" to """["root"]""") to "\"permissions\"",
                    manifestJson("pluginApiVersion" to null) to "has no \"pluginApiVersion\"",
                    manifestJson("pluginApiVersion" to "1.0") to "\"pluginApiVersion\"",
                    manifestJson("version" to "\"1.2.0-rc.1\"") to "not a plain X.Y.Z",
                    manifestJson("id" to "\"Upper.Case\"") to "cannot be installed by id",
                    manifestJson("id" to "\"a.jar\"") to "cannot be installed by id",
                    manifestJson("name" to "null") to "has null in \"name\"",
                    manifestJson("name" to "word") to "not valid UTF-8 JSON",
                    manifestJson("name" to "\"N\nM\"") to "not valid UTF-8 JSON",
                    manifestJson("name" to "\"N\\\"\tM\"") to "not valid UTF-8 JSON",
                    manifestJson("licenseSpdx" to "\"MI\tT\"") to "not valid UTF-8 JSON",
                    manifestJson("name" to "\"P\"\u000c") to "not valid UTF-8 JSON",
                    manifestJson("schemaVersion" to "\"1\"") to "\"schemaVersion\"",
                    manifestJson("extensions" to "[]") to "\"extensions\"",
                    byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + manifestJson() to "byte order mark",
                    byteArrayOf(0x22, 0xc3.toByte(), 0x22) to "not valid UTF-8 JSON",
                    "[]".toByteArray() to "not a JSON object",
                    ("[".repeat(200_000) + "]".repeat(200_000)).toByteArray() to "kuml-plugin.json",
                )
            cases.forEach { (manifest, message) ->
                withClue(message) {
                    val result = entry(jar(manifest))
                    result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
                    result.stdout shouldBe ""
                    result.stderr shouldContain message
                    result.stderr shouldContain "Fix: "
                }
            }
        }

        test("tabs and line breaks between the values and escaped ones in strings are fine") {
            val result = entry(jar(manifestJson("name" to "\r\n\t\"a\\\\\\\"b\\n\\t\"\r\n")))

            withClue(result.output) { result.statusCode shouldBe 0 }
        }

        test("all problems are reported at once, a broken JAR and a bad URL included") {
            val result = entry(jar(manifestJson("permissions" to null, "pluginApiVersion" to null)), url = "http://x/p.jar")

            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.stderr shouldContain "--url is not allowed"
            result.stderr shouldContain "permissions"
            result.stderr shouldContain "pluginApiVersion"

            val broken = File(dir, "broken.jar").apply { writeText("not a zip at all, but long enough") }
            val other = entry(broken, url = "https://x.dev/p.jar?token=1")
            other.stderr shouldContain "--url is not allowed"
            other.stderr shouldContain "not an acceptable JAR"
        }

        test("text of the manifest cannot inject control sequences") {
            val result = entry(jar(manifestJson("id" to "\"x\\u001b[2J\"")))

            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.stderr.none { it == 0x1b.toChar() } shouldBe true
        }

        test("a missing file and a missing --url are usage errors") {
            PluginReleaseEntryCommand().test(listOf(File(dir, "no.jar").absolutePath, "--url", URL)).statusCode shouldBe 1
            PluginReleaseEntryCommand().test(listOf(jar(manifestJson()).absolutePath)).statusCode shouldBe 1
        }

        test("the printed release can be read by the registry client") {
            val release = entry(jar(manifestJson("kumlVersionRange" to "\">=0.61.0\""))).stdout
            val index =
                """{"schemaVersion":1,"plugins":[{"id":"dev.kuml.test.plugin","category":"theme","name":"P",""" +
                    """"version":"1.2.0","manifest":"m","downloads":"d","releases":[$release]}]}"""
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/plugins/index.json") { exchange ->
                val body = index.toByteArray()
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            server.start()
            try {
                val read = LoopbackRegistryClient(server.address.port).fetchIndex()

                read.warnings shouldBe emptyList()
                read.plugins
                    .single()
                    .releases
                    .single()
                    .url shouldBe URL
            } finally {
                server.stop(0)
            }
        }
    })
