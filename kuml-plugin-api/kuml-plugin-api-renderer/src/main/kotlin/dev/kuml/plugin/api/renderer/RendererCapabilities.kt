package dev.kuml.plugin.api.renderer

/**
 * Describes what a [KumlRendererPlugin] can render.
 *
 * Stability: experimental (ADR-0018).
 *
 * @param supportedFormats e.g. `setOf("pdf", "dot", "excalidraw")`: lower-case letters, digits and single hyphens,
 *   at most 32 characters; a format is also the file extension of the output
 * @param supportedDiagramTypes kUML diagram-type keys: `uml-` plus the diagram type in lower case with `-` between
 *   words (`"uml-class"`, `"uml-use-case"`), or `"*"` for everything the host passes in. `"c4-container"` and other
 *   keys that are not UML are reserved; the host never asks for them today
 */
public data class RendererCapabilities(
    val supportedFormats: Set<String>,
    val supportedDiagramTypes: Set<String>,
) {
    public fun canRender(
        diagramType: String,
        format: String,
    ): Boolean =
        (supportedDiagramTypes.contains("*") || supportedDiagramTypes.contains(diagramType)) &&
            supportedFormats.contains(format)
}
