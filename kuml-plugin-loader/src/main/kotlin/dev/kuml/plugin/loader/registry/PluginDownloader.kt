package dev.kuml.plugin.loader.registry

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration

/**
 * Holds a downloaded plugin JAR and (optionally) its detached signature.
 *
 * [sha256Verified] is `true` only when the registry supplied an expected SHA-256 and the JAR matched it.
 */
public data class DownloadedPlugin(
    val jar: Path,
    val sig: String?,
    val sha256Verified: Boolean = false,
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
 * Downloads a plugin JAR (and its `<url>.sig`) from a registry `downloads` URL.
 *
 * ## Security
 * - **Transport**: https only (a plain-http download can be rewritten in transit).
 * - **SSRF**: private/loopback/link-local/CGNAT/unique-local hosts are rejected. The check is fail-closed:
 *   a host that does not resolve is rejected. Redirects are never followed automatically; every hop
 *   (max [MAX_REDIRECTS]) is resolved against the previous URL and re-validated with the same rules.
 *   Known residual gap: DNS rebinding between this check and the actual connection is not closed.
 * - **Integrity**: when an expected SHA-256 is supplied it is compared in constant time; a mismatch aborts.
 *   Authenticity is the job of the signature check in the caller, not of this class.
 * - **DoS**: [maxBytes] response cap and connect/request timeouts.
 * - **Resource leak**: every response body is closed (also on redirect hops); temp files are created in a
 *   dedicated temp dir and marked delete-on-exit.
 * - **Temp file name**: the name in the URL is used only if it is a plain JAR file name on every OS
 *   (see [tempFileName]), so a registry entry cannot write outside the temp dir.
 */
public open class PluginDownloader(
    private val timeoutSeconds: Long = 30,
    private val maxBytes: Long = 64L * 1024 * 1024, // 64 MiB cap
) {
    private val http: HttpClient =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofSeconds(timeoutSeconds))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()

    /**
     * Download a plugin JAR from [downloadsUrl].
     *
     * The `.sig` file is fetched from `"$downloadsUrl.sig"` and passes the same URL validation; if that
     * request fails the signature is omitted and the caller decides (the CLI refuses unsigned plugins
     * unless `--allow-unsigned` is given).
     *
     * @param expectedSha256 lower/upper-case hex SHA-256 from the registry, or `null` when it has none.
     * @throws PluginRegistryException on network failure, disallowed URL scheme, blocked host (SSRF guard),
     *   too many redirects, hash mismatch, or a response exceeding [maxBytes].
     * @throws java.io.IOException if the temp directory or file cannot be written.
     */
    public open fun download(
        downloadsUrl: String,
        expectedSha256: String? = null,
    ): DownloadedPlugin {
        val uri = parseAndValidateUrl(downloadsUrl)

        val jarBytes = fetchBytes(uri.toString())

        var verified = false
        if (!expectedSha256.isNullOrBlank()) {
            // New digest instance per call: MessageDigest is not thread-safe.
            val actual = MessageDigest.getInstance("SHA-256").digest(jarBytes)
            val expected = decodeHex(expectedSha256.trim())
            if (expected == null || !MessageDigest.isEqual(actual, expected)) {
                throw PluginRegistryException(message = "SHA-256 mismatch for downloaded plugin: $downloadsUrl")
            }
            verified = true
        }
        // Only now, so that a failed download leaves no empty temp dir behind.
        val tempDir = Files.createTempDirectory("kuml-plugin-download-")
        val jarPath = tempDir.resolve(tempFileName(uri.path))
        jarPath.toFile().deleteOnExit()
        Files.write(jarPath, jarBytes)

        // Try to fetch the detached .sig - graceful if missing
        val sigContent =
            runCatching {
                val sigUrl = "$downloadsUrl.sig"
                parseAndValidateUrl(sigUrl)
                fetchBytes(sigUrl).toString(Charsets.UTF_8)
            }.getOrNull()

        return DownloadedPlugin(jar = jarPath, sig = sigContent, sha256Verified = verified)
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun decodeHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun parseAndValidateUrl(url: String): URI {
        val uri =
            try {
                URI.create(url)
            } catch (e: IllegalArgumentException) {
                throw PluginRegistryException(message = "Invalid download URL: $url", cause = e)
            }

        val scheme = uri.scheme?.lowercase()
        if (scheme == null || !isSchemeAllowed(scheme)) {
            throw PluginRegistryException(
                message = "Download URL must use the https scheme (got '$scheme'): $url",
            )
        }

        val host = uri.host ?: throw PluginRegistryException(message = "Download URL has no host: $url")
        if (!isHostAllowed(host)) {
            throw PluginRegistryException(
                message = "Download URL points to a private/loopback host or one that does not resolve (SSRF guard): $url",
            )
        }

        return uri
    }

    /**
     * Returns `true` if [scheme] may be used. Production: https only. `protected` so that unit tests can
     * allow plain http for a local test server; it is not reachable as a public opt-out.
     */
    protected open fun isSchemeAllowed(scheme: String): Boolean = scheme == "https"

    /**
     * Returns `true` if the given [host] is safe to connect to.
     *
     * The default implementation rejects loopback, private, link-local, CGNAT, unique-local and
     * any-local addresses and hosts that do not resolve (fail closed). `protected` so tests can inject a
     * permissive implementation without bypassing scheme validation.
     */
    protected open fun isHostAllowed(host: String): Boolean = !isPrivateOrLoopback(host)

    private fun isPrivateOrLoopback(host: String): Boolean {
        // Fail closed: an unresolvable host is not allowed.
        val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return true
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) return true
        val raw = addr.address
        if (raw.size == 4) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            if (b0 == 100 && b1 in 64..127) return true // 100.64.0.0/10 CGNAT
        } else if (raw.size == 16) {
            if ((raw[0].toInt() and 0xFE) == 0xFC) return true // fc00::/7 unique local
        }
        return false
    }

    private fun fetchBytes(startUrl: String): ByteArray {
        var uri = parseAndValidateUrl(startUrl)
        repeat(MAX_REDIRECTS + 1) {
            val response =
                try {
                    val request =
                        HttpRequest
                            .newBuilder(uri)
                            .GET()
                            .timeout(Duration.ofSeconds(timeoutSeconds))
                            .build()
                    http.send(request, HttpResponse.BodyHandlers.ofInputStream())
                } catch (e: Exception) {
                    throw PluginRegistryException(message = "Download failed for $uri: ${e.message}", cause = e)
                }
            val status = response.statusCode()
            if (status in REDIRECT_STATUSES) {
                response.body().close()
                val location =
                    response.headers().firstValue("Location").orElse(null)
                        ?: throw PluginRegistryException(message = "Redirect without Location header from $uri")
                uri =
                    try {
                        parseAndValidateUrl(uri.resolve(location).toString())
                    } catch (e: IllegalArgumentException) {
                        throw PluginRegistryException(message = "Invalid redirect target from $uri", cause = e)
                    }
                return@repeat
            }
            if (status != 200) {
                response.body().close()
                throw PluginRegistryException(message = "Download returned HTTP $status for $uri")
            }
            // Hard cap enforced while streaming: protects against chunked or spoofed-Content-Length bodies.
            return response.body().use { stream ->
                val baos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                var n: Int
                while (stream.read(buf).also { n = it } != -1) {
                    total += n
                    if (total > maxBytes) {
                        throw PluginRegistryException(
                            message = "Download exceeds size limit (${maxBytes / 1024 / 1024} MiB): $uri",
                        )
                    }
                    baos.write(buf, 0, n)
                }
                baos.toByteArray()
            }
        }
        throw PluginRegistryException(message = "Too many redirects (max $MAX_REDIRECTS) for $startUrl")
    }

    private companion object {
        const val MAX_REDIRECTS: Int = 5
        val REDIRECT_STATUSES: Set<Int> = setOf(301, 302, 303, 307, 308)
    }
}
