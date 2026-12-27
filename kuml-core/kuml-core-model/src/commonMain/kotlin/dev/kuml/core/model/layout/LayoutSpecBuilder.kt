package dev.kuml.core.model.layout

/**
 * Language-neutral receiver of a diagram's `layout { }` block. Subclasses add element-typed
 * overloads of [sameLayer] / [first] / [last] (each language has its own element type) and carry
 * their own DSL marker. The id-string variants live here, so every diagram family accepts
 * `sameLayer("A::b", "A::c")`.
 *
 * Empty `sameLayer()` calls are ignored.
 */
public open class LayoutSpecBuilder protected constructor() {
    /** Flow directions, usable as `direction = Right`. */
    @Suppress("ktlint:standard:property-naming")
    public val Down: LayoutFlow = LayoutFlow.Down

    @Suppress("ktlint:standard:property-naming")
    public val Right: LayoutFlow = LayoutFlow.Right

    @Suppress("ktlint:standard:property-naming")
    public val Up: LayoutFlow = LayoutFlow.Up

    @Suppress("ktlint:standard:property-naming")
    public val Left: LayoutFlow = LayoutFlow.Left

    public var direction: LayoutFlow? = null

    /** C4 container / component diagrams only: own flow direction of the boundary (works when no relationship crosses it). */
    public var boundaryDirection: LayoutFlow? = null
    public var wrapColumns: Int? = null

    /** Hard upper bound of the diagram width in px. */
    public var maxWidth: Int? = null

    /** Soft target width / height. */
    public var aspectRatio: Double? = null

    /** Wrap width of edge labels in px (state machines only; 120..400, default 220). */
    public var labelMaxWidth: Int? = null

    /** Requirement diagrams only: draw a «subject» edge per `subjectRef` (default: off). */
    protected var showSubjectEdgesValue: Boolean? = null

    /** Use-case diagrams only: side of the subject frame the actors stand on (default: Auto). */
    protected var actorSideValue: ActorSide? = null

    private val sameLayerGroups = mutableListOf<List<String>>()
    private val firstIds = mutableListOf<String>()
    private val lastIds = mutableListOf<String>()

    /** Places the elements with the given ids in the same layer. */
    public fun sameLayer(vararg ids: String) {
        addSameLayer(ids.toList())
    }

    /** Pins the elements with the given ids to the first layer. */
    public fun first(vararg ids: String) {
        addFirst(ids.toList())
    }

    /** Pins the elements with the given ids to the last layer. */
    public fun last(vararg ids: String) {
        addLast(ids.toList())
    }

    protected fun addSameLayer(ids: List<String>) {
        if (ids.isNotEmpty()) sameLayerGroups += ids
    }

    protected fun addFirst(ids: List<String>) {
        firstIds += ids
    }

    protected fun addLast(ids: List<String>) {
        lastIds += ids
    }

    public fun build(): LayoutSpec =
        LayoutSpec(
            direction = direction,
            wrapColumns = wrapColumns,
            sameLayer = sameLayerGroups.toList(),
            first = firstIds.toList(),
            last = lastIds.toList(),
            maxWidth = maxWidth,
            aspectRatio = aspectRatio,
            labelMaxWidth = labelMaxWidth,
            showSubjectEdges = showSubjectEdgesValue,
            actorSide = actorSideValue,
            boundaryDirection = boundaryDirection,
        )
}

/** Collects several `layout { }` blocks of one diagram into one [LayoutSpec]. */
public class LayoutSpecCollector {
    private var current: LayoutSpec? = null

    public fun add(spec: LayoutSpec) {
        current = current?.mergedWith(spec) ?: spec
    }

    /** The merged spec, or `null` if nothing was set. */
    public fun result(): LayoutSpec? = current?.takeUnless { it.isEmpty }
}

/**
 * `layout { }` receiver of families that reference elements by plain id strings only (ERM, Service
 * Blueprint). Families with typed elements subclass [LayoutSpecBuilder] for element overloads.
 */
public class IdLayoutBuilder : LayoutSpecBuilder()

/**
 * Receiver of the trailing block of id-based diagram declarations (`diagram(name = "...") { layout { ... } }`).
 * Several `layout { }` blocks merge.
 */
public class LayoutBlockScope {
    private val collector = LayoutSpecCollector()

    /** Layout steering hints for this diagram. */
    public fun layout(block: IdLayoutBuilder.() -> Unit) {
        collector.add(IdLayoutBuilder().apply(block).build())
    }

    /** The merged spec, or `null` if nothing was set. */
    public fun result(): LayoutSpec? = collector.result()

    public companion object {
        /** Runs [block] (if any) and returns the collected spec. */
        public fun specOf(block: (LayoutBlockScope.() -> Unit)?): LayoutSpec? = block?.let { LayoutBlockScope().apply(it).result() }
    }
}
