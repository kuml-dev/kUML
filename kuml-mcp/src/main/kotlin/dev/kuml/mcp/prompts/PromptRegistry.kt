package dev.kuml.mcp.prompts

import dev.kuml.mcp.McpContent
import dev.kuml.mcp.McpGetPromptResult
import dev.kuml.mcp.McpPromptArgument
import dev.kuml.mcp.McpPromptDescriptor
import dev.kuml.mcp.McpPromptMessage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Registry of the MCP prompts: the kUML syntax primers of the GCR benchmark.
 *
 * The primer texts are not maintained here. They live in `research/gcr-benchmark/primers/kuml/`
 * (also read by the benchmark scripts) and are bundled as classpath resources under
 * `prompts/primers/` by `:kuml-mcp:processResources`. They are served byte for byte: changing a
 * file changes both the measured text and the product.
 *
 * Client input never selects a resource path (it comes from the fixed spec list only), is never
 * logged, and the `task` text is never echoed in an error message.
 */
internal object PromptRegistry {
    internal const val ARG_TASK: String = "task"
    internal const val MAX_TASK_LENGTH: Int = 4_000

    private const val MAX_ECHO_LENGTH = 100

    private data class PromptSpec(
        val name: String,
        val family: String,
        val description: String,
    )

    private val specs: List<PromptSpec> =
        listOf(
            spec(name = "uml-class-diagram", family = "ClassDiagram", subject = "UML class diagrams"),
            spec(name = "uml-sequence-diagram", family = "SequenceDiagram", subject = "UML sequence diagrams"),
            spec(name = "c4-container-diagram", family = "C4", subject = "C4 container diagrams"),
            spec(name = "sysml2-bdd", family = "SysML2", subject = "SysML 2 block definition diagrams"),
        )

    internal val descriptors: List<McpPromptDescriptor> =
        specs.map { spec ->
            McpPromptDescriptor(
                name = spec.name,
                description = spec.description,
                arguments =
                    listOf(
                        McpPromptArgument(
                            name = ARG_TASK,
                            description =
                                "What the diagram should show. Appended to the primer. " +
                                    "At most $MAX_TASK_LENGTH characters.",
                            required = false,
                        ),
                    ),
            )
        }

    /**
     * Builds the result of `prompts/get` for the prompt [name].
     * @throws McpPromptException if [name] is unknown or [arguments] are invalid
     */
    internal fun get(
        name: String,
        arguments: JsonObject,
    ): McpGetPromptResult {
        val spec =
            specs.firstOrNull { it.name == name }
                ?: throw McpPromptException(
                    "Unknown prompt: '${shorten(name)}'. Valid prompts: ${specs.joinToString { it.name }}",
                )
        val task = taskOf(arguments)
        val primer = readPrimer(spec.family)
        val text = if (task == null) primer else "$primer\n\nTask:\n$task"
        return McpGetPromptResult(
            description = spec.description,
            messages = listOf(McpPromptMessage(role = "user", content = McpContent(type = "text", text = text))),
        )
    }

    private fun spec(
        name: String,
        family: String,
        subject: String,
    ): PromptSpec =
        PromptSpec(
            name = name,
            family = family,
            description = "Syntax primer used for $subject in kUML's GCR benchmark. Check the result with kuml.validate.",
        )

    /** Returns the validated `task` argument, or `null` when none was given. */
    private fun taskOf(arguments: JsonObject): String? {
        val unknown = arguments.keys.firstOrNull { it != ARG_TASK }
        if (unknown != null) {
            throw McpPromptException("Unknown argument: '${shorten(unknown)}'. Valid arguments: $ARG_TASK")
        }
        val raw = arguments[ARG_TASK] ?: return null
        val task =
            (raw as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw McpPromptException("Argument '$ARG_TASK' must be a string")
        if (task.isBlank()) throw McpPromptException("Argument '$ARG_TASK' must not be blank")
        if (task.length > MAX_TASK_LENGTH) {
            throw McpPromptException("Argument '$ARG_TASK' must be at most $MAX_TASK_LENGTH characters")
        }
        return task
    }

    private fun readPrimer(family: String): String {
        val path = "/prompts/primers/$family.txt"
        val stream = checkNotNull(PromptRegistry::class.java.getResourceAsStream(path)) { "Missing bundled resource: $path" }
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun shorten(value: String): String = if (value.length <= MAX_ECHO_LENGTH) value else value.take(MAX_ECHO_LENGTH) + "..."
}

/** Invalid `prompts/get` input; the message is sent to the client with code -32602. */
internal class McpPromptException(
    message: String,
) : RuntimeException(message)
