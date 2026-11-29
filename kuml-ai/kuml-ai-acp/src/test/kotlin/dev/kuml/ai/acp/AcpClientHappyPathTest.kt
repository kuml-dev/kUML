package dev.kuml.ai.acp

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

internal val javaBin: String = Path.of(System.getProperty("java.home"), "bin", "java").toString()

internal fun fakeAgentCommand(vararg args: String): List<String> {
    val cp = System.getProperty("acp.fake.classpath") ?: System.getProperty("java.class.path")
    return listOf(javaBin, "-cp", cp, "dev.kuml.ai.acp.FakeAgentMainKt") + args
}

class AcpClientHappyPathTest :
    FunSpec({
        test("in-process: handshake, session with MCP server, prompt streams updates") {
            runBlocking {
                withTimeout(30.seconds) {
                    val root = tempWorkspace()
                    Harness(root = root).use { h ->
                        h.client.initialize().protocolVersion shouldBe 1
                        val sid = h.client.newSession(listOf(kumlMcpServer(Path.of("/opt/kuml/bin/kuml-mcp"))))
                        sid shouldBe "sess-1"

                        val newParams = h.agent.lastParams("session/new")!!
                        newParams["cwd"]!!.jsonPrimitive.content shouldBe root.toString()
                        val server = newParams["mcpServers"]!!.jsonArray[0].jsonObject
                        server["name"]!!.jsonPrimitive.content shouldBe "kuml"
                        server["command"]!!.jsonPrimitive.content shouldBe "/opt/kuml/bin/kuml-mcp"

                        val initParams = h.agent.lastParams("initialize")!!
                        initParams["protocolVersion"]!!.jsonPrimitive.content shouldBe "1"
                        initParams["clientCapabilities"]!!.jsonObject["terminal"]!!.jsonPrimitive.content shouldBe "false"

                        h.client.prompt(sessionId = sid, text = "draw a class diagram") shouldBe "end_turn"
                        val updates =
                            h.client.updates
                                .take(4)
                                .toList()
                        updates.map { it::class.simpleName } shouldContainExactly
                            listOf("AgentMessageChunk", "ToolCall", "ToolCallUpdate", "Plan")
                        (updates[0] as AcpUpdate.AgentMessageChunk).text shouldBe "hello"
                        (updates[1] as AcpUpdate.ToolCall).title shouldBe "Read file"
                        (updates[3] as AcpUpdate.Plan).entries shouldContainExactly listOf("step one")
                    }
                }
            }
        }

        test("subprocess happy mode") {
            runBlocking {
                withTimeout(60.seconds) {
                    val root = tempWorkspace()
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val client =
                        AcpClient.launch(
                            config = AcpAgentConfig(command = fakeAgentCommand("happy"), workingDirectory = root),
                            parentScope = scope,
                        )
                    try {
                        client.initialize().protocolVersion shouldBe 1
                        val sid = client.newSession(emptyList())
                        client.prompt(sessionId = sid, text = "hi") shouldBe "end_turn"
                        client.updates
                            .take(4)
                            .toList()
                            .size shouldBe 4
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }
    })
