package dev.kuml.ai.acp.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal val AcpJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

internal const val ACP_PROTOCOL_VERSION: Int = 1

@Serializable
internal data class FsCapabilities(
    val readTextFile: Boolean,
    val writeTextFile: Boolean,
)

@Serializable
internal data class ClientCapabilities(
    val fs: FsCapabilities,
    val terminal: Boolean,
)

@Serializable
internal data class InitializeParams(
    val protocolVersion: Int,
    val clientCapabilities: ClientCapabilities,
)

@Serializable
internal data class InitializeResultDto(
    val protocolVersion: Int,
    val agentCapabilities: JsonObject? = null,
    val authMethods: JsonArray? = null,
)

@Serializable
internal data class EnvVariable(
    val name: String,
    val value: String,
)

@Serializable
internal data class McpServerDto(
    val name: String,
    val command: String,
    val args: List<String>,
    val env: List<EnvVariable>,
)

@Serializable
internal data class NewSessionParams(
    val cwd: String,
    val mcpServers: List<McpServerDto>,
)

@Serializable
internal data class NewSessionResult(
    val sessionId: String,
)

@Serializable
internal data class TextBlock(
    val text: String,
    val type: String = "text",
)

@Serializable
internal data class PromptParams(
    val sessionId: String,
    val prompt: List<TextBlock>,
)

@Serializable
internal data class PromptResult(
    val stopReason: String,
)

@Serializable
internal data class CancelNotification(
    val sessionId: String,
)

@Serializable
internal data class SessionNotification(
    val sessionId: String,
    val update: JsonObject,
)

@Serializable
internal data class ReadTextFileParams(
    val sessionId: String,
    val path: String,
    val line: Int? = null,
    val limit: Int? = null,
)

@Serializable
internal data class ReadTextFileResult(
    val content: String,
)

@Serializable
internal data class WriteTextFileParams(
    val sessionId: String,
    val path: String,
    val content: String,
)

@Serializable
internal data class PermissionOptionDto(
    val optionId: String,
    val name: String,
    val kind: String,
)

@Serializable
internal data class RequestPermissionParams(
    val sessionId: String,
    val toolCall: JsonObject? = null,
    val options: List<PermissionOptionDto> = emptyList(),
)

@Serializable
internal data class PermissionOutcomeDto(
    val outcome: String,
    val optionId: String? = null,
)

@Serializable
internal data class RequestPermissionResult(
    val outcome: PermissionOutcomeDto,
)
