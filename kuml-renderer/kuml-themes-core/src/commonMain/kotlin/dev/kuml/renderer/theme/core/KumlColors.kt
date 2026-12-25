package dev.kuml.renderer.theme.core

import kotlinx.serialization.Serializable

/**
 * Framework-neutrale Farbpalette für ein [KumlTheme].
 *
 * Alle Farben sind als [KumlColor] (24-bit RGB) gespeichert, ohne
 * Framework-Abhängigkeit. Der Compose-Adapter wandelt diese in
 * `androidx.compose.ui.graphics.Color`.
 *
 * Beispiel:
 * ```kotlin
 * val colors = PlainTheme().colors
 * println(colors.background.toHex()) // "#FFFFFF"
 * ```
 *
 * @see KumlTheme
 * @see KumlColor
 */
@Serializable
public data class KumlColors(
    /** Canvas-Füllfarbe (Hintergrund des gesamten Diagramms). */
    public val background: KumlColor,
    /** Primäre Text- und Icon-Farbe. */
    public val foreground: KumlColor,
    /** Standard-Rahmenfarbe für Knoten. */
    public val border: KumlColor,
    /**
     * Sekundäre / gedämpfte Textfarbe (Stereotypen, Annotationen). In den eingebauten Themes erreicht sie
     * mindestens 4,5:1 (WCAG 1.4.3) auf [background] und [effectiveNodeFill] — nicht auf getönten Bändern.
     */
    public val muted: KumlColor,
    /** Akzent-Hervorhebung (in PlainTheme identisch mit foreground). */
    public val accent: KumlColor,
    /** Standard-Kantenfarbe (Pfeile, Linien). */
    public val edge: KumlColor,
    /** Gedämpfte Kantenfarbe (gestrichelte Beziehungen). */
    public val edgeMuted: KumlColor,
    /**
     * Optionale Füllfarbe für Knoten-Inneres. Wenn `null`, wird [background]
     * verwendet (Rückwärtskompatibilität). Themes können hier eine eigene
     * Knoten-Füllung definieren, die sich vom Canvas-Hintergrund unterscheidet
     * — z. B. weißer Canvas mit subtil getönter Knoten-Füllung.
     */
    public val nodeFill: KumlColor? = null,
    /**
     * Strichfarbe des Aktiv-Zustands-Rings in der Live-Simulation (Desktop).
     * `null` → der Renderer fällt auf [dev.kuml.io.svg.SvgRenderOptions]'s
     * `DEFAULT_HIGHLIGHT_STROKE_COLOR` zurück. Bewusst getrennt von [accent]: „aktiv" ist eine
     * Laufzeit-Aussage, kein Auswahl-Zustand. Nullable mit Default am Ende der Parameterliste,
     * damit jedes bestehende Theme-JSON und jeder `KumlColors(...)`-Aufruf im Repo unverändert
     * gültig bleibt (V3.x — Live-Simulation von Zustandsautomaten im Editor).
     */
    public val activeStateStroke: KumlColor? = null,
    /** Fill of an external C4 software system (`external = true`); `null` -> neutral grey derived by the renderer (PAL wave 2G-b). */
    public val c4SystemExternalFill: KumlColor? = null,
    /** Border of an external C4 software system; `null` -> neutral dark grey. */
    public val c4SystemExternalBorder: KumlColor? = null,
    /** Fill of the label box of an external C4 person; `null` -> neutral grey. */
    public val c4PersonExternalFill: KumlColor? = null,
    /** Border and figure colour of an external C4 person; `null` -> neutral dark grey. */
    public val c4PersonExternalBorder: KumlColor? = null,
    /** Tone colour of INFO-toned notes (INFO, QUESTION, REFERENCE); `null` -> built-in default (light 0x1F6FB2 / dark 0x6CB4F0, picked by node-fill luminance). */
    public val noteInfo: KumlColor? = null,
    /** Tone colour of HINT-toned notes (HINT, EXAMPLE); `null` -> built-in default (light 0x0B7F72 / dark 0x4FD1C0, picked by node-fill luminance). */
    public val noteHint: KumlColor? = null,
    /** Tone colour of SUCCESS-toned notes (SUCCESS, DECISION); `null` -> built-in default (light 0x2E7D32 / dark 0x7BD88F, picked by node-fill luminance). */
    public val noteSuccess: KumlColor? = null,
    /** Tone colour of WARNING-toned notes (WARNING, TODO, ASSUMPTION); `null` -> built-in default (light 0xA85F00 / dark 0xF2B44D, picked by node-fill luminance). */
    public val noteWarning: KumlColor? = null,
    /** Tone colour of DANGER-toned notes (ERROR, RISK); `null` -> built-in default (light 0xC62828 / dark 0xFF7B7B, picked by node-fill luminance). */
    public val noteDanger: KumlColor? = null,
    /** Tone colour of IMPORTANT-toned notes (IMPORTANT); `null` -> built-in default (light 0x7B3FA0 / dark 0xC79BF2, picked by node-fill luminance). */
    public val noteImportant: KumlColor? = null,
) {
    /** Effektive Knoten-Füllung: [nodeFill] wenn gesetzt, sonst [background]. */
    public val effectiveNodeFill: KumlColor get() = nodeFill ?: background
}
