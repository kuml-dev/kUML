package dev.kuml.core.model.layout

/**
 * The reserved `kuml.layout.*` metadata keys, defined once. `LayoutMetadataKeys` of the DSL and the
 * layout bridge refer to these constants.
 */
public object LayoutMetaKeys {
    public const val NAMESPACE: String = "kuml.layout"
    public const val GRID_COL: String = "kuml.layout.gridCol"
    public const val GRID_ROW: String = "kuml.layout.gridRow"
    public const val GRID_COL_SPAN: String = "kuml.layout.gridColSpan"
    public const val GRID_ROW_SPAN: String = "kuml.layout.gridRowSpan"
    public const val PINNED: String = "kuml.layout.pinned"
    public const val RELATIVE: String = "kuml.layout.relative"
    public const val REL_KIND: String = "kind"
    public const val REL_OTHER: String = "other"
    public const val ENGINE: String = "kuml.layout.engine"
    public const val MERGE_EDGES: String = "kuml.layout.mergeEdges"

    /** Per generalization set: the members share one arrowhead (a flag; unset = the diagram's [MERGE_EDGES]). */
    public const val SHARED_TARGET: String = "kuml.layout.sharedTarget"

    /** Per generalization set: `crossLine` (dashed cross line, default) or `perArrow` (label at each arrow) or `firstArrow` (name at the first arrow only). Text. */
    public const val GENERALIZATION_SET_STYLE: String = "kuml.layout.generalizationSetStyle"

    /** Per generalization set: free constraint text for the second label line, e.g. `incomplete`. Text. */
    public const val GENERALIZATION_SET_CONSTRAINTS: String = "kuml.layout.generalizationSetConstraints"

    /** Per generalization set: text after the colon of the first label line instead of the power type name. Text. */
    public const val GENERALIZATION_SET_POWERTYPE_TEXT: String = "kuml.layout.generalizationSetPowertypeText"

    /** Per template binding: `boundName` draws the binding as the bound class's title `Template<T -> Actual>` (UML-0027). Text. */
    public const val TEMPLATE_BINDING_STYLE: String = "kuml.layout.templateBindingStyle"

    /** Per class: `row` draws the parts side by side instead of stacked (UML-0034). Text. */
    public const val PARTS_LAYOUT: String = "kuml.layout.partsLayout"

    /** Per generalization: a label drawn at the arrow. Text. */
    public const val GENERALIZATION_LABEL: String = "kuml.layout.generalizationLabel"
}
