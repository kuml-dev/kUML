package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import dev.kuml.web.KumlWebServer
import dev.kuml.web.WebServerConfig
import java.security.SecureRandom
import java.util.Base64

/**
 * The `serve` subcommand.
 *
 * Starts the kUML web server with a live SVG preview UI.
 *
 * Usage:
 * ```
 * kuml serve [--port N] [--host H] [--token T | --generate-token | --insecure-no-auth]
 *            [--allowed-host NAME]... [--allowed-origin ORIGIN]...
 * ```
 *
 * Secure by default: binds to 127.0.0.1. A non-loopback bind requires a token (`--token`,
 * `KUML_SERVE_TOKEN`, `--generate-token`) or the explicit `--insecure-no-auth`.
 */
internal class ServeCommand(
    private val starter: (WebServerConfig) -> Unit = KumlWebServer::start,
) : CliktCommand(name = "serve") {
    private val port by option("--port", help = "HTTP port to listen on").int().default(8080)
    private val host by option("--host", help = "Host to bind to (default: 127.0.0.1, loopback only)").default(WebServerConfig.DEFAULT_HOST)
    private val token by option(
        "--token",
        envvar = "KUML_SERVE_TOKEN",
        help =
            "Shared secret clients must present (Authorization: Bearer, or ?token= once for a session cookie). " +
                "Prefer the KUML_SERVE_TOKEN environment variable or --generate-token: a --token value is visible to other local users via ps",
    )
    private val generateToken by option("--generate-token", help = "Generate a random token and print the login URL").flag()
    private val insecureNoAuth by option(
        "--insecure-no-auth",
        help = "Allow a non-loopback bind WITHOUT authentication (anyone reachable can use the server)",
    ).flag()
    private val allowedHost by option("--allowed-host", help = "Additional accepted Host header name (repeatable)").multiple()
    private val allowedOrigin by option("--allowed-origin", help = "Additional accepted Origin (repeatable)").multiple()

    override fun help(context: Context): String = "Start the kUML web UI (live SVG preview)."

    override fun run() {
        val generated =
            if (generateToken && token == null) {
                ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
            } else {
                null
            }
        val effectiveToken = token ?: generated
        val config =
            WebServerConfig(
                host = host,
                port = port,
                authToken = effectiveToken,
                allowedHosts = allowedHost.toSet(),
                allowedOrigins = allowedOrigin.toSet(),
                insecureNoAuth = insecureNoAuth,
            )
        try {
            config.requireSafeBind()
        } catch (e: IllegalStateException) {
            System.err.println("kuml serve: ${e.message}")
            throw ProgramResult(ExitCodes.USAGE)
        }
        // Only a generated token is shown (the user has no other way to learn it); a token supplied via
        // flag or environment is never echoed.
        generated?.let { echo("Open http://${if (host == "0.0.0.0") "localhost" else host}:$port/?token=$it") }
        starter(config)
    }
}
