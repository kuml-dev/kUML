package dev.kuml.ui.validate

import dev.kuml.ui.UiModel
import dev.kuml.ui.UiScreen

/** Collects the findings of one bucket (the model level or one screen). */
internal class DiagnosticSink(
    private val screenId: String?,
) {
    val items = mutableListOf<UiDiagnostic>()

    fun add(
        ruleId: String,
        message: String,
        elementId: String? = null,
        variant: String? = null,
    ) {
        items +=
            UiDiagnostic(
                ruleId = ruleId,
                level = UiRules.levelOf(id = ruleId),
                message = message,
                screenId = screenId,
                elementId = elementId,
                variant = variant,
            )
    }
}

private const val MAX_TARGET_POOL = 1000

/** Facts about the whole model, computed once. */
internal class ModelFacts(
    val model: UiModel,
    val indexes: List<ScreenIndex>,
) {
    /** Shared by every suggester of this validate call. */
    val suggestionBudget = SuggestionBudget()

    val screenIds: Set<String> = model.screens.mapTo(HashSet()) { it.id }
    val allElementIds: Set<String> = indexes.flatMapTo(HashSet()) { it.byId.keys }
    val firstIdPosition: Map<String, Int>
    val firstTitlePosition: Map<String, Int>
    val targetCandidates: List<String>

    /** The accessibility walk of every screen, built on first use and shared by the UI-A11Y rules. */
    val a11yWalks: List<A11yWalk> by lazy { model.screens.map { A11yWalk(screen = it) } }

    init {
        val ids = HashMap<String, Int>()
        val titles = HashMap<String, Int>()
        model.screens.forEachIndexed { position, screen ->
            if (screen.id !in ids) ids[screen.id] = position
            val title = screen.title.trim()
            if (title.isNotEmpty() && title !in titles) titles[title] = position
        }
        firstIdPosition = ids
        firstTitlePosition = titles
        targetCandidates =
            (model.screens.asSequence().map { it.id } + indexes.asSequence().flatMap { it.byId.keys.asSequence() })
                .distinct()
                .take(MAX_TARGET_POOL)
                .toList()
    }
}

/** Everything a rule needs to check one screen. */
internal class ScreenContext(
    val facts: ModelFacts,
    val position: Int,
    val sink: DiagnosticSink,
) {
    val screen: UiScreen = facts.model.screens[position]
    val index: ScreenIndex = facts.indexes[position]
    val a11yWalk: A11yWalk get() = facts.a11yWalks[position]
    val elementSuggester = Suggester(candidates = index.byId.keys, budget = facts.suggestionBudget)
    val targetSuggester = Suggester(candidates = facts.targetCandidates, budget = facts.suggestionBudget)
}
