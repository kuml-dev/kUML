package dev.kuml.plugin.loader.loader

/**
 * Host classes a plugin can see (ADR-0018 (a) and (h)). An API boundary, not a security sandbox.
 *
 * Visible are the Kotlin standard library (without `kotlin.script`), `org.jetbrains.annotations`, the six
 * plugin API packages and the top-level classes in [hostClasses] (with their nested classes). The list is
 * fail-closed: a new host class stays hidden until it is added here. `PluginApiSurfaceTest` compares the list
 * with the types reachable from the plugin API.
 */
internal object PluginApiSurface {
    private val apiPackages: Set<String> =
        listOf("core", "theme", "layout", "codegen", "reverse", "renderer").map { "dev.kuml.plugin.api.$it" }.toSet()

    /** Exact top-level class names outside the plugin API packages. File facades are deliberately not listed. */
    val hostClasses: Set<String> =
        setOf(
            "dev.kuml.codegen.api.CodeGenerationException",
            "dev.kuml.codegen.reverse.ReverseDiagnostic",
            "dev.kuml.core.model.DiagramConfig",
            "dev.kuml.core.model.DiagramType",
            "dev.kuml.core.model.KumlDiagram",
            "dev.kuml.core.model.KumlElement",
            "dev.kuml.core.model.KumlMetaValue",
            "dev.kuml.core.model.KumlModel",
            "dev.kuml.core.model.KumlNamespaceMember",
            "dev.kuml.core.model.ModelLevel",
            "dev.kuml.core.model.ModelingLanguage",
            "dev.kuml.core.model.layout.ActorSide",
            "dev.kuml.core.model.layout.LayoutFlow",
            "dev.kuml.core.model.layout.LayoutSpec",
            "dev.kuml.renderer.theme.core.KumlBorders",
            "dev.kuml.renderer.theme.core.KumlColor",
            "dev.kuml.renderer.theme.core.KumlColors",
            "dev.kuml.renderer.theme.core.KumlFont",
            "dev.kuml.renderer.theme.core.KumlTheme",
            "dev.kuml.renderer.theme.core.KumlTypography",
            "dev.kuml.renderer.theme.core.StereotypeTheme",
            "dev.kuml.layout.DiagramKind",
            "dev.kuml.layout.EdgeHints",
            "dev.kuml.layout.EdgeId",
            "dev.kuml.layout.EdgeRoute",
            "dev.kuml.layout.EdgeRouteStyle",
            "dev.kuml.layout.EndpointRef",
            "dev.kuml.layout.GroupId",
            "dev.kuml.layout.GroupLayout",
            "dev.kuml.layout.HeaderTextWidths",
            "dev.kuml.layout.IbdNestedFrame",
            "dev.kuml.layout.IgnoredMembership",
            "dev.kuml.layout.Insets",
            "dev.kuml.layout.KumlLayoutEngine",
            "dev.kuml.layout.LayerPin",
            "dev.kuml.layout.LayoutCapabilities",
            "dev.kuml.layout.LayoutDirection",
            "dev.kuml.layout.LayoutEdge",
            "dev.kuml.layout.LayoutEngineId",
            "dev.kuml.layout.LayoutGraph",
            "dev.kuml.layout.LayoutGroup",
            "dev.kuml.layout.LayoutHints",
            "dev.kuml.layout.LayoutNode",
            "dev.kuml.layout.LayoutPort",
            "dev.kuml.layout.LayoutResult",
            "dev.kuml.layout.LayoutWarning",
            "dev.kuml.layout.ModelOrder",
            "dev.kuml.layout.NodeHints",
            "dev.kuml.layout.NodeId",
            "dev.kuml.layout.NodeLayout",
            "dev.kuml.layout.NoteRoom",
            "dev.kuml.layout.Point",
            "dev.kuml.layout.PortId",
            "dev.kuml.layout.PortSide",
            "dev.kuml.layout.Rect",
            "dev.kuml.layout.RelativeConstraint",
            "dev.kuml.layout.Size",
            "dev.kuml.layout.Spacing",
            "dev.kuml.uml.AggregationKind",
            "dev.kuml.uml.AppliedStereotype",
            "dev.kuml.uml.CallConcurrencyKind",
            "dev.kuml.uml.Multiplicity",
            "dev.kuml.uml.ParameterDirection",
            "dev.kuml.uml.ParameterEffectKind",
            "dev.kuml.uml.Stereotypable",
            "dev.kuml.uml.TagValue",
            "dev.kuml.uml.UmlAssociation",
            "dev.kuml.uml.UmlAssociationEnd",
            "dev.kuml.uml.UmlClass",
            "dev.kuml.uml.UmlClassifier",
            "dev.kuml.uml.UmlCollaborationUse",
            "dev.kuml.uml.UmlCollaborationUseOwner",
            "dev.kuml.uml.UmlConstraint",
            "dev.kuml.uml.UmlConstraintKind",
            "dev.kuml.uml.UmlDataType",
            "dev.kuml.uml.UmlElement",
            "dev.kuml.uml.UmlEnumeration",
            "dev.kuml.uml.UmlEnumerationLiteral",
            "dev.kuml.uml.UmlGeneralization",
            "dev.kuml.uml.UmlInterface",
            "dev.kuml.uml.UmlInterfaceRealization",
            "dev.kuml.uml.UmlNamedElement",
            "dev.kuml.uml.UmlOperation",
            "dev.kuml.uml.UmlPackage",
            "dev.kuml.uml.UmlParameter",
            "dev.kuml.uml.UmlParameterSet",
            "dev.kuml.uml.UmlPart",
            "dev.kuml.uml.UmlProperty",
            "dev.kuml.uml.UmlRelationship",
            "dev.kuml.uml.UmlRoleBinding",
            "dev.kuml.uml.UmlTemplateParameter",
            "dev.kuml.uml.UmlTemplateParameterKind",
            "dev.kuml.uml.UmlTemplateable",
            "dev.kuml.uml.UmlTypeRef",
            "dev.kuml.uml.Visibility",
        )

    fun isVisibleClass(name: String): Boolean =
        (name.startsWith("kotlin.") && !name.startsWith("kotlin.script.")) ||
            name.startsWith("org.jetbrains.annotations.") ||
            name.substringBeforeLast(delimiter = '.', missingDelimiterValue = "") in apiPackages ||
            name.substringBefore(delimiter = '$') in hostClasses

    /**
     * Only class files of visible classes. Paths with empty, `.`, `..` or dotted segments and backslashes are
     * refused, so that a path cannot leave the package it appears to be in.
     */
    fun isVisibleResource(path: String): Boolean {
        if (!path.endsWith(CLASS_SUFFIX) || '\\' in path) return false
        val segments = path.removeSuffix(suffix = CLASS_SUFFIX).split('/')
        if (segments.any { it.isEmpty() || '.' in it }) return false
        return isVisibleClass(name = segments.joinToString(separator = "."))
    }

    private const val CLASS_SUFFIX = ".class"
}
