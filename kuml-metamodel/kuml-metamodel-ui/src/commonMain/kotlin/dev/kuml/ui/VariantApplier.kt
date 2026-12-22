package dev.kuml.ui

/** Rewrites one screen with the patches of a variant; see [applyVariant]. */
internal class VariantApplier(
    private val patches: Map<String, Patch>,
) {
    fun screen(
        screen: UiScreen,
        variant: ScreenVariant,
    ): UiScreen =
        screen.copy(
            state = variant.screenState ?: screen.state,
            regions = screen.regions.map { region(region = it) },
            dialogs = screen.dialogs.map { dialog(dialog = it) },
            variants = emptyList(),
        )

    private fun region(region: UiRegion): UiRegion =
        region.copy(
            state = patches[region.id]?.state ?: region.state,
            children = nodes(list = region.children),
        )

    private fun dialog(dialog: UiDialog): UiDialog {
        val patch = patches[dialog.id]
        return dialog.copy(
            state = patch?.state ?: dialog.state,
            open = patch?.open ?: dialog.open,
            children = nodes(list = dialog.children),
            footer = nodes(list = dialog.footer),
        )
    }

    private fun nodes(list: List<UiNode>): List<UiNode> = list.map { node(node = it) }

    private fun node(node: UiNode): UiNode {
        val rebuilt = withChildren(node = node)
        val patch = patches[node.id] ?: return rebuilt
        val state = patch.state ?: return selectTab(node = rebuilt, patch = patch)
        return selectTab(node = withState(node = rebuilt, state = state), patch = patch)
    }

    private fun selectTab(
        node: UiNode,
        patch: Patch,
    ): UiNode {
        val selected = patch.selectedTabId
        return if (node is UiTabs && selected != null) {
            node.copy(tabs = node.tabs.map { it.copy(selected = it.id == selected) })
        } else {
            node
        }
    }

    private fun withChildren(node: UiNode): UiNode =
        when (node) {
            is UiSection -> node.copy(children = nodes(list = node.children))
            is UiCard -> node.copy(children = nodes(list = node.children))
            is UiForm -> node.copy(children = nodes(list = node.children))
            is UiColumn -> node.copy(children = nodes(list = node.children))
            is UiRow -> node.copy(children = nodes(list = node.children))
            is UiBox -> node.copy(children = nodes(list = node.children))
            is UiTabs -> node.copy(tabs = node.tabs.map { tab(tab = it) })
            is UiCollection ->
                node.copy(
                    rows = node.rows.map { row -> patches[row.id]?.state?.let { row.copy(state = it) } ?: row },
                    slots =
                        CollectionSlots(
                            empty = node.slots.empty?.let { nodes(list = it) },
                            loading = node.slots.loading?.let { nodes(list = it) },
                            error = node.slots.error?.let { nodes(list = it) },
                        ),
                )
            is UiDivider, is UiText, is UiIcon, is UiImage, is UiPlaceholder, is UiStat, is UiNotice,
            is UiDetail, is UiField, is UiAction, is UiChip, is UiSpacer,
            -> node
        }

    private fun tab(tab: UiTab): UiTab =
        tab.copy(
            state = patches[tab.id]?.state ?: tab.state,
            children = nodes(list = tab.children),
        )
}

/** The node with [state]; a node that starts loading without a live region gets a polite one. */
@Suppress("CyclomaticComplexMethod")
private fun withState(
    node: UiNode,
    state: UiState,
): UiNode {
    val live = loadingLiveRegion(node = node, state = state)
    return when (node) {
        is UiSection -> node.copy(state = state, a11y = live)
        is UiCard -> node.copy(state = state, a11y = live)
        is UiForm -> node.copy(state = state, a11y = live)
        is UiColumn -> node.copy(state = state, a11y = live)
        is UiRow -> node.copy(state = state, a11y = live)
        is UiBox -> node.copy(state = state, a11y = live)
        is UiDivider -> node.copy(state = state, a11y = live)
        is UiText -> node.copy(state = state, a11y = live)
        is UiIcon -> node.copy(state = state, a11y = live)
        is UiImage -> node.copy(state = state, a11y = live)
        is UiPlaceholder -> node.copy(state = state, a11y = live)
        is UiStat -> node.copy(state = state, a11y = live)
        is UiNotice -> node.copy(state = state, a11y = live)
        is UiDetail -> node.copy(state = state, a11y = live)
        is UiField -> node.copy(state = state, a11y = live)
        is UiAction -> node.copy(state = state, a11y = live)
        is UiCollection -> node.copy(state = state)
        is UiTabs -> node.copy(state = state, a11y = live)
        is UiChip -> node.copy(state = state, a11y = live)
        is UiSpacer -> node.copy(state = state, a11y = live)
    }
}

private fun loadingLiveRegion(
    node: UiNode,
    state: UiState,
): A11y =
    if (state is UiState.Loading && node !is UiCollection && node.a11y.liveRegion == null) {
        node.a11y.copy(liveRegion = LiveRegion.Polite)
    } else {
        node.a11y
    }
