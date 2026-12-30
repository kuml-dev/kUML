package dev.kuml.plugin.loader.registry

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import java.net.InetAddress

/**
 * Fetches the plugin registry index from `plugins.kuml.dev`.
 *
 * Thread-safe.
 *
 * ## Security
 * The index is fetched under the same rules as a plugin JAR ([PluginDownloader]):
 * - **Transport**: https on port 443 only, no user information, no IP address as host.
 * - **SSRF and DNS rebinding**: every address of a host must be public, and the connection is made to exactly
 *   the addresses that were checked. No proxy is used. Redirects are followed by hand (at most 5) and every
 *   hop is checked like the first URL.
 * - **DoS**: size cap, connect and idle timeouts, and one deadline for the whole call. An entry or release that
 *   cannot be decoded is skipped with a warning, see [PluginRegistryIndex.warnings].
 * - **Messages** name scheme, host and path only.
 *
 * [baseUrl] can only be set from code and is subject to the same rules.
 *
 * @param baseUrl             the registry, without `/plugins/index.json`
 * @param timeoutSeconds      connect and idle read timeout
 * @param maxBytes            largest accepted index
 * @param totalTimeoutSeconds deadline of one [fetchIndex] call
 */
public open class PluginRegistryClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val timeoutSeconds: Long = 10,
    private val maxBytes: Long = 8L * 1024 * 1024,
    private val totalTimeoutSeconds: Long = 30,
) {
    /**
     * Fetch and parse the registry index.
     *
     * @throws PluginRegistryException if the URL or an address is not allowed, the request fails or takes too
     *   long, or the response is not a registry index
     */
    public fun fetchIndex(): PluginRegistryIndex {
        val url =
            (baseUrl.trimEnd('/') + INDEX_PATH).toHttpUrlOrNull()
                ?: throw PluginRegistryException(message = "Registry URL is not a valid https URL")
        return try {
            val http =
                GuardedHttp(
                    policy = policy(),
                    timeoutSeconds = timeoutSeconds,
                    totalTimeoutSeconds = totalTimeoutSeconds,
                    threadName = "kuml-plugin-registry",
                    userAgent = "kuml-plugin-registry",
                )
            val text =
                http.run(start = url) {
                    checkNotNull(get(start = url) { hop, response -> readIndex(url = hop, response = response) })
                }
            PluginRegistryIndexParser.parse(text)
        } catch (e: PluginRegistryException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw PluginRegistryException(message = "Fetching the registry index was interrupted", cause = e)
        } catch (e: RuntimeException) {
            // Foreign messages may repeat the URL or the response: the type only.
            throw PluginRegistryException(message = "Failed to fetch the registry index (${e.javaClass.simpleName})")
        }
    }

    /**
     * Null if this hop may be requested, otherwise the reason. `protected` so that tests can use a local
     * server; it is not reachable as a public opt-out.
     */
    protected open fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String? = PublicHttpsPolicy.urlProblem(scheme = scheme, host = host, port = port)

    /** All addresses of [host]. */
    protected open fun resolve(host: String): List<InetAddress> = PublicHttpsPolicy.resolve(host)

    protected open fun isAddressAllowed(address: InetAddress): Boolean = PublicHttpsPolicy.isAddressAllowed(address)

    /** The hooks of this instance; created per call, so that nothing sees a half-built subclass. */
    private fun policy(): HttpPolicy =
        object : HttpPolicy {
            override fun urlProblem(
                scheme: String,
                host: String,
                port: Int,
            ): String? = this@PluginRegistryClient.urlProblem(scheme = scheme, host = host, port = port)

            override fun resolve(host: String): List<InetAddress> = this@PluginRegistryClient.resolve(host)

            override fun isAddressAllowed(address: InetAddress): Boolean = this@PluginRegistryClient.isAddressAllowed(address)
        }

    private fun readIndex(
        url: HttpUrl,
        response: Response,
    ): String {
        val limit = maxBytes.coerceIn(0L, MAX_ARRAY_BYTES)
        if (response.body.contentLength() > limit) throw tooLarge(url = url, limit = limit)
        // One byte more than the limit shows a body that is too long.
        val bytes = response.body.byteStream().readNBytes(limit.toInt() + 1)
        if (bytes.size > limit) throw tooLarge(url = url, limit = limit)
        return bytes.toString(Charsets.UTF_8)
    }

    private fun tooLarge(
        url: HttpUrl,
        limit: Long,
    ) = PluginRegistryException(message = "Registry index is larger than $limit bytes: ${GuardedHttp.display(url)}")

    public companion object {
        public const val DEFAULT_BASE_URL: String = "https://plugins.kuml.dev"

        private const val INDEX_PATH: String = "/plugins/index.json"
        private const val MAX_ARRAY_BYTES: Long = Int.MAX_VALUE - 16L
    }
}

/** Thrown when the registry cannot be reached or its response is invalid. */
public class PluginRegistryException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
