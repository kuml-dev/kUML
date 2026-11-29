package dev.kuml.ai.acp

import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Subprocess fake agent. args: mode [pidFile] [childPidFile].
 * Modes: happy, hang, oversize, garbage, exit-early, spawn-child, stop-reading
 * (answers initialize and session/new, then never reads stdin again and ignores EOF).
 */
fun main(args: Array<String>) {
    val mode = args.getOrElse(0) { "happy" }
    args.getOrNull(1)?.let { Files.writeString(Path.of(it), ProcessHandle.current().pid().toString()) }
    val agent = FakeAgent(input = System.`in`, output = System.out)
    when (mode) {
        "happy" -> agent.start().join()
        "hang" -> {
            agent.handler = { _, _ -> }
            agent.start()
            // Ignores stdin EOF on purpose: only destroy() can end it.
            Thread.sleep(Long.MAX_VALUE)
        }
        "oversize" -> {
            agent.handler = { a, _ ->
                val chunk = "x".repeat(64 * 1024)
                repeat(32) { a.sendRawNoNewline(chunk) }
            }
            agent.start()
            Thread.sleep(Long.MAX_VALUE)
        }
        "garbage" -> {
            agent.handler = { a, _ -> a.sendRaw("this is definitely not json") }
            agent.start().join()
        }
        "exit-early" -> {
            agent.handler = { _, _ -> exitProcess(3) }
            agent.start().join()
        }
        "spawn-child" -> {
            val child = ProcessBuilder("sleep", "600").start()
            args.getOrNull(2)?.let { Files.writeString(Path.of(it), child.pid().toString()) }
            agent.start().join()
        }
        "stop-reading" -> {
            val reader = java.io.BufferedReader(java.io.InputStreamReader(System.`in`, Charsets.UTF_8), 1)
            repeat(2) {
                val msg =
                    kotlinx.serialization.json.Json
                        .parseToJsonElement(reader.readLine())
                        .let { it as kotlinx.serialization.json.JsonObject }
                agent.defaultHandle(msg)
            }
            Thread.sleep(Long.MAX_VALUE)
        }
        else -> exitProcess(2)
    }
}

private fun FakeAgent.sendRawNoNewline(chunk: String) {
    // Bypasses framing on purpose (no trailing newline) to simulate an endless line.
    val out = System.out
    out.write(chunk.toByteArray(Charsets.UTF_8))
    out.flush()
}
