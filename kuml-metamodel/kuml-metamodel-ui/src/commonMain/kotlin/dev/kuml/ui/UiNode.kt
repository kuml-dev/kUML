package dev.kuml.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Polymorphic content node. All subclasses live in this package and module, so no
 * `SerializersModule` is needed; every subclass must be `@Serializable`.
 *
 * Known limit: node trees are recursive. Decoding untrusted, very deeply nested JSON can exhaust
 * the stack. A depth limit is a later concern (validator/integration wave); it is not enforced here.
 */
@Serializable
public sealed interface UiNode {
    /** Stable id of the node. */
    public val id: String

    /** Resolved width. */
    public val width: UiSize

    /** Resolved height. */
    public val height: UiSize

    /** Resolved state. */
    public val state: UiState

    /** Resolved accessibility properties. */
    public val a11y: A11y
}

/** Titled section. */
@Serializable
@SerialName("section")
public data class UiSection(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val title: String?,
    val layout: SectionLayout,
    val align: CrossAlign,
    val arrange: MainArrange,
    val spacing: Spacing,
    val padding: Spacing,
    val children: List<UiNode>,
) : UiNode

/** Divider line. */
@Serializable
@SerialName("divider")
public data class UiDivider(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
) : UiNode

/** Card. */
@Serializable
@SerialName("card")
public data class UiCard(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val title: String?,
    val elevation: Elevation,
    val align: CrossAlign,
    val arrange: MainArrange,
    val spacing: Spacing,
    val padding: Spacing,
    val children: List<UiNode>,
) : UiNode

/** Text. */
@Serializable
@SerialName("text")
public data class UiText(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val content: String,
    val style: TypeStyle,
) : UiNode

/** Icon by [name]; [label] is its accessible name (`null` = decorative). */
@Serializable
@SerialName("icon")
public data class UiIcon(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val name: String,
    val label: String?,
) : UiNode

/** Image stand-in; [alt] `null` means decorative. */
@Serializable
@SerialName("image")
public data class UiImage(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val alt: String?,
    val ratio: AspectRatio,
) : UiNode

/** Labelled placeholder for an image, chart or map. */
@Serializable
@SerialName("placeholder")
public data class UiPlaceholder(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val label: String,
    val kind: PlaceholderKind,
    val ratio: AspectRatio,
) : UiNode

/** Key figure. */
@Serializable
@SerialName("stat")
public data class UiStat(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val label: String,
    val value: String,
    val delta: String?,
    val trend: Trend?,
) : UiNode

/** Notice message. */
@Serializable
@SerialName("notice")
public data class UiNotice(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val message: String,
    val severity: Severity,
    val title: String?,
) : UiNode

/** Detail block with label/value entries. */
@Serializable
@SerialName("detail")
public data class UiDetail(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val title: String?,
    val entries: List<DetailEntry>,
) : UiNode

/** Form. */
@Serializable
@SerialName("form")
public data class UiForm(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val title: String?,
    val layout: FormLayout,
    val errorSummary: ErrorSummary,
    val align: CrossAlign,
    val spacing: Spacing,
    val children: List<UiNode>,
) : UiNode

/**
 * Input field. [autocomplete] is three-valued: a token, `""` (deliberately no token) or `null`
 * (none derived). The three stay distinct in JSON.
 */
@Serializable
@SerialName("field")
public data class UiField(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val label: String,
    val kind: FieldKind,
    val required: Boolean,
    val hint: String?,
    val value: String?,
    val placeholder: String?,
    val autocomplete: String?,
) : UiNode

/** Action (button or link); [target] is the id of the target screen. */
@Serializable
@SerialName("action")
public data class UiAction(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val label: String,
    val intent: ActionIntent,
    val emphasis: ActionEmphasis,
    val target: String?,
    val icon: String?,
) : UiNode

/** Collection (list, table or cards) with sample rows. */
@Serializable
@SerialName("collection")
public data class UiCollection(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val title: String?,
    val presentation: CollectionView,
    val density: RowDensity,
    val rowTarget: String?,
    val cols: List<CollectionCol>,
    val rows: List<CollectionRow>,
    val slots: CollectionSlots,
) : UiNode

/** Tabs block. */
@Serializable
@SerialName("tabs")
public data class UiTabs(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val label: String?,
    val tabs: List<UiTab>,
) : UiNode

/** Chip; selectable chips can be `Selected`. */
@Serializable
@SerialName("chip")
public data class UiChip(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val label: String,
    val selectable: Boolean,
    val icon: String?,
) : UiNode

/** Vertical layout container. */
@Serializable
@SerialName("column")
public data class UiColumn(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val align: CrossAlign,
    val arrange: MainArrange,
    val spacing: Spacing,
    val padding: Spacing,
    val children: List<UiNode>,
) : UiNode

/** Horizontal layout container. */
@Serializable
@SerialName("row")
public data class UiRow(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val align: CrossAlign,
    val arrange: MainArrange,
    val spacing: Spacing,
    val padding: Spacing,
    val children: List<UiNode>,
) : UiNode

/** Overlay container; children overlap. */
@Serializable
@SerialName("box")
public data class UiBox(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val align: BoxAlign,
    val padding: Spacing,
    val children: List<UiNode>,
) : UiNode

/** Empty space; [size] `null` means flexible. */
@Serializable
@SerialName("spacer")
public data class UiSpacer(
    override val id: String,
    override val width: UiSize,
    override val height: UiSize,
    override val state: UiState,
    override val a11y: A11y,
    val size: Spacing?,
) : UiNode
