package dev.kuml.desktop.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuml.desktop.i18n.UiViewStrings
import dev.kuml.desktop.ui.ButtonAction
import dev.kuml.desktop.ui.IconLabel
import dev.kuml.io.svg.ui.UiArtefactKind

internal const val UI_VIEW_LIST_TAG = "kuml-ui-view-list"
internal const val UI_VIEW_CONTENT_TAG = "kuml-ui-view-content"

/** Width of the list beside the diagram. */
internal val UI_VIEW_LIST_WIDTH = 200.dp

/** Below this width of the diagram the list moves above it. */
internal val UI_VIEW_MIN_CANVAS = 320.dp

/** Height limit of the list when it sits above the diagram. */
internal val UI_VIEW_LIST_TOP_HEIGHT = 140.dp

/** Height kept free for the rows (one row) when heading, notes and button above them would take it all. */
private val UI_VIEW_MIN_ROWS = 32.dp

/** Limits the part above the rows so that the rows keep [UI_VIEW_MIN_ROWS]; it has to scroll beyond that. */
private fun Modifier.leaveRoomForRows(): Modifier =
    layout { measurable, constraints ->
        val maxHeight =
            if (constraints.hasBoundedHeight) {
                (constraints.maxHeight - UI_VIEW_MIN_ROWS.roundToPx()).coerceAtLeast(constraints.minHeight)
            } else {
                Constraints.Infinity
            }
        val placeable = measurable.measure(constraints.copy(maxHeight = maxHeight))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/**
 * [list] beside [content], or above it when the diagram would get narrower than [UI_VIEW_MIN_CANVAS]. Both slots
 * keep their place in the composition in every state, so a `SwingPanel` in [content] is never recreated.
 */
@Composable
internal fun ViewListLayout(
    listVisible: Boolean,
    list: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            Box(propagateMinConstraints = true) { if (listVisible) list() }
            Box(modifier = Modifier.testTag(UI_VIEW_CONTENT_TAG), propagateMinConstraints = true) { content() }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val listWidth = UI_VIEW_LIST_WIDTH.roundToPx()
        val beside = listVisible && width - listWidth >= UI_VIEW_MIN_CANVAS.roundToPx()
        val listPlaceable =
            measurables[0].measure(
                when {
                    !listVisible -> Constraints.fixed(0, 0)
                    beside -> Constraints.fixed(listWidth, height)
                    else ->
                        Constraints(
                            minWidth = width,
                            maxWidth = width,
                            minHeight = 0,
                            maxHeight = minOf(UI_VIEW_LIST_TOP_HEIGHT.roundToPx(), height),
                        )
                },
            )
        val x = if (beside) listWidth else 0
        val y = if (listVisible && !beside) listPlaceable.height else 0
        val contentPlaceable = measurables[1].measure(Constraints.fixed(width - x, (height - y).coerceAtLeast(0)))
        layout(width, height) {
            listPlaceable.place(0, 0)
            contentPlaceable.place(x, y)
        }
    }
}

/** The key the pressed navigation key selects, or `null` when the event is not one of the list's keys. */
private fun listKeyTarget(
    event: KeyEvent,
    model: UiViewModel,
): Int? {
    if (event.type != KeyEventType.KeyDown || event.isAltPressed || event.isCtrlPressed || event.isMetaPressed) return null
    val index = model.entries.indexOfFirst { it.key == model.markedKey }
    return when (event.key) {
        Key.DirectionUp -> (index - 1).coerceAtLeast(0)
        Key.DirectionDown -> (index + 1).coerceAtMost(model.entries.lastIndex)
        Key.MoveHome -> 0
        Key.MoveEnd -> model.entries.lastIndex
        else -> null
    }
}

/**
 * The list of screens, variants and dialogs of a UI wireframe model: one tab stop, Up/Down/Home/End choose a view.
 * Plain Compose without popups or tooltips, so it never has to draw over the heavyweight diagram canvas.
 * A change of [focusSerial] moves the keyboard focus here.
 */
@Composable
internal fun UiViewList(
    model: UiViewModel,
    strings: UiViewStrings,
    focusSerial: Int,
    onChoose: (String) -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val handledSerial = remember { intArrayOf(focusSerial) }
    val ambiguous = remember(model.entries) { ambiguousScreenTitles(model.entries) }
    val markedIndex = model.entries.indexOfFirst { it.key == model.markedKey }
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(focusSerial) {
        if (focusSerial != handledSerial[0]) {
            handledSerial[0] = focusSerial
            focusRequester.requestFocus()
        }
    }
    LaunchedEffect(model.markedKey, model.entries) {
        if (markedIndex < 0) return@LaunchedEffect
        val layout = listState.layoutInfo
        val fully =
            layout.visibleItemsInfo.any {
                it.index == markedIndex && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
            }
        if (!fully) listState.scrollToItem(markedIndex)
    }

    Column(modifier = modifier.testTag(UI_VIEW_LIST_TAG).background(colors.surface)) {
        Column(modifier = Modifier.leaveRoomForRows().verticalScroll(rememberScrollState())) {
            Text(
                text = strings.heading.format(markedIndex + 1, model.total),
                color = colors.onSurface,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics { heading() },
            )
            val notice = uiViewNoticeText(model = model, strings = strings)
            val hints =
                listOfNotNull(
                    strings.truncated.format(model.total).takeIf { model.total > model.entries.size },
                    strings.duplicateFileName.takeIf { model.duplicateKey },
                )
            notice?.let { UiViewNote(it) }
            // The button comes before the other hints, so that it is visible without scrolling in a low list.
            if (model.notice == UiViewNotice.FALLBACK) {
                OutlinedButton(
                    onClick = {
                        onKeep()
                        if (model.total > 1) focusRequester.requestFocus()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.padding(horizontal = 8.dp).sizeIn(minWidth = 24.dp, minHeight = 24.dp),
                ) {
                    IconLabel(action = ButtonAction.ACCEPT, text = strings.keep, compact = true, fontSize = 11.sp)
                }
            }
            hints.forEach { UiViewNote(it) }
        }
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { event ->
                        val target = listKeyTarget(event = event, model = model) ?: return@onKeyEvent false
                        model.entries.getOrNull(target)?.let { if (it.key != model.markedKey) onChoose(it.key) }
                        true
                    }.focusable()
                    .selectableGroup()
                    .semantics { contentDescription = strings.listLabel },
        ) {
            itemsIndexed(model.entries, key = { _, entry -> entry.key }) { index, entry ->
                val selected = index == markedIndex
                val text = uiViewRowText(entry = entry, ambiguous = ambiguous, strings = strings)
                val description = uiViewLabel(entry = entry, ambiguous = ambiguous, strings = strings)
                val frame = if (selected && focused) colors.primary else Color.Transparent
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .heightIn(min = 32.dp)
                            .background(if (selected) colors.secondaryContainer else Color.Transparent)
                            .border(width = 2.dp, color = frame)
                            // The list is the one tab stop; the rows are not focusable themselves.
                            .focusProperties { canFocus = false }
                            .selectable(selected = selected) {
                                focusRequester.requestFocus()
                                onChoose(entry.key)
                            }.semantics { contentDescription = description },
                ) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(if (selected) colors.primary else Color.Transparent))
                    Text(
                        text = text,
                        color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.padding(
                                start = if (entry.kind == UiArtefactKind.Screen) 6.dp else 22.dp,
                                end = 6.dp,
                                top = 4.dp,
                                bottom = 4.dp,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun UiViewNote(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private const val MAX_SHOWN_WARNINGS = 20
private const val MAX_WARNING_LENGTH = 300

/** Layout hints of a UI wireframe model, collapsed to their number; never an overlay on the diagram. */
@Composable
internal fun UiWarningsStrip(
    warnings: List<String>,
    strings: UiViewStrings,
    modifier: Modifier = Modifier,
) {
    if (warnings.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        // no-icon: DISCLOSURE
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.sizeIn(minWidth = 24.dp, minHeight = 24.dp),
        ) {
            Text(
                (if (expanded) "\u25BE " else "\u25B8 ") +
                    (if (warnings.size == 1) strings.oneWarning else strings.warningsCount.format(warnings.size)),
                fontSize = 12.sp,
            )
        }
        if (expanded) {
            Column(
                modifier =
                    Modifier
                        .heightIn(max = 120.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
            ) {
                warnings.take(MAX_SHOWN_WARNINGS).forEach {
                    Text(it.take(MAX_WARNING_LENGTH), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                if (warnings.size > MAX_SHOWN_WARNINGS) {
                    Text(
                        strings.moreWarnings.format(warnings.size - MAX_SHOWN_WARNINGS),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
