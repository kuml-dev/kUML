package dev.kuml.ai.acp

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

private fun Harness.readFile(
    path: String,
    extra: JsonObject.() -> Map<String, Any> = { emptyMap() },
): JsonObject =
    agent
        .agentRequest(
            method = "fs/read_text_file",
            params =
                buildJsonObject {
                    put("sessionId", "sess-1")
                    put("path", path)
                    JsonObject(emptyMap()).extra().forEach { (k, v) -> put(k, v as Int) }
                },
        ).get(10, TimeUnit.SECONDS)

private fun Harness.writeFile(
    path: String,
    content: String,
): JsonObject =
    agent
        .agentRequest(
            method = "fs/write_text_file",
            params =
                buildJsonObject {
                    put("sessionId", "sess-1")
                    put("path", path)
                    put("content", content)
                },
        ).get(10, TimeUnit.SECONDS)

private fun JsonObject.errorCode(): String? =
    this["error"]
        ?.jsonObject
        ?.get("code")
        ?.jsonPrimitive
        ?.content

class AcpFileAccessTest :
    FunSpec({
        test("read: valid file, line and limit are honoured") {
            runBlocking {
                val root = tempWorkspace()
                Files.writeString(root.resolve("a.txt"), "l1\nl2\nl3\nl4")
                Harness(root = root).use { h ->
                    h.session()
                    h
                        .readFile(path = root.resolve("a.txt").toString())["result"]!!
                        .jsonObject["content"]!!
                        .jsonPrimitive.content shouldBe
                        "l1\nl2\nl3\nl4"
                    h
                        .readFile(path = root.resolve("a.txt").toString()) { mapOf("line" to 2, "limit" to 2) }["result"]!!
                        .jsonObject["content"]!!
                        .jsonPrimitive.content shouldBe "l2\nl3"
                }
            }
        }

        test("read: outside the root fails and leaks nothing") {
            runBlocking {
                val root = tempWorkspace()
                val outside = Files.createTempDirectory("acp-out-").toRealPath()
                Files.writeString(outside.resolve("secret.txt"), "TOP-SECRET")
                Harness(root = root).use { h ->
                    h.session()
                    val r = h.readFile(path = outside.resolve("secret.txt").toString())
                    r.errorCode() shouldBe "-32602"
                    r.toString() shouldNotContain "TOP-SECRET"
                    r.toString() shouldNotContain outside.toString()
                }
            }
        }

        test("read: file above the size limit fails") {
            runBlocking {
                val root = tempWorkspace()
                Files.writeString(root.resolve("big.txt"), "x".repeat(2000))
                Harness(root = root, limits = AcpLimits(maxReadFileBytes = 1000)).use { h ->
                    h.session()
                    h.readFile(path = root.resolve("big.txt").toString()).errorCode() shouldBe "-32000"
                }
            }
        }

        test("read: unknown session is refused") {
            runBlocking {
                val root = tempWorkspace()
                Files.writeString(root.resolve("a.txt"), "x")
                Harness(root = root).use { h ->
                    h.session()
                    val r =
                        h.agent
                            .agentRequest(
                                method = "fs/read_text_file",
                                params =
                                    buildJsonObject {
                                        put("sessionId", "other")
                                        put("path", root.resolve("a.txt").toString())
                                    },
                            ).get(10, TimeUnit.SECONDS)
                    r.errorCode() shouldBe "-32602"
                }
            }
        }

        test("write: sink gets the proposal, disk is never touched, even on ACCEPTED") {
            runBlocking {
                val root = tempWorkspace()
                Files.writeString(root.resolve("a.txt"), "old")
                val seen = CopyOnWriteArrayList<AcpFileWriteProposal>()
                val sink =
                    AcpWriteProposalSink { p ->
                        seen.add(p)
                        WriteReviewDecision.ACCEPTED
                    }
                Harness(root = root, writeSink = sink).use { h ->
                    h.session()
                    val before = Files.readAllBytes(root.resolve("a.txt"))
                    val r = h.writeFile(path = root.resolve("a.txt").toString(), content = "new")
                    (r["error"] == null) shouldBe true
                    seen shouldHaveSize 1
                    seen[0].oldContent shouldBe "old"
                    seen[0].newContent shouldBe "new"
                    seen[0].relativePath shouldBe "a.txt"
                    Files.readAllBytes(root.resolve("a.txt")).contentEquals(before) shouldBe true

                    h.writeFile(path = root.resolve("fresh.txt").toString(), content = "x")
                    seen[1].oldContent shouldBe null
                    Files.exists(root.resolve("fresh.txt")) shouldBe false
                }
            }
        }

        test("write: default sink rejects") {
            runBlocking {
                val root = tempWorkspace()
                Harness(root = root).use { h ->
                    h.session()
                    h.writeFile(path = root.resolve("x.txt").toString(), content = "x").errorCode() shouldBe "-32000"
                    Files.exists(root.resolve("x.txt")) shouldBe false
                }
            }
        }

        test("write: sink timeout and sink exception become rejections") {
            runBlocking {
                val root = tempWorkspace()
                val slowLimits = AcpLimits(writeReviewTimeout = 300.milliseconds)
                Harness(root = root, limits = slowLimits, writeSink = { awaitCancellation() }).use { h ->
                    h.session()
                    h.writeFile(path = root.resolve("x.txt").toString(), content = "x").errorCode() shouldBe "-32000"
                }
                Harness(root = root, writeSink = { error("boom") }).use { h ->
                    h.session()
                    h.writeFile(path = root.resolve("x.txt").toString(), content = "x").errorCode() shouldBe "-32000"
                }
            }
        }

        test("write: escape path never reaches the sink; oversize content is refused") {
            runBlocking {
                val root = tempWorkspace()
                val calls = CopyOnWriteArrayList<Path>()
                val sink =
                    AcpWriteProposalSink { p ->
                        calls.add(p.path)
                        WriteReviewDecision.ACCEPTED
                    }
                Harness(root = root, limits = AcpLimits(maxWriteContentBytes = 10), writeSink = sink).use { h ->
                    h.session()
                    h.writeFile(path = "/etc/evil", content = "x").errorCode() shouldBe "-32602"
                    h.writeFile(path = "$root/../evil", content = "x").errorCode() shouldBe "-32602"
                    h.writeFile(path = root.resolve("big.txt").toString(), content = "y".repeat(100)).errorCode() shouldBe "-32000"
                    calls shouldHaveSize 0
                }
            }
        }
    })
