package dev.kuml.ai.acp

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private fun options(vararg kinds: Pair<String, String>) =
    buildJsonArray {
        kinds.forEach { (id, kind) ->
            add(
                buildJsonObject {
                    put("optionId", id)
                    put("name", id)
                    put("kind", kind)
                },
            )
        }
    }

/** Runs one permission round trip; returns the outcome object the agent received. */
private fun outcome(
    handler: AcpPermissionHandler,
    opts: kotlinx.serialization.json.JsonArray,
    permissionTimeout: kotlin.time.Duration = 5.seconds,
): JsonObject =
    runBlocking {
        withTimeout(30.seconds) {
            val limits = AcpLimits(permissionTimeout = permissionTimeout)
            Harness(root = tempWorkspace(), limits = limits, permissionHandler = handler).use { h ->
                h.session()
                val reply =
                    h.agent.agentRequest(
                        method = "session/request_permission",
                        params =
                            buildJsonObject {
                                put("sessionId", "sess-1")
                                put("toolCall", buildJsonObject { put("title", "Edit file") })
                                put("options", opts)
                            },
                    )
                reply.get(10, TimeUnit.SECONDS)["result"]!!.jsonObject["outcome"]!!.jsonObject
            }
        }
    }

class AcpPermissionTest :
    FunSpec({
        val standard = options("a1" to "allow_once", "r1" to "reject_once", "r2" to "reject_always")

        test("default handler denies by choosing reject_once") {
            val o = outcome(handler = DenyAllPermissionHandler, opts = standard)
            o["outcome"]!!.jsonPrimitive.content shouldBe "selected"
            o["optionId"]!!.jsonPrimitive.content shouldBe "r1"
        }

        test("no reject option leads to cancelled") {
            val o = outcome(handler = DenyAllPermissionHandler, opts = options("a1" to "allow_once"))
            o["outcome"]!!.jsonPrimitive.content shouldBe "cancelled"
        }

        test("throwing handler is a deny") {
            val o = outcome(handler = { error("boom") }, opts = standard)
            o["optionId"]!!.jsonPrimitive.content shouldBe "r1"
        }

        test("hanging handler is a deny after the permission timeout") {
            val o = outcome(handler = { awaitCancellation() }, opts = standard, permissionTimeout = 300.milliseconds)
            o["optionId"]!!.jsonPrimitive.content shouldBe "r1"
        }

        test("allow with unknown option id is a deny") {
            val o = outcome(handler = { AcpPermissionDecision.Allow("nope") }, opts = standard)
            o["optionId"]!!.jsonPrimitive.content shouldBe "r1"
        }

        test("allow on a reject option is a deny") {
            val o = outcome(handler = { AcpPermissionDecision.Allow("r2") }, opts = standard)
            o["optionId"]!!.jsonPrimitive.content shouldBe "r1"
        }

        test("valid allow selects the allow option") {
            val o = outcome(handler = { AcpPermissionDecision.Allow("a1") }, opts = standard)
            o["outcome"]!!.jsonPrimitive.contentOrNull shouldBe "selected"
            o["optionId"]!!.jsonPrimitive.content shouldBe "a1"
        }

        test("terminal methods are not offered") {
            runBlocking {
                Harness(root = tempWorkspace()).use { h ->
                    h.session()
                    val r = h.agent.agentRequest(method = "terminal/create", params = buildJsonObject { put("sessionId", "sess-1") })
                    r
                        .get(10, TimeUnit.SECONDS)["error"]!!
                        .jsonObject["code"]!!
                        .jsonPrimitive.content shouldBe "-32601"
                }
            }
        }
    })
