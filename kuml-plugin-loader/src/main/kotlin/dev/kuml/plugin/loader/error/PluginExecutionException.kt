package dev.kuml.plugin.loader.error

/** Plugin code failed while it was used. The message is host text and already sanitised. */
public class PluginExecutionException internal constructor(
    message: String,
    cause: Throwable?,
) : RuntimeException(message, cause)
