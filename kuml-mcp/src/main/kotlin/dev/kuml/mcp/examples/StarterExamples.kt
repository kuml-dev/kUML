package dev.kuml.mcp.examples

/**
 * One starter template, taken from the curated bundled examples.
 *
 * @property id `<language>/<diagramType>`, the same path as in
 *   `kuml://dsl/examples/<language>/<diagramType>`.
 * @property description one-sentence English description of what the template shows.
 */
public data class StarterExample(
    public val id: String,
    public val language: String,
    public val diagramType: String,
    public val description: String,
)

/**
 * Small public facade over [ExampleCatalog] for `kuml init`: one starter script per
 * (language, diagramType) pair. It adds no templates of its own.
 */
public object StarterExamples {
    /** Template used when no type is requested. */
    public const val DEFAULT_ID: String = "uml/class"

    /**
     * Pairs whose first catalog entry is not the best starting point, mapped to the bundled
     * file name to use instead.
     *
     * - `uml/class`: the first entry (order domain) declares an OCL constraint that
     *   `kuml validate` reports as violated, so a new user would start with exit code 5.
     * - `bpmn/process`: the first entry is the BPMN-to-UML bridge note.
     */
    internal val preferred: Map<String, String> =
        mapOf(
            "uml/class" to "70 UML-Klasse – Formatierter Notiztext.md",
            "bpmn/process" to "31 BPMN Process – Sub-Process Loop.md",
        )

    /** One entry per (language, diagramType) pair, in catalog order. */
    public fun all(): List<StarterExample> =
        chosen().map { (id, example) ->
            StarterExample(
                id = id,
                language = example.language,
                diagramType = example.diagramType,
                description = example.description,
            )
        }

    /**
     * The script of the template [id], ending with a newline.
     *
     * @throws IllegalArgumentException if [id] is unknown.
     */
    public fun script(id: String): String {
        val example = requireNotNull(chosen()[id]) { "Unknown starter example: '$id'" }
        return ExampleCatalog.loadScript(example) + "\n"
    }

    private fun chosen(): Map<String, CuratedExample> =
        ExampleCatalog.entries
            .groupBy { "${it.language}/${it.diagramType}" }
            .mapValues { (id, candidates) ->
                val fileName = preferred[id]
                if (fileName == null) candidates.first() else candidates.first { it.fileName == fileName }
            }
}
