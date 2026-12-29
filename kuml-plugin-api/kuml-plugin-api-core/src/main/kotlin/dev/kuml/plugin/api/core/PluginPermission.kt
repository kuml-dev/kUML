package dev.kuml.plugin.api.core

import kotlinx.serialization.Serializable

/**
 * I/O permissions a plugin must declare to access resources outside
 * pure computation. Declaration only; not enforced at runtime.
 *
 * Theme, Renderer, and Layout plugins rarely need permissions.
 * Codegen and reverse plugins need no file permissions: a codegen plugin returns the generated files
 * and the host writes them; a reverse plugin receives the source text that the host has read.
 */
@Serializable
public enum class PluginPermission {
    /** May read bundled classpath resources (implicit for all plugins). */
    RENDER_READ_RESOURCES,

    /** May read files from the source tree passed in the request. */
    FS_READ,

    /** May write files to the output directory declared in the request. */
    FS_WRITE,

    /** May make outbound HTTP requests to declared host patterns. */
    NETWORK_HTTP,

    /** May invoke external processes. Declaration only; not enforced at runtime. */
    PROCESS_EXEC,
}
