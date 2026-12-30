package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.loader.loader.BoundedPluginCall
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Which hosts and addresses may be used; backed by the protected hooks of the public classes. */
internal interface HttpPolicy {
    fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String?

    fun resolve(host: String): List<InetAddress>

    fun isAddressAllowed(address: InetAddress): Boolean
}

/** Production rules, shared as defaults of the hooks. */
internal object PublicHttpsPolicy : HttpPolicy {
    private const val HTTPS_PORT: Int = 443

    override fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String? =
        when {
            scheme != "https" -> "only https is allowed"
            port != HTTPS_PORT -> "only port 443 is allowed"
            host.endsWith('.') -> "the host must not end with a dot"
            isIpLiteral(host) -> "an IP address as host is not allowed (SSRF guard)"
            else -> null
        }

    override fun resolve(host: String): List<InetAddress> = InetAddress.getAllByName(host).toList()

    override fun isAddressAllowed(address: InetAddress): Boolean = PublicAddress.isPublic(address)

    // OkHttp connects to hosts that look like an address without asking Dns, so they must fail here. The last
    // label of a host name is never a number, in any notation (`2130706433`, `127.1`, `0x7f.1`).
    private fun isIpLiteral(host: String): Boolean {
        if (':' in host) return true
        val last = host.substringAfterLast('.')
        if (last.isEmpty()) return true
        if (last.all { it in '0'..'9' }) return true
        return last.startsWith("0x", ignoreCase = true) && last.drop(2).all { it.isHexDigit() }
    }
}

internal fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

/**
 * GET requests under the rules of an [HttpPolicy]: every hop is checked, the connection goes to exactly the
 * checked addresses, no proxy, no transparent decoding, one deadline for the whole [run]. Messages name scheme,
 * host and path only.
 */
internal class GuardedHttp(
    private val policy: HttpPolicy,
    private val timeoutSeconds: Long,
    private val totalTimeoutSeconds: Long,
    private val threadName: String,
    private val userAgent: String,
) {
    /**
     * Runs [block] on its own thread, because a hanging DNS lookup cannot be interrupted or cancelled.
     *
     * @param start the first URL, named in the message of a timeout
     * @throws PluginRegistryException if the deadline passes; otherwise what [block] throws
     * @throws InterruptedException    if the calling thread is interrupted while it waits
     */
    fun <T> run(
        start: HttpUrl,
        block: Transfer.() -> T,
    ): T {
        val transfer = Transfer(deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(totalTimeoutSeconds))
        return try {
            BoundedPluginCall
                .run(threadName = threadName, loader = null, timeout = Duration.ofSeconds(totalTimeoutSeconds)) {
                    try {
                        transfer.block()
                    } finally {
                        transfer.close()
                    }
                }.getOrThrow()
        } catch (e: BoundedPluginCall.TimedOut) {
            throw PluginRegistryException(
                message = "Download did not finish within $totalTimeoutSeconds seconds: ${display(start)}",
                cause = e,
            )
        } finally {
            transfer.cancel()
        }
    }

    private class BlockedAddress(
        val host: String,
    ) : IOException("blocked address")

    /** State of one [run] call, shared between the calling and the downloading thread. */
    inner class Transfer internal constructor(
        private val deadlineNanos: Long,
    ) {
        private val cancelled = AtomicBoolean(false)
        private val active = AtomicReference<Call?>(null)

        private val client: OkHttpClient =
            OkHttpClient
                .Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .proxy(Proxy.NO_PROXY)
                .protocols(listOf(Protocol.HTTP_1_1))
                .fastFallback(false)
                .connectionPool(ConnectionPool())
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .readTimeout(Duration.ofSeconds(timeoutSeconds))
                .writeTimeout(Duration.ofSeconds(timeoutSeconds))
                // The addresses returned here are the ones that get connected: checked once, no second lookup.
                .dns(
                    object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            val addresses = policy.resolve(hostname)
                            if (addresses.isEmpty()) throw UnknownHostException(hostname)
                            if (!addresses.all { policy.isAddressAllowed(it) }) throw BlockedAddress(hostname)
                            return addresses
                        }
                    },
                ).build()

        internal fun cancel() {
            cancelled.set(true)
            active.get()?.cancel()
        }

        internal fun close() {
            client.connectionPool.evictAll()
        }

        /** [read] of the final response; null if the final status is in [absent]. */
        fun <T> get(
            start: HttpUrl,
            absent: Set<Int> = emptySet(),
            read: (HttpUrl, Response) -> T,
        ): T? {
            var url = start
            var redirects = 0
            while (true) {
                check(url)
                val current = url
                var next: HttpUrl? = null
                var result: T? = null
                try {
                    execute(current).use { response ->
                        val status = response.code
                        when {
                            status in REDIRECT_STATUSES -> next = redirectTarget(from = current, response = response)
                            status in absent -> return null
                            status != HTTP_OK ->
                                throw PluginRegistryException(message = "Download returned HTTP $status for ${display(current)}")
                            else -> {
                                val encoding = response.header("Content-Encoding")
                                if (encoding != null && !encoding.equals("identity", ignoreCase = true)) {
                                    throw PluginRegistryException(
                                        message = "Server sent an encoded body although none was requested: ${display(current)}",
                                    )
                                }
                                result = read(current, response)
                            }
                        }
                    }
                } catch (e: IOException) {
                    throw failure(url = current, e = e)
                } catch (e: IllegalArgumentException) {
                    // The message of OkHttp may repeat the input.
                    throw PluginRegistryException(message = "Download failed for ${display(current)}: invalid request")
                }
                url = next ?: return result
                if (++redirects > MAX_REDIRECTS) {
                    throw PluginRegistryException(message = "Too many redirects (max $MAX_REDIRECTS) for ${display(start)}")
                }
            }
        }

        private fun check(url: HttpUrl) {
            // Never part of the hook: user information is refused in every case.
            val problem =
                if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
                    "user information is not allowed"
                } else {
                    policy.urlProblem(scheme = url.scheme, host = url.host, port = url.port)
                }
            if (problem != null) {
                throw PluginRegistryException(message = "Refusing to download from ${display(url)}: $problem")
            }
        }

        private fun redirectTarget(
            from: HttpUrl,
            response: Response,
        ): HttpUrl {
            val location =
                response.header("Location")
                    ?: throw PluginRegistryException(message = "Redirect without Location header from ${display(from)}")
            // The same parser as for the first URL; null for anything but http and https.
            return from.resolve(location)
                ?: throw PluginRegistryException(message = "Redirect to something that is not an https URL from ${display(from)}")
        }

        private fun execute(url: HttpUrl): Response {
            val remaining = deadlineNanos - System.nanoTime()
            if (remaining <= 0 || cancelled.get()) throw IOException("deadline exceeded")
            val request =
                Request
                    .Builder()
                    .url(url)
                    // Without this OkHttp asks for gzip and unpacks silently; size and hash are of the raw bytes.
                    .header("Accept-Encoding", "identity")
                    .header("User-Agent", userAgent)
                    .build()
            val call = client.newCall(request)
            call.timeout().timeout(remaining, TimeUnit.NANOSECONDS)
            active.set(call)
            if (cancelled.get()) call.cancel()
            return call.execute()
        }

        /** No cause is attached: messages of network exceptions can repeat the URL. */
        private fun failure(
            url: HttpUrl,
            e: IOException,
        ): PluginRegistryException {
            val chain = generateSequence<Throwable>(e) { it.cause }.take(MAX_CAUSES).toList()
            val all = chain + chain.flatMap { it.suppressed.toList() }
            val blocked = all.filterIsInstance<BlockedAddress>().firstOrNull()
            val message =
                when {
                    blocked != null ->
                        "Host '${blocked.host}' resolves to an address that is not public (SSRF guard): ${display(url)}"
                    all.any { it is UnknownHostException } -> "Host does not resolve (SSRF guard): ${display(url)}"
                    System.nanoTime() >= deadlineNanos ->
                        "Download did not finish within $totalTimeoutSeconds seconds: ${display(url)}"
                    else -> "Download failed for ${display(url)} (${e.javaClass.simpleName})"
                }
            return PluginRegistryException(message = message)
        }
    }

    companion object {
        private const val MAX_REDIRECTS: Int = 5
        private const val HTTP_OK: Int = 200
        private const val MAX_CAUSES: Int = 8
        private val REDIRECT_STATUSES: Set<Int> = setOf(301, 302, 303, 307, 308)

        /** Scheme, host and path only: a query can carry a signed token. */
        fun display(url: HttpUrl): String {
            val port = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
            val host = if (':' in url.host) "[${url.host}]" else url.host
            return "${url.scheme}://$host$port${url.encodedPath}"
        }
    }
}
