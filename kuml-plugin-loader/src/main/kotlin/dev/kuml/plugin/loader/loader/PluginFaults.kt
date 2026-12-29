package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.loader.text.PluginDisplayText
import java.lang.reflect.InvocationTargetException

/**
 * Classification of throwables raised while plugin code is loaded and run.
 *
 * Only [VirtualMachineError] is fatal. Everything else, including [LinkageError] and [AssertionError], is
 * isolated per JAR.
 */
internal object PluginFaults {
    private const val MAX_UNWRAP_DEPTH = 10

    /**
     * Unwraps [InvocationTargetException] and [ExceptionInInitializerError] (bounded depth). Only the exact JDK
     * classes are unwrapped, so that no overridden `getCause()` of a plugin subclass is ever called.
     */
    fun rootOf(t: Throwable): Throwable {
        var current = t
        repeat(MAX_UNWRAP_DEPTH) {
            val next =
                when (current.javaClass) {
                    InvocationTargetException::class.java -> (current as InvocationTargetException).targetException
                    ExceptionInInitializerError::class.java -> (current as ExceptionInInitializerError).exception
                    else -> null
                } ?: return current
            current = next
        }
        return current
    }

    /** Rethrows a (possibly wrapped) [VirtualMachineError]; everything else is returned unwrapped. */
    fun nonFatal(t: Throwable): Throwable {
        val root = rootOf(t)
        if (root is VirtualMachineError) throw root
        return root
    }

    /**
     * Class name of [t], plus the message for JDK [LinkageError]s (missing class, too new class file). Never calls
     * plugin code: `getMessage()`/`toString()` of a plugin exception is foreign text and may itself throw.
     * [UnsatisfiedLinkError] messages are left out because they contain absolute paths.
     */
    fun describe(t: Throwable): String {
        val type = PluginDisplayText.sanitize(raw = t.javaClass.name)
        if (t !is LinkageError || t is UnsatisfiedLinkError || t.javaClass.classLoader != null) return type
        val detail = t.message?.lineSequence()?.firstOrNull()
        return if (detail.isNullOrBlank()) type else "$type: ${PluginDisplayText.sanitize(raw = detail)}"
    }
}
