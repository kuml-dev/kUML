package dev.kuml.plugin.loader.registry

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import java.net.InetAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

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

/** Writes [bytes] into a new temp directory; nothing is left behind if that fails. */
internal fun writeTempJar(
    name: String,
    bytes: ByteArray,
    write: (Path, ByteArray) -> Unit = { path, content -> Files.write(path, content) },
): Path {
    val tempDir = Files.createTempDirectory("kuml-plugin-download-")
    val jarPath = tempDir.resolve(name)
    try {
        write(jarPath, bytes)
    } catch (failure: Throwable) {
        for (path in listOf(jarPath, tempDir)) {
            try {
                Files.deleteIfExists(path)
            } catch (e: Exception) {
                failure.addSuppressed(e)
            }
        }
        throw failure
    }
    // The directory first: deletion at exit runs in reverse order, so the file goes before its directory.
    tempDir.toFile().deleteOnExit()
    jarPath.toFile().deleteOnExit()
    return jarPath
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

        val http =
            GuardedHttp(
                policy = policy(),
                timeoutSeconds = timeoutSeconds,
                totalTimeoutSeconds = totalTimeoutSeconds,
                threadName = "kuml-plugin-download",
                userAgent = "kuml-plugin-download",
            )
        val fetched = http.run(start = start) { fetch(start = start, expectedSha256 = expected, expectedSize = expectedSize) }

        // Only now, so that a failed download leaves no temp file behind.
        val jarPath = writeTempJar(name = tempFileName(decodedPath(start)), bytes = fetched.first)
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
            ): String? = this@PluginDownloader.urlProblem(scheme = scheme, host = host, port = port)

            override fun resolve(host: String): List<InetAddress> = this@PluginDownloader.resolve(host)

            override fun isAddressAllowed(address: InetAddress): Boolean = this@PluginDownloader.isAddressAllowed(address)
        }

    private fun decodedPath(url: HttpUrl): String = "/" + url.pathSegments.joinToString("/")

    private fun decodeSha256(hex: String): ByteArray? {
        if (hex.length != SHA256_HEX_LENGTH || !hex.all { it.isHexDigit() }) return null
        return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun GuardedHttp.Transfer.fetch(
        start: HttpUrl,
        expectedSha256: ByteArray,
        expectedSize: Long,
    ): Pair<ByteArray, String?> {
        val jar =
            checkNotNull(
                get(start = start) { url, response -> readJar(url = url, response = response, expectedSize = expectedSize) },
            )
        // A new digest per call: MessageDigest is not thread-safe.
        val actual = MessageDigest.getInstance("SHA-256").digest(jar)
        if (!MessageDigest.isEqual(actual, expectedSha256)) {
            throw PluginRegistryException(message = "SHA-256 mismatch for downloaded plugin: ${GuardedHttp.display(start)}")
        }
        return jar to signature(start)
    }

    private fun GuardedHttp.Transfer.signature(jarUrl: HttpUrl): String? {
        val last = jarUrl.encodedPathSegments.size - 1
        val url =
            jarUrl
                .newBuilder()
                .setEncodedPathSegment(last, jarUrl.encodedPathSegments[last] + ".sig")
                .build()
        return get(start = url, absent = ABSENT_STATUSES) { hop, response ->
            val bytes = response.body.byteStream().readNBytes(MAX_SIGNATURE_BYTES + 1)
            if (bytes.size > MAX_SIGNATURE_BYTES) {
                throw PluginRegistryException(message = "Signature file is larger than 64 KiB: ${GuardedHttp.display(hop)}")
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
        message = "Download does not have the expected size of $expectedSize bytes: ${GuardedHttp.display(url)}",
    )

    private companion object {
        const val MAX_SIGNATURE_BYTES: Int = 64 * 1024
        const val MAX_ARRAY_BYTES: Long = Int.MAX_VALUE - 16L
        const val SHA256_HEX_LENGTH: Int = 64
        val ABSENT_STATUSES: Set<Int> = setOf(403, 404, 410)
    }
}
