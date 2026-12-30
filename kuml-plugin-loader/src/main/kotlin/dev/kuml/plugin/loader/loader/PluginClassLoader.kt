package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.KumlPlugin
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.InputStream
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.security.CodeSigner
import java.security.CodeSource
import java.security.ProtectionDomain
import java.util.Collections
import java.util.Enumeration
import java.util.concurrent.atomic.AtomicLong

private const val URL_SCHEME = "kuml-plugin"

/**
 * Per-plugin class loader for external plugin JARs. Each plugin has its own loader, so plugins do not see
 * each other's classes.
 *
 * A plugin sees, in this order:
 * 1. the JDK,
 * 2. from the host (`host`, by default the class loader that loaded [KumlPlugin]) only the plugin API: the
 *    Kotlin standard library (without `kotlin.script`), `org.jetbrains.annotations`, the
 *    `dev.kuml.plugin.api.*` packages and the model, theme and layout types used by these interfaces
 *    (ADR-0018). Of the host's resources only the class files of these classes are visible, so no
 *    `META-INF/services` entry of the host is,
 * 3. its own JAR.
 *
 * The host is asked first, so a copy of a visible class inside the JAR is not used. Everything else has to come
 * from the plugin JAR, also if the host contains the same library (for example kotlinx or PDFBox).
 * kotlin-reflect is visible if the host happens to have it, but this is not guaranteed.
 *
 * Classes and resources come only from the bytes of the JAR that were read into memory and checked; the file is
 * not read again. A `Class-Path` attribute of the JAR manifest is not followed. Resource URLs have the scheme
 * `kuml-plugin`.
 *
 * **This is an API boundary, NOT a security sandbox.** Plugin code runs with the full rights of the user and can
 * still reach the host, for example through `KumlPlugin::class.java.classLoader`, the system class loader or
 * reflection. Install only plugins you trust.
 */
public class PluginClassLoader internal constructor(
    snapshot: PluginJarSnapshot,
    host: ClassLoader = KumlPlugin::class.java.classLoader,
) : ClassLoader(HostApiClassLoader(host = host)),
    Closeable {
    @Volatile
    private var entries: Map<String, ByteArray>? = snapshot.entries

    private val number = nextNumber.incrementAndGet()

    private val domain =
        ProtectionDomain(CodeSource(snapshot.file.toURI().toURL(), null as Array<CodeSigner>?), null, this, null)

    private val handler =
        object : URLStreamHandler() {
            override fun openConnection(url: URL): URLConnection {
                val bytes =
                    entries?.get(decodedPath(url).removePrefix("/$number/"))
                        ?: throw FileNotFoundException("no such entry in the plugin JAR")
                return object : URLConnection(url) {
                    override fun connect() = Unit

                    override fun getInputStream(): InputStream = ByteArrayInputStream(bytes)

                    override fun getContentLengthLong(): Long = bytes.size.toLong()

                    override fun getContentLength(): Int = bytes.size
                }
            }
        }

    override fun findClass(name: String): Class<*> {
        val bytes = entries?.get(name.replace(oldChar = '.', newChar = '/') + ".class") ?: throw ClassNotFoundException(name)
        return defineClass(name, bytes, 0, bytes.size, domain)
    }

    override fun findResource(name: String): URL? =
        if (entries?.containsKey(name) == true) {
            URL.of(URI(URL_SCHEME, null, "/$number/$name", null), handler)
        } else {
            null
        }

    override fun findResources(name: String): Enumeration<URL> = Collections.enumeration(listOfNotNull(findResource(name)))

    /** Drops the content of the JAR; classes that were not loaded yet cannot be loaded afterwards. */
    override fun close() {
        entries = null
    }

    /** `true` if the host has a class of this name that is hidden from plugins. */
    internal fun hidesHostClass(name: String): Boolean = (parent as HostApiClassLoader).isHiddenHostClass(name = name)

    private fun decodedPath(url: URL): String =
        try {
            URI(url.toExternalForm()).path ?: url.path
        } catch (e: URISyntaxException) {
            url.path
        }

    private companion object {
        val nextNumber = AtomicLong()

        init {
            registerAsParallelCapable()
        }
    }
}
