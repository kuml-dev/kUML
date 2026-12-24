package dev.kuml.web.security

import dev.kuml.web.WebServerConfig
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.CallSetup
import io.ktor.server.request.host
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respondText
import java.security.MessageDigest

internal const val SESSION_COOKIE = "kuml_session"

private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "[::1]")

/** Constant-time comparison of two secrets (compares fixed-length digests). */
internal fun secretEquals(
    a: String,
    b: String,
): Boolean =
    MessageDigest.isEqual(
        MessageDigest.getInstance("SHA-256").digest(a.toByteArray(Charsets.UTF_8)),
        MessageDigest.getInstance("SHA-256").digest(b.toByteArray(Charsets.UTF_8)),
    )

/** Strips the port from a `Host` header value; keeps IPv6 brackets. */
internal fun hostWithoutPort(hostHeader: String): String {
    val h = hostHeader.trim().lowercase()
    return if (h.startsWith("[")) h.substringBefore(']') + "]" else h.substringBefore(':')
}

/**
 * Rejects requests whose `Host` header is not on the allow-list (DNS-rebinding protection) and
 * requests carrying a foreign `Origin` (cross-site browser requests). A missing `Origin` is fine
 * (curl, Node fetch in the VS Code extension host).
 */
internal fun hostOriginGuard(config: WebServerConfig) =
    createApplicationPlugin(name = "KumlHostOriginGuard") {
        val bound = config.host.lowercase().let { if (it.contains(':') && !it.startsWith("[")) "[$it]" else it }
        val allowedHosts =
            LOOPBACK_HOSTS + config.allowedHosts.map { it.lowercase() } +
                (if (bound != "0.0.0.0" && bound != "[::]" && bound != "::") setOf(bound) else emptySet())
        on(CallSetup) { call ->
            val host = hostWithoutPort(call.request.host())
            if (host !in allowedHosts) {
                call.respondText(
                    "Forbidden host. If this server is reached through another name, start it with --allowed-host <name>.",
                    status = HttpStatusCode.Forbidden,
                )
                return@on
            }
            val origin = call.request.headers[HttpHeaders.Origin]
            if (origin != null) {
                val originHost = runCatching { hostWithoutPort(java.net.URI(origin).authority ?: "") }.getOrDefault("")
                val ok = origin in config.allowedOrigins || (originHost in allowedHosts && origin.startsWith("http"))
                if (!ok) call.respondText("Forbidden origin.", status = HttpStatusCode.Forbidden)
            }
        }
    }

/**
 * Bearer-token / session-cookie authentication. `GET /?token=...` trades the token for an
 * HttpOnly SameSite=Strict cookie and redirects (303) so the token does not stay in the URL.
 * `/api/health` stays open for container health checks and leaks nothing.
 */
internal fun tokenAuth(token: String) =
    createApplicationPlugin(name = "KumlTokenAuth") {
        on(CallSetup) { call ->
            if (call.response.status() != null) return@on
            val path = call.request.path()
            if (path == "/api/health") return@on
            val bearer =
                call.request.headers[HttpHeaders.Authorization]
                    ?.takeIf { it.startsWith("Bearer ") }
                    ?.removePrefix("Bearer ")
            val cookie = call.request.cookies[SESSION_COOKIE]
            if ((bearer != null && secretEquals(a = bearer, b = token)) ||
                (cookie != null && secretEquals(a = cookie, b = token))
            ) {
                return@on
            }
            val queryToken = call.request.queryParameters["token"]
            if ((path == "/" || path.isEmpty()) &&
                call.request.httpMethod == HttpMethod.Get &&
                queryToken != null &&
                secretEquals(a = queryToken, b = token)
            ) {
                call.response.cookies.append(
                    Cookie(
                        name = SESSION_COOKIE,
                        value = token,
                        httpOnly = true,
                        path = "/",
                        secure = call.request.headers["X-Forwarded-Proto"] == "https",
                        extensions = mapOf("SameSite" to "Strict"),
                    ),
                )
                call.response.headers.append(HttpHeaders.Location, "/")
                call.respondText("", status = HttpStatusCode.SeeOther)
                return@on
            }
            call.respondText("Unauthorized", status = HttpStatusCode.Unauthorized)
        }
    }

/** Rejects bodies larger than [maxBytes] (413) and body requests without `Content-Length` (411). */
internal fun requestBodyLimit(maxBytes: Long) =
    createApplicationPlugin(name = "KumlRequestBodyLimit") {
        on(CallSetup) { call ->
            if (call.response.status() != null) return@on
            val method = call.request.httpMethod
            if (method != HttpMethod.Post && method != HttpMethod.Put && method != HttpMethod.Patch) return@on
            val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            when {
                length == null -> call.respondText("Length required", status = HttpStatusCode.LengthRequired)
                length > maxBytes -> call.respondText("Request body too large", status = HttpStatusCode.PayloadTooLarge)
            }
        }
    }
