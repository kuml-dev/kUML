package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.KumlPlugin
import java.io.File
import java.net.URL
import java.net.URLClassLoader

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
 * **This is an API boundary, NOT a security sandbox.** Plugin code runs with the full rights of the user and can
 * still reach the host, for example through `KumlPlugin::class.java.classLoader`, the system class loader or
 * reflection. Install only plugins you trust.
 */
public class PluginClassLoader(
    jarUrls: Array<URL>,
    host: ClassLoader = KumlPlugin::class.java.classLoader,
) : URLClassLoader(jarUrls, HostApiClassLoader(host = host)) {
    /** `true` if the host has a class of this name that is hidden from plugins. */
    internal fun hidesHostClass(name: String): Boolean = (parent as HostApiClassLoader).isHiddenHostClass(name = name)

    public companion object {
        public fun forJar(jarPath: File): PluginClassLoader = PluginClassLoader(jarUrls = arrayOf(jarPath.toURI().toURL()))
    }
}
