package dev.kuml.desktop.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuml.desktop.i18n.Strings
import dev.kuml.desktop.preview.ImageFormat
import dev.kuml.desktop.preview.PREVIEW_NAV_KEY
import dev.kuml.desktop.preview.PreviewNavigation
import dev.kuml.desktop.preview.UiViewList
import dev.kuml.desktop.preview.UiViewModel
import dev.kuml.desktop.preview.UiWarningsStrip
import dev.kuml.desktop.preview.ViewListLayout
import dev.kuml.desktop.preview.ZoomToolbar
import dev.kuml.desktop.preview.createPreviewCanvas
import dev.kuml.desktop.preview.parseSvg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.svg.SVGDocument
import javax.swing.SwingUtilities

/**
 * Diagram column of the Knowledge Workspace viewer (V3.6.4).
 *
 * Conditionally mounts the Batik `JSVGCanvas` [SwingPanel] only when [docSvg] is
 * non-null; empty/error/loading states are pure Compose [Text]. This avoids the
 * heavyweight-over-lightweight paint-order problem documented on
 * `dev.kuml.desktop.preview.PreviewPane` (the same reason the single-file editor
 * shows errors in the `StatusBar` rather than as a Compose overlay on the canvas).
 */
@Composable
fun WorkspacePreviewPane(
    docSvg: String?,
    docError: String?,
    isRendering: Boolean,
    hasSelection: Boolean,
    strings: Strings,
    modifier: Modifier = Modifier,
    onExport: ((ImageFormat) -> Unit)? = null,
) {
    WorkspacePreviewPane(
        docSvg = docSvg,
        docError = docError,
        isRendering = isRendering,
        hasSelection = hasSelection,
        strings = strings,
        modifier = modifier,
        onExport = onExport,
        views = UiViewModel(),
        focusSerial = 0,
        onChooseView = {},
        onKeepView = {},
    )
}

@Composable
internal fun WorkspacePreviewPane(
    docSvg: String?,
    docError: String?,
    isRendering: Boolean,
    hasSelection: Boolean,
    strings: Strings,
    modifier: Modifier,
    onExport: ((ImageFormat) -> Unit)?,
    views: UiViewModel,
    focusSerial: Int,
    onChooseView: (String) -> Unit,
    onKeepView: () -> Unit,
) {
    when {
        docSvg != null ->
            SvgCanvas(
                svg = docSvg,
                docError = docError,
                strings = strings,
                modifier = modifier,
                onExport = onExport,
                views = views,
                focusSerial = focusSerial,
                onChooseView = onChooseView,
                onKeepView = onKeepView,
            )
        docError != null -> MessageBox(text = docError, color = Color(0xFFCC0000), modifier = modifier)
        isRendering -> MessageBox(text = strings.statusRendering, color = Color.Gray, modifier = modifier)
        hasSelection -> MessageBox(text = strings.previewProseEmpty, color = Color.Gray, modifier = modifier)
        else -> MessageBox(text = strings.statusNoDiagram, color = Color.Gray, modifier = modifier)
    }
}

@Composable
private fun SvgCanvas(
    svg: String,
    docError: String?,
    strings: Strings,
    modifier: Modifier,
    onExport: ((ImageFormat) -> Unit)?,
    views: UiViewModel,
    focusSerial: Int,
    onChooseView: (String) -> Unit,
    onKeepView: () -> Unit,
) {
    val canvas = remember { createPreviewCanvas() }
    // (svg, view key) of the loaded document.
    val loaded = remember { arrayOfNulls<Pair<String, String?>>(1) }
    val viewKey = views.shownKey
    LaunchedEffect(svg, viewKey) {
        val doc: SVGDocument? = withContext(Dispatchers.IO) { parseSvg(svg) }
        if (doc != null) {
            val previous = loaded[0]
            if (previous == svg to viewKey) return@LaunchedEffect
            loaded[0] = svg to viewKey
            SwingUtilities.invokeLater {
                val navigation = canvas.getClientProperty(PREVIEW_NAV_KEY) as? PreviewNavigation
                if (previous != null && previous.first == svg) {
                    navigation?.fit?.invoke()
                    return@invokeLater
                }
                if (previous != null && previous.second != viewKey) navigation?.fitNextDocument?.invoke()
                canvas.setSVGDocument(doc)
            }
        }
    }
    Column(modifier = modifier.fillMaxSize()) {
        // A Knowledge-Workspace document is Markdown, not a script: the LaTeX button stays visible but disabled, with the reason.
        ZoomToolbar(
            canvas = canvas,
            strings = strings,
            exportSvg = svg,
            onExport = onExport,
            latexDisabledReason = strings.latexExport.needsScript,
        )
        ViewListLayout(
            listVisible = views.visible,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            list = {
                UiViewList(
                    model = views,
                    strings = strings.previewView.uiViews,
                    focusSerial = focusSerial,
                    onChoose = onChooseView,
                    onKeep = onKeepView,
                )
            },
        ) {
            SwingPanel(factory = { canvas }, modifier = Modifier.fillMaxSize())
        }
        // The image is the last good one; the error of the current text is named below it (never as an overlay).
        if (docError != null) {
            Text(
                text = docError,
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .heightIn(max = 100.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        UiWarningsStrip(warnings = views.warnings, strings = strings.previewView.uiViews)
    }
}

@Composable
private fun MessageBox(
    text: String,
    color: Color,
    modifier: Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, color = color, modifier = Modifier.padding(16.dp))
    }
}
