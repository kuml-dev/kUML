package dev.kuml.plugin.loader.loader

/**
 * Runs [block] with the plugin class loader as context class loader, so that `ServiceLoader.load(Class)` and
 * similar look-ups in plugin code go through the same filter. The previous loader is restored. Nothing changes
 * for classes that were not loaded by a [PluginClassLoader].
 */
internal inline fun <T> withPluginContext(
    loader: ClassLoader?,
    block: () -> T,
): T {
    if (loader !is PluginClassLoader) return block()
    val thread = Thread.currentThread()
    val previous = thread.contextClassLoader
    thread.contextClassLoader = loader
    try {
        return block()
    } finally {
        thread.contextClassLoader = previous
    }
}
