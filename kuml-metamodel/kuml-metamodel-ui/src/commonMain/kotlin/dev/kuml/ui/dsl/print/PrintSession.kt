package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiDefaults
import dev.kuml.ui.UiDefaultsTable
import dev.kuml.ui.UiModel

/**
 * A model that cannot be printed as a script that rebuilds it. The printer prefers this error to a
 * script that silently builds something else (ADR-0019 1.3, rules 4 and 9).
 */
public class UiPrintException(
    message: String,
) : IllegalArgumentException(message)

/** What the first pass records about one element that can be referenced. */
internal class ElementInfo(
    val ordinal: Int,
    val kindName: String,
    val direct: Boolean,
    val startTick: Int,
) {
    var endTick: Int = -1
}

internal class ElementRefUse(
    val screenId: String,
    val sourceTick: Int,
    val targetId: String,
    val where: String,
)

internal class ScreenRefUse(
    val sourceTick: Int,
    val targetId: String,
    val where: String,
)

/** Everything the first pass learns: ticks, ordinals and every reference. */
internal class PassData {
    /** Screen id to element id to info; only elements that can carry a handle. */
    val elements = mutableMapOf<String, MutableMap<String, ElementInfo>>()
    val screenStart = mutableMapOf<String, Int>()
    val screenEnd = mutableMapOf<String, Int>()
    val elementRefs = mutableListOf<ElementRefUse>()
    val screenRefs = mutableListOf<ScreenRefUse>()
}

/**
 * Handles of the second pass: a handle exists for every target that some reference reaches
 * *backwards* in declaration order (rule 4b). `elementHandles` maps screen id to element id to name.
 */
internal class PrintPlan(
    val data: PassData,
    val elementHandles: Map<String, Map<String, String>>,
    val screenHandles: Map<String, String>,
) {
    companion object {
        fun from(
            data: PassData,
            model: UiModel,
        ): PrintPlan {
            val elementHandles = mutableMapOf<String, MutableMap<String, String>>()
            for (use in data.elementRefs) {
                val info = data.elements[use.screenId]?.get(use.targetId) ?: continue
                if (info.endTick < use.sourceTick) {
                    elementHandles.getOrPut(use.screenId) { mutableMapOf() }[use.targetId] = "${info.kindName}${info.ordinal}"
                }
            }
            val screenHandles = mutableMapOf<String, String>()
            for (use in data.screenRefs) {
                val end = data.screenEnd[use.targetId] ?: continue
                if (end < use.sourceTick) {
                    screenHandles[use.targetId] = "screen${model.screens.indexOfFirst { it.id == use.targetId }}"
                }
            }
            return PrintPlan(data = data, elementHandles = elementHandles, screenHandles = screenHandles)
        }
    }
}

/**
 * One printing pass. The same code runs twice: the first pass (without a [plan]) only collects
 * ticks and references, the second prints with the handles the plan derived from them. A tick is
 * taken at the start and at the end of every element, in print order, which is also the order in
 * which the builder runs the script.
 */
internal class PrintSession(
    val model: UiModel,
    val ids: IdAuditResult,
    val plan: PrintPlan?,
) {
    val defaults: UiDefaultsTable = UiDefaults.forVersion(schemaVersion = model.schemaVersion)
    val out = StringBuilder()
    val data = PassData()
    var depth = 0
    var tick = 0
    var currentScreen = ""
    private val counters = mutableMapOf<String, Int>()

    fun resetCounters() = counters.clear()

    fun nextOrdinal(kindName: String): Int {
        val next = counters.getOrElse(kindName) { 0 }
        counters[kindName] = next + 1
        return next
    }

    /** Whether the element [id] of the current screen must be named in an `id = "..."` argument. */
    fun isExplicit(id: String): Boolean = id in ids.explicitElements.getValue(currentScreen)

    /**
     * Writes one call. Arguments go on one line when the whole statement fits [MAX_LINE_WIDTH],
     * else one per line with a trailing comma. A [block] makes it a call with a trailing lambda; an
     * empty lambda is written as `{ }`.
     */
    fun emitCall(
        prefix: String,
        name: String,
        args: List<String>,
        block: (() -> Unit)?,
    ) {
        val ind = INDENT.repeat(depth)
        val open = if (block != null) " {" else ""
        val head =
            when {
                args.isEmpty() && block != null -> "$prefix$name"
                args.isEmpty() -> "$prefix$name()"
                else -> "$prefix$name(${args.joinToString(separator = ", ")})"
            }
        if (ind.length + head.length + open.length <= MAX_LINE_WIDTH || args.isEmpty()) {
            out.append(ind).append(head).append(open)
        } else {
            out
                .append(ind)
                .append(prefix)
                .append(name)
                .append("(\n")
            for (arg in args) {
                out
                    .append(ind)
                    .append(INDENT)
                    .append(arg)
                    .append(",\n")
            }
            out.append(ind).append(')').append(open)
        }
        if (block == null) {
            out.append('\n')
            return
        }
        val mark = out.length
        out.append('\n')
        depth++
        block()
        depth--
        if (out.length == mark + 1) {
            out.setLength(mark)
            out.append(" }\n")
        } else {
            out.append(ind).append("}\n")
        }
    }

    /** Writes a plain line at the current depth. */
    fun line(text: String) {
        out.append(INDENT.repeat(depth)).append(text).append('\n')
    }

    /** Handle of the element [id] of the current screen, if the plan gives it one. */
    fun handleOf(id: String): String? = plan?.elementHandles?.get(currentScreen)?.get(id)

    /**
     * Text of a reference to the element [targetId] of the current screen, made from a statement that
     * starts at [sourceTick]: the handle when the target ended before, else `elementRef("...")`.
     */
    fun elementRefText(
        targetId: String,
        sourceTick: Int,
        where: String,
    ): String {
        data.elementRefs += ElementRefUse(screenId = currentScreen, sourceTick = sourceTick, targetId = targetId, where = where)
        val handle = handleOf(id = targetId)
        val ended =
            plan
                ?.data
                ?.elements
                ?.get(currentScreen)
                ?.get(targetId)
                ?.endTick
        return if (handle != null && ended != null && ended < sourceTick) handle else "elementRef(${quote(value = targetId)})"
    }

    /** Text of a reference to the screen [targetId]; same rule as [elementRefText]. */
    fun screenRefText(
        targetId: String,
        sourceTick: Int,
        where: String,
    ): String {
        data.screenRefs += ScreenRefUse(sourceTick = sourceTick, targetId = targetId, where = where)
        val handle = plan?.screenHandles?.get(targetId)
        val ended = plan?.data?.screenEnd?.get(targetId)
        return if (handle != null && ended != null && ended < sourceTick) handle else "screenRef(${quote(value = targetId)})"
    }

    /** Fails if a reference of the first pass points at nothing the builder could resolve. */
    fun validateReferences() {
        val screenIds = model.screens.map { it.id }.toSet()
        for (use in data.elementRefs) {
            if (use.targetId !in ids.elementIds.getValue(use.screenId)) {
                val hint = if (use.targetId in screenIds) " (it is a screen, not an element)" else ""
                throw UiPrintException(
                    message =
                        "Screen '${use.screenId}': ${use.where} points at '${use.targetId}', " +
                            "which is no element of this screen$hint.",
                )
            }
        }
        for (use in data.screenRefs) {
            if (use.targetId !in screenIds) {
                throw UiPrintException(message = "${use.where} points at '${use.targetId}', which is no screen of this model.")
            }
        }
    }

    /**
     * Runs [body] as one referable element: takes the start tick, records the ordinal of its kind and
     * the end tick after [body] ran. [body] gets the start tick and the handle of the element, if any.
     */
    fun <R> element(
        id: String,
        kindName: String,
        direct: Boolean,
        body: (start: Int, handle: String?) -> R,
    ): R {
        val start = tick++
        val info = ElementInfo(ordinal = nextOrdinal(kindName = kindName), kindName = kindName, direct = direct, startTick = start)
        data.elements.getOrPut(currentScreen) { mutableMapOf() }[id] = info
        val result = body(start, handleOf(id = id))
        info.endTick = tick++
        return result
    }
}

/** Prefix of a statement that stores its result: `val name = ` for a direct statement, else `name = `. */
internal fun handlePrefix(
    handle: String?,
    direct: Boolean,
): String =
    when {
        handle == null -> ""
        direct -> "val $handle = "
        else -> "$handle = "
    }

internal fun unprintable(
    id: String,
    reason: String,
): UiPrintException = UiPrintException(message = "Element '$id' cannot be printed: $reason")
