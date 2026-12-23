package dev.kuml.mcp.uibench

/**
 * Removes secrets from text that leaves the benchmark (reports, console, exceptions, recordings).
 * `AnthropicBackend` puts the whole response body into its exception, so every message passes through here.
 */
internal object SecretRedactor {
    internal const val MASK: String = "[REDACTED]"

    private val keyPattern = Regex("sk-ant-[A-Za-z0-9_\\-]{8,}")
    private val headerLine = Regex("(?im)^.*x-api-key.*$")

    internal fun redact(
        text: String,
        secrets: List<String> = emptyList(),
    ): String {
        var out = text
        for (secret in secrets) {
            if (secret.length >= MIN_SECRET_LENGTH) out = out.replace(secret, MASK)
        }
        return out.replace(headerLine, MASK).replace(keyPattern, MASK)
    }

    /** Redacts, drops control characters other than line breaks and caps the length. */
    internal fun safe(
        text: String,
        secrets: List<String> = emptyList(),
        maxChars: Int = 2_000,
    ): String {
        val redacted = redact(text = text, secrets = secrets)
        val cleaned = redacted.filter { it == '\n' || it.code >= 0x20 && it.code != 0x7f }
        return if (cleaned.length > maxChars) cleaned.take(maxChars) + "..." else cleaned
    }

    private const val MIN_SECRET_LENGTH = 4
}
