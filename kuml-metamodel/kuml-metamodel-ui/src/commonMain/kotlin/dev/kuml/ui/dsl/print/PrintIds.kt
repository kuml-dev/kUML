package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiModel
import dev.kuml.ui.UiScreen
import dev.kuml.ui.dsl.IdDeriver
import dev.kuml.ui.dsl.UiDraft
import dev.kuml.ui.dsl.collectScreenKeys
import dev.kuml.ui.dsl.isValidExplicitId
import dev.kuml.ui.dsl.regionRank

/**
 * Which ids the printed script has to name with `id = "..."`.
 *
 * [explicitScreens] are the screen ids that differ from what the derivation gives; [explicitElements]
 * holds, per screen, the element ids (regions, dialogs, nodes, tabs, columns, rows, entries) that do.
 * [elementIds] is every element id of each screen, the target set for element references.
 */
internal class IdAuditResult(
    val explicitScreens: Set<String>,
    val explicitElements: Map<String, Set<String>>,
    val elementIds: Map<String, Set<String>>,
)

/**
 * Finds, by running the real [IdDeriver], which ids of a resolved model are *not* what the
 * derivation of the rebuilt tree would produce (ADR-0019 1.3 rule 4a). There is no second
 * implementation of the derivation rules: the deriver runs on a synthetic draft whose build keys are
 * the model ids, and a key it derives differently is marked explicit. The marking is repeated until
 * nothing deviates, so the result is a fixed point.
 */
internal object IdAudit {
    fun run(model: UiModel): IdAuditResult {
        val screens = model.screens.map { it.copy(regions = it.regions.sortedBy { r -> regionRank(kind = r.kind) }) }
        requireUniqueIds(screens = screens)
        val explicitScreens = screenFixedPoint(model = model, screens = screens)
        val explicitElements = mutableMapOf<String, Set<String>>()
        val elementIds = mutableMapOf<String, Set<String>>()
        for (screen in screens) {
            val keys = collectScreenKeys(screen = screen)
            elementIds[screen.id] = keys.toSet()
            explicitElements[screen.id] = elementFixedPoint(model = model, screen = screen, keys = keys)
        }
        for (id in explicitScreens) requireExplicitable(id = id, what = "screen")
        for ((screenId, ids) in explicitElements) for (id in ids) requireExplicitable(id = id, what = "element of screen '$screenId'")
        return IdAuditResult(
            explicitScreens = explicitScreens,
            explicitElements = explicitElements,
            elementIds = elementIds,
        )
    }

    private fun requireUniqueIds(screens: List<UiScreen>) {
        val screenIds = mutableSetOf<String>()
        for (screen in screens) {
            if (!screenIds.add(screen.id)) throw UiPrintException(message = "Two screens have the id '${screen.id}'.")
            val seen = mutableSetOf(screen.id)
            for (key in collectScreenKeys(screen = screen)) {
                if (!seen.add(key)) {
                    throw UiPrintException(
                        message = "Screen '${screen.id}' uses the id '$key' more than once; a script cannot express that.",
                    )
                }
            }
        }
    }

    private fun screenFixedPoint(
        model: UiModel,
        screens: List<UiScreen>,
    ): Set<String> {
        val stripped = model.copy(screens = screens.map { it.copy(regions = emptyList(), dialogs = emptyList()) })
        return minimalExplicit(keys = screens.map { it.id }) { explicit ->
            val draft = UiDraft(model = stripped, a11yOverrides = emptyMap(), explicitIds = explicit.associateWith { it })
            IdDeriver(draft = draft).run().finalIds
        }
    }

    private fun elementFixedPoint(
        model: UiModel,
        screen: UiScreen,
        keys: List<String>,
    ): Set<String> {
        val single = model.copy(screens = listOf(screen))
        return minimalExplicit(keys = keys) { explicit ->
            // The screen itself is always explicit here: its final id is the id of the model.
            val explicitIds = explicit.associateWith { it } + (screen.id to screen.id)
            IdDeriver(draft = UiDraft(model = single, a11yOverrides = emptyMap(), explicitIds = explicitIds)).run().finalIds
        }
    }

    /**
     * The keys that have to be explicit so that [derive] (final ids for a given explicit set) gives every
     * other key its own id. [keys] must list parents before children: the first key that deviates is made
     * explicit, then everything is derived again (an explicit parent changes the derived ids of its
     * children, so adding all deviating keys at once would over-mark them). A second pass drops every key
     * whose removal still leaves the fixed point intact, so an id that only looked explicit because of a
     * later explicit one (screen `foo-2` next to an explicit `foo`) stays derived.
     */
    private fun minimalExplicit(
        keys: List<String>,
        derive: (Set<String>) -> Map<String, String>,
    ): Set<String> {
        val explicit = linkedSetOf<String>()
        while (true) {
            val ids = derive(explicit)
            val deviating = keys.firstOrNull { it !in explicit && ids.getValue(it) != it } ?: break
            explicit += deviating
        }
        for (key in explicit.toList().reversed()) {
            val smaller = explicit - key
            val ids = derive(smaller)
            if (keys.all { it in smaller || ids.getValue(it) == it }) explicit.remove(key)
        }
        return explicit
    }

    private fun requireExplicitable(
        id: String,
        what: String,
    ) {
        if (!isValidExplicitId(id = id)) {
            throw UiPrintException(
                message =
                    "The id '$id' of a $what is neither the derived id nor a valid explicit id " +
                        "(lowercase letters, digits, '_' and '-'); a script cannot express it.",
            )
        }
    }
}
