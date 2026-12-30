package dev.kuml.plugin.loader.loader

import java.net.URL
import java.util.Collections
import java.util.Enumeration

private const val MAX_CLASS_NAME_LENGTH = 512

/**
 * Parent of every [PluginClassLoader]: the JDK (platform class loader) first, then the part of [host] that
 * [PluginApiSurface] makes visible. `loadClass` and `getResource(s)` keep the standard delegation.
 */
internal class HostApiClassLoader(
    private val host: ClassLoader,
) : ClassLoader(getPlatformClassLoader()) {
    override fun findClass(name: String): Class<*> =
        if (PluginApiSurface.isVisibleClass(name = name)) host.loadClass(name) else throw ClassNotFoundException(name)

    override fun findResource(name: String): URL? = if (PluginApiSurface.isVisibleResource(path = name)) host.getResource(name) else null

    override fun findResources(name: String): Enumeration<URL> =
        if (PluginApiSurface.isVisibleResource(path = name)) host.getResources(name) else Collections.emptyEnumeration()

    /** `true` if the host has this class and plugins cannot see it. The class is not loaded for this. */
    fun isHiddenHostClass(name: String): Boolean {
        if (name.length > MAX_CLASS_NAME_LENGTH || !isBinaryName(name = name)) return false
        if (PluginApiSurface.isVisibleClass(name = name)) return false
        val path = name.replace(oldChar = '.', newChar = '/') + ".class"
        return getPlatformClassLoader().getResource(path) == null && host.getResource(path) != null
    }

    private fun isBinaryName(name: String): Boolean =
        name.split('.').all { segment ->
            segment.isNotEmpty() &&
                Character.isJavaIdentifierStart(segment.first()) &&
                segment.all { Character.isJavaIdentifierPart(it) && !Character.isIdentifierIgnorable(it) }
        }

    companion object {
        init {
            registerAsParallelCapable()
        }
    }
}
