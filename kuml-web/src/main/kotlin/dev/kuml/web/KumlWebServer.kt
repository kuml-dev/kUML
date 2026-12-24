package dev.kuml.web

import dev.kuml.core.script.ScriptSecurityException
import dev.kuml.web.api.configureApiRoutes
import dev.kuml.web.render.EngineRegistration
import dev.kuml.web.security.hostOriginGuard
import dev.kuml.web.security.requestBodyLimit
import dev.kuml.web.security.tokenAuth
import dev.kuml.web.web.configureStaticRoutes
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.ContentTransformationException
import io.ktor.server.response.respondText
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * kUML Web Server.
 *
 * Starts an embedded Ktor/Netty HTTP server that provides:
 * - A single-page web application at `GET /` for live SVG preview
 * - A REST API under `/api/` for rendering, themes, examples, and health
 *
 * Call [start] to launch the server. The call blocks until the server stops.
 */
private val logger = org.slf4j.LoggerFactory.getLogger(KumlWebServer::class.java)

object KumlWebServer {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

    /**
     * Starts the kUML web server with [config]. Blocks until the server stops.
     *
     * @throws IllegalStateException for a non-loopback bind without authentication (see [WebServerConfig.requireSafeBind])
     */
    fun start(config: WebServerConfig) {
        config.requireSafeBind()
        if (!WebServerConfig.isLoopback(config.host) && config.authToken == null) {
            System.err.println(
                "WARNING: kUML web server listens on ${config.host} WITHOUT authentication (--insecure-no-auth). " +
                    "Anyone who can reach this port can render scripts and consume CPU.",
            )
        }
        println("Starting kUML Web UI on http://${config.host}:${config.port}")
        embeddedServer(
            factory = Netty,
            host = config.host,
            port = config.port,
            module = { kumlWebModule(config) },
        ).start(wait = true)
    }

    /** Starts on [host]:[port] with default (loopback, unauthenticated) settings. */
    @Deprecated("Use start(WebServerConfig)", ReplaceWith("start(WebServerConfig(host = host, port = port))"))
    fun start(
        host: String = WebServerConfig.DEFAULT_HOST,
        port: Int = 8080,
    ) = start(WebServerConfig(host = host, port = port))
}

/**
 * Ktor application module for kUML Web.
 *
 * Can be used directly in tests via `testApplication { application(Application::kumlWebModule) }`.
 */
fun Application.kumlWebModule(config: WebServerConfig = WebServerConfig()) {
    // Register engines and themes once at startup
    EngineRegistration.ensure()

    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            },
        )
    }

    install(hostOriginGuard(config))
    config.authToken?.let { install(tokenAuth(it)) }
    install(requestBodyLimit(config.maxRequestBytes))

    install(StatusPages) {
        exception<ScriptSecurityException> { call, cause ->
            call.respondText(text = cause.message ?: "Script rejected", status = HttpStatusCode.UnprocessableEntity)
        }
        exception<BadRequestException> { call, _ ->
            call.respondText(text = "invalid request", status = HttpStatusCode.BadRequest)
        }
        exception<ContentTransformationException> { call, _ ->
            call.respondText(text = "invalid request", status = HttpStatusCode.BadRequest)
        }
        exception<Throwable> { call, cause ->
            // Never echo exception text to the client (paths, internals); log it with a correlation id instead.
            val id = UUID.randomUUID().toString().take(8)
            logger.error("Unhandled error [{}]", id, cause)
            call.respondText(
                text = "Internal server error (ref $id)",
                status = HttpStatusCode.InternalServerError,
            )
        }
    }

    // With authentication on, the (unauthenticated) health endpoint does not reveal the version.
    configureApiRoutes(config = config, version = if (config.authToken == null) "0.6.0" else "")
    configureStaticRoutes()
}
