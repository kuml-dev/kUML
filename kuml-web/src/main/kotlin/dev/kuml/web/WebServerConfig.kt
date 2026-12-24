package dev.kuml.web

import dev.kuml.core.script.ScriptEvaluator
import dev.kuml.web.render.WebScriptEvaluation
import java.net.InetAddress

/**
 * Runtime configuration of the kUML web server.
 *
 * Secure by default: loopback bind, scripts evaluated in the sandbox worker pool, bounded request size,
 * bounded render concurrency and time.
 */
public data class WebServerConfig(
    val host: String = DEFAULT_HOST,
    val port: Int = 8080,
    /** Shared secret for `Authorization: Bearer` / session cookie. `null` = no authentication (loopback only). */
    val authToken: String? = null,
    /** Host names accepted in the `Host` header in addition to localhost/127.0.0.1/[::1] and the bound host. */
    val allowedHosts: Set<String> = emptySet(),
    /** Origins accepted in the `Origin` header in addition to same-origin requests. */
    val allowedOrigins: Set<String> = emptySet(),
    val renderTimeoutMillis: Long = 30_000,
    val maxConcurrentRenders: Int = 4,
    val maxRequestBytes: Long = 512 * 1024,
    /** Explicit opt-in for a non-loopback bind without a token (CLI: `--insecure-no-auth`). */
    val insecureNoAuth: Boolean = false,
    internal val evaluator: ScriptEvaluator = WebScriptEvaluation.default,
) {
    /** Throws [IllegalStateException] when the configuration would expose an unauthenticated server. */
    fun requireSafeBind() {
        check(isLoopback(host) || authToken != null || insecureNoAuth) {
            "Refusing to bind to non-loopback host '$host' without authentication. Use --token, KUML_SERVE_TOKEN, " +
                "--generate-token, or --insecure-no-auth."
        }
    }

    public companion object {
        public const val DEFAULT_HOST: String = "127.0.0.1"
        public const val MIN_WIDTH_PX: Int = 16
        public const val MAX_WIDTH_PX: Int = 8192

        /** True for loopback literals and `localhost` (no DNS lookup for anything else). */
        public fun isLoopback(host: String): Boolean {
            val h =
                host
                    .trim()
                    .removePrefix("[")
                    .removeSuffix("]")
                    .lowercase()
            if (h == "localhost") return true
            // Only parse literals: a name that is not an IP literal must never trigger a DNS lookup.
            val isLiteral = h.all { it.isDigit() || it == '.' } || h.contains(':')
            return isLiteral && runCatching { InetAddress.getByName(h).isLoopbackAddress }.getOrDefault(false)
        }
    }
}
