package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.KumlPlugin
import java.io.File
import java.net.URL
import java.net.URLClassLoader

/**
 * Per-plugin class loader for external plugin JARs.
 *
 * The default parent is the class loader that loaded [KumlPlugin]. In the CLI this is the application
 * class loader, so a plugin can see the classes of the host. Each plugin has its own loader, so plugins
 * do not see each other's classes. This is not a security boundary.
 */
public class PluginClassLoader(
    jarUrls: Array<URL>,
    parent: ClassLoader = KumlPlugin::class.java.classLoader,
) : URLClassLoader(jarUrls, parent) {
    public companion object {
        public fun forJar(jarPath: File): PluginClassLoader = PluginClassLoader(jarUrls = arrayOf(jarPath.toURI().toURL()))
    }
}
