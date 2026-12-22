package dev.kuml.io.svg.ui

/** Icon paths on a 24 x 24 grid, integer coordinates only. The four severity icons differ in outline, not only in color. */
internal object UiIcons {
    /** Information: circle with an "i". */
    const val INFO: String = "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20ZM12 11v6M12 7v1"

    /** Success: circle with a check mark. */
    const val SUCCESS: String = "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20ZM7 12l3 3l7-7"

    /** Warning: triangle with an exclamation mark. */
    const val WARNING: String = "M12 3L22 21H2ZM12 10v5M12 18v1"

    /** Error: octagon with an exclamation mark. */
    const val ERROR: String = "M8 2h8l6 6v8l-6 6H8l-6-6V8ZM12 7v6M12 16v2"

    /** Check mark (selected chip). */
    const val CHECK: String = "M5 12l4 4l10-10"

    /** Chevron down (choice field). */
    const val CHEVRON: String = "M6 9l6 6l6-6"

    /** Empty state: circle with a dash. */
    const val EMPTY: String = "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20ZM8 12h8"

    /** Loading: clock-like circle with hands. */
    const val LOADING: String = "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20ZM12 6v6l4 2"

    /** Generic glyph for a named icon the wireframe theme has no drawing for. */
    const val GENERIC: String = "M5 5h14v14H5Z"

    /** Placeholder glyph: bar chart. */
    const val GLYPH_CHART: String = "M4 20V12M10 20V6M16 20V10M22 20V3"

    /** Placeholder glyph: map pin. */
    const val GLYPH_MAP: String = "M12 2a7 7 0 0 0-7 7c0 5 7 13 7 13s7-8 7-13a7 7 0 0 0-7-7Z"

    /** Placeholder glyph: image (mountains). */
    const val GLYPH_IMAGE: String = "M3 19l6-8l4 5l3-3l5 6Z"
}
