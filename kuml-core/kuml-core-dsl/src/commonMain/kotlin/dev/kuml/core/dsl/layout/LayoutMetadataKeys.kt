package dev.kuml.core.dsl.layout

import dev.kuml.core.model.layout.LayoutMetaKeys

/**
 * Reservierte Metadaten-Schlüssel im Namespace `kuml.layout.*`.
 *
 * Alle Schlüssel, die das kUML-Layout-Subsystem in das `metadata`-Feld von
 * Modell-Elementen schreibt, werden hier als Konstanten definiert.
 * User-Code darf keine Schlüssel mit dem Präfix [NAMESPACE] belegen.
 *
 * Verwendung:
 * ```kotlin
 * val meta = mapOf(LayoutMetadataKeys.GRID_COL to KumlMetaValue.Integer(2))
 * ```
 */
public object LayoutMetadataKeys {
    /** Gemeinsames Präfix aller Layout-Schlüssel. */
    public const val NAMESPACE: String = LayoutMetaKeys.NAMESPACE

    /** Gewünschte Spalte im Grid-Layout (0-basiert). */
    public const val GRID_COL: String = LayoutMetaKeys.GRID_COL

    /** Gewünschte Zeile im Grid-Layout (0-basiert). */
    public const val GRID_ROW: String = LayoutMetaKeys.GRID_ROW

    /** Anzahl der belegten Spalten (Standard: 1). */
    public const val GRID_COL_SPAN: String = LayoutMetaKeys.GRID_COL_SPAN

    /** Anzahl der belegten Zeilen (Standard: 1). */
    public const val GRID_ROW_SPAN: String = LayoutMetaKeys.GRID_ROW_SPAN

    /** Wenn `true`: Engine soll den Knoten nicht verschieben. */
    public const val PINNED: String = LayoutMetaKeys.PINNED

    /** Geordnete Liste relativer Positionierungsconstraints. */
    public const val RELATIVE: String = LayoutMetaKeys.RELATIVE

    /** Sub-Schlüssel in einem `Entries`-Wert: Art des Constraints (z.B. `"above"`). */
    public const val REL_KIND: String = LayoutMetaKeys.REL_KIND

    /** Sub-Schlüssel in einem `Entries`-Wert: ID des Referenz-Elements. */
    public const val REL_OTHER: String = LayoutMetaKeys.REL_OTHER

    /**
     * Diagramm-seitiger Override der Layout-Engine-ID.
     *
     * Gültige Werte: `"kuml.grid"` (Grid-Engine), `"elk.layered"` (ELK-Engine).
     * Wird in [KumlDiagram.metadata] geschrieben und von der Render-Pipeline
     * ausgewertet.
     */
    public const val ENGINE: String = LayoutMetaKeys.ENGINE

    /**
     * Diagramm-seitiger Opt-in für Edge-Merging (Konsolidierung von Kanten,
     * die sich Endpunkt-Ports teilen). Gespeichert als [KumlMetaValue.Flag];
     * Default (Schlüssel nicht gesetzt) entspricht `false`.
     *
     * Sinnvoll für Klassendiagramme mit großen Vererbungs-Fan-Ins (z.B.
     * 18 Generalisierungen auf eine gemeinsame `AbstractTable`). Kann andere
     * Diagramme schwieriger lesbar machen, deshalb explizit opt-in.
     */
    public const val MERGE_EDGES: String = LayoutMetaKeys.MERGE_EDGES

    /** Pro Generalisierungsmenge: die Mitglieder teilen sich eine Pfeilspitze (Flag; ohne Wert gilt [MERGE_EDGES]). */
    public const val SHARED_TARGET: String = LayoutMetaKeys.SHARED_TARGET

    /** Pro Generalisierungsmenge: Darstellungsstil (`crossLine`, `perArrow` oder `firstArrow`). */
    public const val GENERALIZATION_SET_STYLE: String = LayoutMetaKeys.GENERALIZATION_SET_STYLE

    /** Pro Generalisierungsmenge: freier Constraint-Text der zweiten Beschriftungszeile. */
    public const val GENERALIZATION_SET_CONSTRAINTS: String = LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS

    /** Pro Generalisierungsmenge: Text nach dem Doppelpunkt der ersten Zeile statt des Powertype-Namens. */
    public const val GENERALIZATION_SET_POWERTYPE_TEXT: String = LayoutMetaKeys.GENERALIZATION_SET_POWERTYPE_TEXT

    /** Pro Generalisierung: Beschriftung am Pfeil. */
    public const val GENERALIZATION_LABEL: String = LayoutMetaKeys.GENERALIZATION_LABEL
}
