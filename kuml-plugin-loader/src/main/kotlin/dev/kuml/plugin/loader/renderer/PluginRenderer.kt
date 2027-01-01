package dev.kuml.plugin.loader.renderer

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.renderer.RendererCapabilities
import dev.kuml.plugin.loader.error.PluginExecutionException
import dev.kuml.plugin.loader.loader.IncompatibleContributionException
import dev.kuml.plugin.loader.loader.PluginFaults
import dev.kuml.plugin.loader.loader.withPluginContext
import dev.kuml.plugin.loader.text.PluginDisplayText

/** Largest output a renderer plugin may return. */
internal const val MAX_OUTPUT_BYTES: Int = 256 * 1024 * 1024

private const val MAX_FORMAT_LENGTH = 32

private val FORMAT_NAME = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

/** Whether [format] can be the name of a renderer output format: also usable as a file extension. */
internal fun isValidFormatName(format: String): Boolean = format.length <= MAX_FORMAT_LENGTH && FORMAT_NAME.matches(format)

/** One output format of an installed renderer plugin. In-process, no sandbox, no time limit. */
public class PluginRenderer internal constructor(
    private val delegate: KumlRendererPlugin,
    /** Output format; lower-case letters, digits and single hyphens, usable as a file extension. */
    public val format: String,
    // Host copy of the sets of the plugin.
    private val capabilities: RendererCapabilities,
    private val maxBytes: Int = MAX_OUTPUT_BYTES,
) {
    /** Declared diagram type keys, sanitised and sorted. */
    public val diagramTypes: List<String> =
        capabilities.supportedDiagramTypes
            .map { PluginDisplayText.sanitize(raw = it) }
            .sorted()

    /** Whether the plugin declares diagrams of [type]. Calls no plugin code. */
    public fun supports(type: DiagramType): Boolean =
        RendererDiagramTypes.keyOf(type)?.let { capabilities.canRender(diagramType = it, format = format) } ?: false

    /**
     * Renders [diagram] with the plugin class loader as context class loader; returns a copy of the bytes.
     *
     * @throws PluginExecutionException if the plugin fails or returns nothing usable
     */
    public fun render(diagram: KumlDiagram): ByteArray {
        val loader = delegate.javaClass.classLoader
        val model = KumlModel(root = diagram, language = ModelingLanguage.UML, level = ModelLevel.PIM, name = diagram.name)
        var problem: String? = null
        val result =
            try {
                withPluginContext(loader = loader) {
                    // A plugin written in Java can return null.
                    val bytes: ByteArray? = delegate.render(model = model, format = format, options = emptyMap())
                    when {
                        bytes == null || bytes.isEmpty() -> {
                            problem = "returned no data"
                            null
                        }
                        bytes.size > maxBytes -> {
                            problem = "returned more than $maxBytes bytes"
                            null
                        }
                        else -> bytes.copyOf()
                    }
                }
            } catch (t: Throwable) {
                val root = PluginFaults.nonFatal(t)
                // The message of a plugin exception is foreign text and never part of the host message.
                throw failure(detail = "failed (${PluginFaults.describe(t = root, loader = loader)})", cause = root)
            }
        return result ?: throw failure(detail = problem.orEmpty(), cause = null)
    }

    private fun failure(
        detail: String,
        cause: Throwable?,
    ) = PluginExecutionException(message = "Renderer for format '$format' $detail", cause = cause)
}

/** The diagram type keys of [RendererCapabilities.supportedDiagramTypes]. */
internal object RendererDiagramTypes {
    /** `uml-<type>` for the UML diagram types, `null` for the others: renderer plugins only get UML diagrams. */
    fun keyOf(type: DiagramType): String? =
        // No `else`: a new diagram type has to be decided here.
        when (type) {
            DiagramType.CLASS,
            DiagramType.SEQUENCE,
            DiagramType.STATE,
            DiagramType.COMPONENT,
            DiagramType.USE_CASE,
            DiagramType.OBJECT,
            DiagramType.COMPOSITE_STRUCTURE,
            DiagramType.PACKAGE,
            DiagramType.DEPLOYMENT,
            DiagramType.PROFILE,
            DiagramType.ACTIVITY,
            DiagramType.COMMUNICATION,
            DiagramType.TIMING,
            DiagramType.INTERACTION_OVERVIEW,
            -> "uml-" + type.name.lowercase().replace('_', '-')
            DiagramType.BPMN_PROCESS,
            DiagramType.BPMN_COLLABORATION,
            DiagramType.BPMN_CHOREOGRAPHY,
            DiagramType.BPMN_CONVERSATION,
            DiagramType.JOURNEY,
            DiagramType.BLUEPRINT,
            -> null
        }
}

/** Turns the contribution of a renderer plugin into one [PluginRenderer] per output format. */
internal object PluginRenderers {
    /**
     * Reads `renderCapabilities` exactly once and copies both sets, so that no plugin code runs afterwards until
     * [PluginRenderer.render].
     *
     * @throws IncompatibleContributionException for an invalid format name
     */
    fun adapt(plugin: KumlRendererPlugin): List<PluginRenderer> {
        val declared = plugin.renderCapabilities
        val capabilities =
            RendererCapabilities(
                supportedFormats = declared.supportedFormats.toSet(),
                supportedDiagramTypes = declared.supportedDiagramTypes.toSet(),
            )
        capabilities.supportedFormats.firstOrNull { !isValidFormatName(it) }?.let { format ->
            throw IncompatibleContributionException(
                "it declares an invalid output format '${PluginDisplayText.sanitize(raw = format)}' " +
                    "(lower-case letters, digits and single hyphens, at most $MAX_FORMAT_LENGTH)",
            )
        }
        return capabilities.supportedFormats.map { PluginRenderer(delegate = plugin, format = it, capabilities = capabilities) }
    }
}
