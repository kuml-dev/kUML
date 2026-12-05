package dev.kuml.layout

import kotlinx.serialization.Serializable

/**
 * Globale Steuerparameter für einen Layout-Lauf.
 *
 * Wird zusammen mit einem [LayoutGraph] an [KumlLayoutEngine.layout] übergeben.
 * Engines sollen alle Felder so gut wie möglich berücksichtigen; nicht unterstützte
 * Hints werden schweigend ignoriert und als [LayoutWarning] gemeldet.
 *
 * @property deterministicSeed Seed für reproduzierbare Ergebnisse; null deaktiviert Determinismus.
 * @property timeBudgetMillis Weiches Zeitlimit in Millisekunden; bei Überschreitung: Teilergebnis + Warning.
 * @property defaultEdgeStyle Standard-Routing-Stil für alle Kanten ohne expliziten Hint.
 * @property direction Haupt-Flussrichtung des Graphen.
 * @property spacing Abstands-Parameter für Knoten, Kanten und Gruppen.
 * @property mergeEdges Wenn `true`: Engine konsolidiert Kanten, die sich Endpunkt-Ports
 *     teilen (z.B. mehrere Generalisierungen auf denselben Parent), zu einem
 *     gemeinsamen Stamm-Segment. Sinnvoll für Klassendiagramme mit großen
 *     Vererbungs-Fan-Ins; kann andere Diagramme schwieriger lesbar machen.
 *     **Default: `false`** — explizit opt-in.
 * @property preserveNodeOrder Wenn `true`: die Engine soll die Eingabe-Reihenfolge der
 *     Knoten beibehalten, sofern das nicht zu zusätzlichen Kantenkreuzungen führt (ELK:
 *     `considerModelOrder.strategy = NODES_AND_EDGES`). Für die meisten Box-und-Kante-
 *     Diagramme (Klassen, Aktivitäten, …) ist freies Umordnen durch die
 *     Crossing-Minimization erwünscht/harmlos — dort bleibt der Default `false`. Für
 *     UML-Sequenzdiagramme ist die deklarierte Lifeline-Reihenfolge dagegen semantisch
 *     bedeutsam (Standard-UML-Konvention: links-nach-rechts = Deklarationsreihenfolge);
 *     ohne diesen Hint kann ELK Lifelines vertauschen, sobald sie unterschiedlich breit
 *     sind (Crossing-Minimization hat bei kantenlosen Sequenzdiagramm-Graphen keinen
 *     Kreuzungs-Kostenanreiz, die Original-Reihenfolge beizubehalten). **Default: `false`**
 *     — explizit opt-in, damit andere Diagrammtypen unverändert bleiben.
 * @property modelOrder Steuert, ob die Engine die Modell-Reihenfolge von Knoten und Kanten als
 *     Tie-Breaker nutzt (ELK: `considerModelOrder.strategy = NODES_AND_EDGES`). Default
 *     [ModelOrder.NodesAndEdges] (PAL-Welle 2B): macht Layouts bei gleicher Eingabe
 *     reproduzierbar. [ModelOrder.None] dient der gezielten Bisektion von Regressionen.
 * @property autoAspect If `true` (default), the layout runner re-wraps diagrams whose aspect ratio lies
 *     outside 1:2.5 .. 2.5:1 (see `LayoutSpecRunner`); `false` disables the implicit adjustment.
 * @property engineOptions Engine-spezifische Escape-Hatch-Parameter als String-Map.
 */
@Serializable
public data class LayoutHints(
    val deterministicSeed: Long? = 0L,
    val timeBudgetMillis: Long = 1_500,
    val defaultEdgeStyle: EdgeRouteStyle = EdgeRouteStyle.OrthogonalRounded,
    val direction: LayoutDirection = LayoutDirection.TopToBottom,
    val spacing: Spacing = Spacing.DEFAULT,
    val mergeEdges: Boolean = false,
    val preserveNodeOrder: Boolean = false,
    val modelOrder: ModelOrder = ModelOrder.NodesAndEdges,
    val autoAspect: Boolean = true,
    val engineOptions: Map<String, String> = emptyMap(),
) {
    public companion object {
        /** Standard-Hints mit sinnvollen Defaults für die meisten Diagrammtypen. */
        public val DEFAULT: LayoutHints = LayoutHints()
    }
}

/** Nutzung der Modell-Reihenfolge als Layout-Tie-Breaker, siehe [LayoutHints.modelOrder]. */
@Serializable
public enum class ModelOrder {
    /** Keine Modell-Reihenfolge-Strategie; Engine-Default. */
    None,

    /** Knoten- und Kanten-Reihenfolge des Modells als Tie-Breaker. */
    NodesAndEdges,
}

/**
 * Layout-Hints für einen einzelnen Knoten.
 *
 * Alle Felder sind optional; Engines, die Grid-Layouts nicht unterstützen,
 * ignorieren Grid-Felder und emittieren eine entsprechende [LayoutWarning].
 *
 * @property gridCol Gewünschte Spalte im Grid-Layout (0-basiert), oder null für automatisch.
 * @property gridRow Gewünschte Zeile im Grid-Layout (0-basiert), oder null für automatisch.
 * @property gridColSpan Anzahl der belegten Spalten (mindestens 1).
 * @property gridRowSpan Anzahl der belegten Zeilen (mindestens 1).
 * @property pinned Wenn true: Knoten soll nicht verschoben werden.
 * @property relative Liste relativer Positionierungsconstraints gegenüber anderen Knoten.
 * @property layerIndex Explizite Ebene (0-basiert) im Container; nur Engines mit [LayoutCapabilities.supportsLayerHints].
 * @property layerPin Knoten auf erste/letzte Ebene festnageln; nur Engines mit [LayoutCapabilities.supportsLayerHints].
 */
@Serializable
public data class NodeHints(
    val gridCol: Int? = null,
    val gridRow: Int? = null,
    val gridColSpan: Int = 1,
    val gridRowSpan: Int = 1,
    val pinned: Boolean = false,
    val relative: List<RelativeConstraint> = emptyList(),
    /** Explizite Ebene (Layer) des Knotens innerhalb seines Containers (ELK: layerChoiceConstraint). */
    val layerIndex: Int? = null,
    /** Knoten auf die erste bzw. letzte Ebene festnageln (ELK: layerConstraint). */
    val layerPin: LayerPin? = null,
    /**
     * Wave 2E-a (requirement group grid): marks a block that is drawn on the rail next to the grid (when it is not
     * a member of a group) instead of inside the grid.
     */
    val rail: Boolean = false,
    /**
     * Wave 2G-a (UML class diagram): marks a classifier box (class, interface, enumeration) that moves to the band
     * below the graph when it has no edge at all. Set by the UML layout bridge only.
     */
    val bandable: Boolean = false,
    /**
     * State machines (SysML 2 STM, UML): marks an initial pseudo-state. The layout bridge uses it to give the initial a
     * layer of its own in front of every other node and to place it at the start of the flow. Set by the bridges only.
     */
    val initialState: Boolean = false,
) {
    public companion object {
        /** NodeHints ohne jegliche Einschränkungen — vollständig automatisches Layout. */
        public val NONE: NodeHints = NodeHints()
    }
}

/** Festnageln eines Knotens auf die erste oder letzte Ebene des Layouts. */
@Serializable
public enum class LayerPin { First, Last }

/**
 * Layout-Hints für eine einzelne Kante.
 *
 * Aktuell ohne Pflichtfelder; erweiterbar für zukünftige edge-spezifische Constraints.
 */
@Serializable
public data class EdgeHints(
    val routeStyle: EdgeRouteStyle? = null,
    /**
     * Wave 2E-b (BDD allocation): vertical offset from the top of the target box at which this edge should end, so that
     * it docks at the line of its action in the `actions` compartment. `null` = no preference. Only honoured for
     * horizontal flows (Left / Right).
     */
    val targetAnchorOffset: Float? = null,
    /**
     * State machines: the edge belongs to the forward flow of the machine (it does not close a cycle). A layered engine
     * should reverse another edge when it has to break a cycle, so the initial pseudo-state and the first real state
     * stay at the start of the flow. Set by the layout runner only.
     */
    val keepDirection: Boolean = false,
    /**
     * Bundling group under [LayoutHints.mergeEdges]: edges with the same key share one docking point per node and role
     * (source or target); [BUNDLE_NONE] = never shared; `null` = engine default (unchanged behaviour for non-UML bridges).
     * Without [LayoutHints.mergeEdges] it only has an effect together with [bundleAlways].
     */
    val bundleKey: String? = null,
    /**
     * [bundleKey] applies even without [LayoutHints.mergeEdges], but then only at one end: edges with the same key meet
     * in one point there, their other ends stay free (UML generalization sets with a shared arrowhead). The end is the
     * target, or the source when [bundleAtSource] is set.
     */
    val bundleAlways: Boolean = false,
    /**
     * [bundleAlways] joins the source ends instead of the target ends. Set by the layout runner when it hands an edge
     * to the engine in reversed orientation, so that the same model end stays joined.
     */
    val bundleAtSource: Boolean = false,
) {
    public companion object {
        public const val BUNDLE_GENERALIZATION: String = "generalization"
        public const val BUNDLE_REALIZATION: String = "realization"
        public const val BUNDLE_NONE: String = "none"

        /** EdgeHints ohne Einschränkungen — Engine wählt den Routing-Stil. */
        public val NONE: EdgeHints = EdgeHints()
    }
}

/**
 * Versiegelte Hierarchie relativer Positionierungsconstraints zwischen Knoten.
 *
 * Wird in [NodeHints.relative] verwendet. Engines mit [LayoutCapabilities.respectsRelativeConstraints]
 * berücksichtigen diese; andere ignorieren sie und emittieren eine [LayoutWarning].
 */
@Serializable
public sealed interface RelativeConstraint {
    /** Dieser Knoten soll oberhalb von [other] platziert werden. */
    @Serializable
    public data class Above(
        val other: NodeId,
    ) : RelativeConstraint

    /** Dieser Knoten soll unterhalb von [other] platziert werden. */
    @Serializable
    public data class Below(
        val other: NodeId,
    ) : RelativeConstraint

    /** Dieser Knoten soll links von [other] platziert werden. */
    @Serializable
    public data class LeftOf(
        val other: NodeId,
    ) : RelativeConstraint

    /** Dieser Knoten soll rechts von [other] platziert werden. */
    @Serializable
    public data class RightOf(
        val other: NodeId,
    ) : RelativeConstraint

    /** Dieser Knoten soll in derselben Zeile wie [other] platziert werden. */
    @Serializable
    public data class SameRowAs(
        val other: NodeId,
    ) : RelativeConstraint

    /** Dieser Knoten soll in derselben Spalte wie [other] platziert werden. */
    @Serializable
    public data class SameColAs(
        val other: NodeId,
    ) : RelativeConstraint
}
