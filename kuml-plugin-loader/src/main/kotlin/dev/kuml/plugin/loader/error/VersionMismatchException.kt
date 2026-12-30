package dev.kuml.plugin.loader.error

/**
 * Thrown when a plugin is incompatible with this kUML: its plugin API version is missing or not supported, or its
 * `kumlVersionRange` excludes the runtime. The message is host text with sanitised plugin values.
 */
public class VersionMismatchException(
    public val pluginId: String,
    message: String,
) : RuntimeException(message)
