package dev.kuml.io.xmi.reader

/**
 * Upper bounds for reading one OMG XMI document. Input is treated as hostile: every value is checked while parsing.
 * All values must be positive.
 */
public data class OmgXmiReadLimits(
    /** Bytes read from the input stream before the import stops. */
    val maxBytes: Long = 64L * 1024 * 1024,
    /** Deepest element nesting. */
    val maxDepth: Int = 512,
    /** Elements in the whole document. */
    val maxElements: Int = 1_000_000,
    val maxAttributesPerElement: Int = 256,
    /** Characters of one text node or attribute value. */
    val maxTextLength: Int = 1_048_576,
    /**
     * Characters of one `name` attribute (classifiers, features, parameters, stereotypes). Names are copied into every typed
     * reference and printed again, so a long name multiplies by the number of its uses; free text such as `body` is
     * bounded by [maxTextLength] only.
     */
    val maxNameLength: Int = 4096,
    /** Characters of one `xmi:id` or reference. */
    val maxIdLength: Int = 1024,
    /** References in one feature (child elements plus whitespace-separated attribute form), e.g. `memberEnd` or `annotatedElement`. */
    val maxReferencesPerFeature: Int = 10_000,
    /** References resolved in the whole document, over all features and both syntaxes. */
    val maxReferences: Int = 1_000_000,
    /**
     * Characters copied out of the document into the model beyond the input itself: type names copied into every typed
     * reference, and generated ids. Bounds output and memory amplification independently of the other limits.
     */
    val maxCopiedChars: Long = 16L * 1024 * 1024,
    /** Detail warnings kept; the rest is counted. */
    val maxWarnings: Int = 100,
    /** States, final states and pseudostates in the whole document. */
    val maxStateVertices: Int = 100_000,
    /** Transitions in the whole document. */
    val maxTransitions: Int = 200_000,
    /** Deepest nesting of regions inside one state machine (the writer refuses more than 256). */
    val maxStateDepth: Int = 256,
) {
    init {
        require(maxBytes > 0) { "maxBytes must be positive" }
        require(maxDepth > 0) { "maxDepth must be positive" }
        require(maxElements > 0) { "maxElements must be positive" }
        require(maxAttributesPerElement > 0) { "maxAttributesPerElement must be positive" }
        require(maxTextLength > 0) { "maxTextLength must be positive" }
        require(maxNameLength > 0) { "maxNameLength must be positive" }
        require(maxIdLength > 0) { "maxIdLength must be positive" }
        require(maxReferencesPerFeature > 0) { "maxReferencesPerFeature must be positive" }
        require(maxReferences > 0) { "maxReferences must be positive" }
        require(maxCopiedChars > 0) { "maxCopiedChars must be positive" }
        require(maxWarnings > 0) { "maxWarnings must be positive" }
        require(maxStateVertices > 0) { "maxStateVertices must be positive" }
        require(maxTransitions > 0) { "maxTransitions must be positive" }
        require(maxStateDepth > 0) { "maxStateDepth must be positive" }
    }
}
