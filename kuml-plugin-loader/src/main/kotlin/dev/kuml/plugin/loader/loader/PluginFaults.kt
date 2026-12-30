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
    fun describe(
        t: Throwable,
        loader: ClassLoader? = null,
    ): String {
        val type = PluginDisplayText.sanitize(raw = t.javaClass.name)
        hiddenClassHint(t = t, loader = loader)?.let { return "$type: $it" }
        if (t !is LinkageError || t is UnsatisfiedLinkError || t.javaClass.classLoader != null) return type
        val detail = t.message?.lineSequence()?.firstOrNull()
        return if (detail.isNullOrBlank()) type else "$type: ${PluginDisplayText.sanitize(raw = detail)}"
    }

    /**
     * Explains a missing class that the host has but plugins cannot see. The name is read only from the exact JDK
     * classes, and used only if it is such a host class, so no foreign text gets into the message.
     */
    private fun hiddenClassHint(
        t: Throwable,
        loader: ClassLoader?,
    ): String? {
        if (loader !is PluginClassLoader) return null
        if (t.javaClass != NoClassDefFoundError::class.java && t.javaClass != ClassNotFoundException::class.java) return null
        val name = t.message?.replace(oldChar = '/', newChar = '.') ?: return null
        if (!loader.hidesHostClass(name = name)) return null
        val hint =
            "class ${PluginDisplayText.sanitize(raw = name)} exists in the host but is not visible to plugins; " +
                "plugins see only the JDK, the Kotlin standard library and the plugin API"
        return hint +
            when {
                name == "dev.kuml.codegen.api.KumlCodeGenerator" -> olderApi(kind = "codegen")
                name == "dev.kuml.codegen.reverse.KumlReverseEngine" -> olderApi(kind = "reverse")
                name.startsWith("dev.kuml.") -> ""
                else -> "; bundle the library in the plugin JAR"
            }
    }

    private fun olderApi(kind: String): String = "; it was built for an older $kind plugin API; rebuild it against this kUML version"
}
