package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.loader.loader.BoundedPluginCall
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** A downloaded plugin JAR, checked against the expected size and SHA-256, and its detached signature. */
public data class DownloadedPlugin(
    val jar: Path,
    val sig: String?,
)

private const val MAX_TEMP_NAME_LENGTH = 128
private const val FALLBACK_TEMP_NAME = "plugin.download"
private val SAFE_JAR_NAME = Regex("[A-Za-z0-9_][A-Za-z0-9._+-]*\\.jar")
internal val WINDOWS_DEVICE_NAME = Regex("(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])", RegexOption.IGNORE_CASE)

/**
 * The last segment of the decoded URL path if it is a plain JAR file name on every OS, otherwise a fixed name.
 * The URL comes from the registry and is not trusted: `%5C` is a separator on Windows, `%00` is invalid everywhere.
 * The fixed name has no `.jar` ending, so the caller does not take it as the name to install under.
 */
internal fun tempFileName(decodedPath: String?): String {
    val name = decodedPath.orEmpty().substringAfterLast('/')
    val safe =
        name.length <= MAX_TEMP_NAME_LENGTH &&
            SAFE_JAR_NAME.matches(name) &&
            // Up to the first dot: Windows treats `NUL.x.jar` as the device, too.
            !WINDOWS_DEVICE_NAME.matches(name.substringBefore('.'))
    return if (safe) name else FALLBACK_TEMP_NAME
}

/**
 * Downloads a plugin JAR of a registry release and its `.sig`.
 *
 * ## Security
 * - **Transport**: https on port 443 only, no user information, no IP address as host.
 * - **SSRF and DNS rebinding**: every address of a host must be public, and the connection is made to exactly
 *   the addresses that were checked; TLS is still verified against the host name. No proxy is used, because a
 *   proxy would resolve the name itself. Redirects are followed by hand (at most 5) and every hop is checked
 *   like the first URL.
 * - **Integrity**: size and SHA-256 are mandatory and checked before anything is written. Authenticity is the
 *   job of the signature check in the caller.
 * - **DoS**: size cap, connect and idle timeouts, and one deadline for the whole call including DNS, all
 *   redirects and the signature.
 * - **Messages** name scheme, host and path only: a query can carry a signed token.
 *
 * @param timeoutSeconds      connect and idle read timeout
 * @param maxBytes            largest accepted JAR
 * @param totalTimeoutSeconds deadline of one [download] call
 */
public open class PluginDownloader(
    private val timeoutSeconds: Long = 30,
    private val maxBytes: Long = 64L * 1024 * 1024,
    private val totalTimeoutSeconds: Long = 300,
) {
    /**
     * @param url            https URL of the JAR
     * @param expectedSha256 hex SHA-256 of the JAR
     * @param expectedSize   size of the JAR in bytes
     * @return the JAR in a new temp directory; `sig` is null only if the server answers 403, 404 or 410 for it
     * @throws PluginRegistryException if the URL or an address is not allowed, the download fails, takes too
     *   long or does not match
     * @throws java.io.IOException if the temp directory or file cannot be written
     */
    public open fun download(
        url: String,
        expectedSha256: String,
        expectedSize: Long,
    ): DownloadedPlugin {
        if (expectedSize < 1 || expectedSize > minOf(maxBytes, MAX_ARRAY_BYTES)) {
            throw PluginRegistryException(
                message = "Expected plugin size $expectedSize is not between 1 byte and the size limit of $maxBytes bytes",
            )
        }
        val expected =
            decodeSha256(expectedSha256)
                ?: throw PluginRegistryException(message = "Expected SHA-256 of the plugin is not 64 hex characters")
        val start =
            url.toHttpUrlOrNull()
                ?: throw PluginRegistryException(message = "Download URL is not a valid https URL")

        val transfer = Transfer(deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(totalTimeoutSeconds))
        val fetched =
            try {
                // Its own thread: a hanging DNS lookup cannot be interrupted or cancelled.
                BoundedPluginCall
                    .run(threadName = "kuml-plugin-download", loader = null, timeout = Duration.ofSeconds(totalTimeoutSeconds)) {
                        transfer.fetch(start = start, expectedSha256 = expected, expectedSize = expectedSize)
                    }.getOrThrow()
            } catch (e: BoundedPluginCall.TimedOut) {
                throw PluginRegistryException(
                    message = "Download did not finish within $totalTimeoutSeconds seconds: ${display(start)}",
                    cause = e,
                )
            } finally {
                transfer.cancel()
            }

        // Only now, so that a failed download leaves no temp file behind.
        val tempDir = Files.createTempDirectory("kuml-plugin-download-")
        val jarPath = tempDir.resolve(tempFileName(decodedPath(start)))
        jarPath.toFile().deleteOnExit()
        Files.write(jarPath, fetched.first)
        return DownloadedPlugin(jar = jarPath, sig = fetched.second)
    }

    /**
     * Null if this hop may be requested, otherwise the reason. `protected` so that tests can use a local
     * server; it is not reachable as a public opt-out.
     */
    protected open fun urlProblem(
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

    /** All addresses of [host]. */
    protected open fun resolve(host: String): List<InetAddress> = InetAddress.getAllByName(host).toList()

    protected open fun isAddressAllowed(address: InetAddress): Boolean = PublicAddress.isPublic(address)

    // OkHttp connects to hosts that look like an address without asking Dns, so they must fail here. The last
    // label of a host name is never a number, in any notation (`2130706433`, `127.1`, `0x7f.1`).
    private fun isIpLiteral(host: String): Boolean {
        if (':' in host) return true
        val last = host.substringAfterLast('.')
        if (last.isEmpty()) return true
        if (last.all { it in '0'..'9' }) return true
        return last.startsWith("0x", ignoreCase = true) && last.drop(2).all { it.isHexDigit() }
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun decodedPath(url: HttpUrl): String = "/" + url.pathSegments.joinToString("/")

    private fun display(url: HttpUrl): String {
        val port = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
        val host = if (':' in url.host) "[${url.host}]" else url.host
        return "${url.scheme}://$host$port${url.encodedPath}"
    }

    private fun decodeSha256(hex: String): ByteArray? {
        if (hex.length != SHA256_HEX_LENGTH || !hex.all { it.isHexDigit() }) return null
        return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private class BlockedAddress(
        val host: String,
    ) : IOException("blocked address")

    /** State of one [download] call, shared between the calling and the downloading thread. */
    private inner class Transfer(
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
                            val addresses = resolve(hostname)
                            if (addresses.isEmpty()) throw UnknownHostException(hostname)
                            if (!addresses.all { isAddressAllowed(it) }) throw BlockedAddress(hostname)
                            return addresses
                        }
                    },
                ).build()

        fun cancel() {
            cancelled.set(true)
            active.get()?.cancel()
        }

        fun fetch(
            start: HttpUrl,
            expectedSha256: ByteArray,
            expectedSize: Long,
        ): Pair<ByteArray, String?> =
            try {
                val jar =
                    checkNotNull(
                        get(start = start) { url, response -> readJar(url = url, response = response, expectedSize = expectedSize) },
                    )
                // A new digest per call: MessageDigest is not thread-safe.
                val actual = MessageDigest.getInstance("SHA-256").digest(jar)
                if (!MessageDigest.isEqual(actual, expectedSha256)) {
                    throw PluginRegistryException(message = "SHA-256 mismatch for downloaded plugin: ${display(start)}")
                }
                jar to signature(start)
            } finally {
                client.connectionPool.evictAll()
            }

        private fun signature(jarUrl: HttpUrl): String? {
            val last = jarUrl.encodedPathSegments.size - 1
            val url =
                jarUrl
                    .newBuilder()
                    .setEncodedPathSegment(last, jarUrl.encodedPathSegments[last] + ".sig")
                    .build()
            return get(start = url, absent = ABSENT_STATUSES) { hop, response ->
                val bytes = response.body.byteStream().readNBytes(MAX_SIGNATURE_BYTES + 1)
                if (bytes.size > MAX_SIGNATURE_BYTES) {
                    throw PluginRegistryException(message = "Signature file is larger than 64 KiB: ${display(hop)}")
                }
                bytes.toString(Charsets.UTF_8)
            }
        }

        private fun readJar(
            url: HttpUrl,
            response: Response,
            expectedSize: Long,
        ): ByteArray {
            val declared = response.body.contentLength()
            if (declared >= 0 && declared != expectedSize) {
                throw sizeMismatch(url = url, expectedSize = expectedSize)
            }
            // One byte more than expected shows a body that is too long.
            val bytes = response.body.byteStream().readNBytes(expectedSize.toInt() + 1)
            if (bytes.size.toLong() != expectedSize) throw sizeMismatch(url = url, expectedSize = expectedSize)
            return bytes
        }

        private fun sizeMismatch(
            url: HttpUrl,
            expectedSize: Long,
        ) = PluginRegistryException(
            message = "Download does not have the expected size of $expectedSize bytes: ${display(url)}",
        )

        /** [read] of the final response; null if the final status is in [absent]. */
        private fun <T> get(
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
                    urlProblem(scheme = url.scheme, host = url.host, port = url.port)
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
                    .header("User-Agent", "kuml-plugin-download")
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

    private companion object {
        const val MAX_REDIRECTS: Int = 5
        const val MAX_SIGNATURE_BYTES: Int = 64 * 1024
        const val MAX_ARRAY_BYTES: Long = Int.MAX_VALUE - 16L
        const val SHA256_HEX_LENGTH: Int = 64
        const val HTTPS_PORT: Int = 443
        const val HTTP_OK: Int = 200
        const val MAX_CAUSES: Int = 8
        val REDIRECT_STATUSES: Set<Int> = setOf(301, 302, 303, 307, 308)
        val ABSENT_STATUSES: Set<Int> = setOf(403, 404, 410)
    }
}
