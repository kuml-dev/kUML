package dev.kuml.mcp.uibench

import dev.kuml.llm.anthropic.AnthropicBackend
import java.io.File
import kotlin.system.exitProcess

/**
 * Entry point of the optional live run (`./gradlew :kuml-mcp:uiBench`). Runs in its own process, never inside the
 * MCP stdio server, so printing is allowed here and only here. The API key comes from `ANTHROPIC_API_KEY`.
 */
internal fun main(args: Array<String>) {
    val key = System.getenv("ANTHROPIC_API_KEY")?.takeIf { it.isNotBlank() }
    if (key == null) {
        System.err.println("uiBench is not configured: set ANTHROPIC_API_KEY in the environment (it is never taken from arguments).")
        exitProcess(2)
    }
    val options =
        args
            .toList()
            .chunked(2)
            .filter { it.size == 2 }
            .associate { it[0] to it[1] }
    val model = options["--model"] ?: error("--model <id> is required")
    val out = File(options["--out"] ?: "build/ui-bench")
    val repairRounds = options["--repair-rounds"]?.toIntOrNull() ?: UiBenchRunner.MAX_REPAIR_ROUNDS
    val backend = AnthropicBackend(apiKey = key, modelId = model, maxTokens = 4096, timeoutSeconds = 120L)
    val report =
        UiBenchRunner.run(
            tasks = UiBenchCorpus.load(),
            backend = backend,
            checker = McpScriptChecker,
            maxRepairRounds = repairRounds,
            secrets = listOf(key),
        )
    out.mkdirs()
    File(out, "report.json").writeText(SecretRedactor.redact(text = report.toJson(), secrets = listOf(key)))
    File(out, "report.md").writeText(SecretRedactor.redact(text = report.toMarkdown(), secrets = listOf(key)))
    println(SecretRedactor.redact(text = report.toMarkdown(), secrets = listOf(key)))
}
