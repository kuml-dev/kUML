package dev.kuml.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import dev.kuml.ai.vault.ApiKeyVault
import dev.kuml.cli.workspace.WorkspacePdfExport
import dev.kuml.desktop.ai.AiPanel
import dev.kuml.desktop.ai.AiPanelState
import dev.kuml.desktop.ai.settings.AiProviderSettingsDialog
import dev.kuml.desktop.editor.EditorActions
import dev.kuml.desktop.editor.EditorPane
import dev.kuml.desktop.editor.FindBar
import dev.kuml.desktop.i18n.Strings
import dev.kuml.desktop.io.AppSettingsStore
import dev.kuml.desktop.io.DialogDirs
import dev.kuml.desktop.io.FileMenu
import dev.kuml.desktop.io.UnsavedChoice
import dev.kuml.desktop.io.UnsavedSaveTarget
import dev.kuml.desktop.io.unsavedSaveTargetFor
import dev.kuml.desktop.mcp.DesktopMcpServerManager
import dev.kuml.desktop.mcp.DesktopMcpTools
import dev.kuml.desktop.mcp.McpActivityIndicator
import dev.kuml.desktop.mcp.McpActivityTracker
import dev.kuml.desktop.mcp.McpNotice
import dev.kuml.desktop.mcp.McpRenderPort
import dev.kuml.desktop.mcp.McpServerDialog
import dev.kuml.desktop.mcp.McpServerStatus
import dev.kuml.desktop.mcp.McpTokenStore
import dev.kuml.desktop.mcp.McpValidatePort
import dev.kuml.desktop.mcp.SystemClipboardWriter
import dev.kuml.desktop.mcp.desktopMcpRegistry
import dev.kuml.desktop.plugins.PluginManagerPane
import dev.kuml.desktop.preview.ExportSaveResult
import dev.kuml.desktop.preview.ImageFormat
import dev.kuml.desktop.preview.LatexExportRequest
import dev.kuml.desktop.preview.LatexMode
import dev.kuml.desktop.preview.LatexRenderOutcome
import dev.kuml.desktop.preview.PreviewPane
import dev.kuml.desktop.preview.UiViewModel
import dev.kuml.desktop.preview.UiViewNotice
import dev.kuml.desktop.preview.chooseLatexFile
import dev.kuml.desktop.preview.exportTarget
import dev.kuml.desktop.preview.isStandalone
import dev.kuml.desktop.preview.latexModeOf
import dev.kuml.desktop.preview.latexSuggestedFileName
import dev.kuml.desktop.preview.latexUnavailableReason
import dev.kuml.desktop.preview.latexUnavailableText
import dev.kuml.desktop.preview.renderLatex
import dev.kuml.desktop.preview.saveLatex
import dev.kuml.desktop.preview.saveShownDiagram
import dev.kuml.desktop.preview.shownSvg
import dev.kuml.desktop.preview.singleFileSvg
import dev.kuml.desktop.preview.stepViewKey
import dev.kuml.desktop.preview.uiViewModel
import dev.kuml.desktop.render.DesktopRenderController
import dev.kuml.desktop.render.DesktopRenderPipeline
import dev.kuml.desktop.render.RenderInputs
import dev.kuml.desktop.render.UI_VIEW_RENDER_DELAY_MS
import dev.kuml.desktop.simulation.SimulationSession
import dev.kuml.desktop.simulation.SimulationStartResult
import dev.kuml.desktop.simulation.SimulationStatus
import dev.kuml.desktop.simulation.payloadErrorText
import dev.kuml.desktop.state.rememberAppSettingsBinding
import dev.kuml.desktop.ui.ButtonAction
import dev.kuml.desktop.ui.IconLabel
import dev.kuml.desktop.ui.IconTooltipButton
import dev.kuml.desktop.ui.KumlIcons
import dev.kuml.desktop.ui.LatexDialogState
import dev.kuml.desktop.ui.LatexExportDialog
import dev.kuml.desktop.ui.ResizableSplit
import dev.kuml.desktop.ui.UiViewShortcut
import dev.kuml.desktop.ui.menu.MenuEntryId
import dev.kuml.desktop.ui.menu.applySubmenuIcons
import dev.kuml.desktop.ui.menu.menuIcon
import dev.kuml.desktop.ui.menu.menuIconToSwing
import dev.kuml.desktop.ui.platformShortcut
import dev.kuml.desktop.ui.tooltipStart
import dev.kuml.desktop.ui.uiViewShortcut
import dev.kuml.desktop.workspace.EngineeringFileScanner
import dev.kuml.desktop.workspace.EngineeringWorkspaceScreen
import dev.kuml.desktop.workspace.KnowledgeWorkspaceScreen
import dev.kuml.desktop.workspace.NewWorkspaceDialog
import dev.kuml.desktop.workspace.OpenWorkspace
import dev.kuml.desktop.workspace.PdfExportDialog
import dev.kuml.desktop.workspace.PdfExportFormState
import dev.kuml.desktop.workspace.TrustDialog
import dev.kuml.desktop.workspace.WorkspaceChangeEffect
import dev.kuml.desktop.workspace.WorkspaceLatexExportDialog
import dev.kuml.desktop.workspace.WorkspaceModeChooserDialog
import dev.kuml.desktop.workspace.WorkspaceOpener
import dev.kuml.desktop.workspace.WorkspaceState
import dev.kuml.desktop.workspace.WorkspaceTrust
import dev.kuml.mcp.McpRequestHandler
import dev.kuml.mcp.McpServerInfo
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.workspace.OkfWriteResult
import dev.kuml.workspace.WorkspaceMode
import dev.kuml.workspace.WorkspaceScanner
import dev.kuml.workspace.WorkspaceWriteGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JOptionPane

/**
 * Pure decision of how long to debounce a render for the given [RenderInputs] transition
 * (V3.7.4, design review P6). Extracted out of the `LaunchedEffect(controller)` collector below
 * specifically so it is unit-testable without a Compose runtime (see the cross-cutting
 * pure-function-extraction note in the plan — `kuml-desktop` has no Compose UI test harness).
 *
 * Only an actual script EDIT (the user typing) gets the debounce — a theme switch, a watermark
 * toggle, or the very first emission (previousScript == null, i.e. app/document just opened)
 * all render immediately, since none of those originate from a keystroke stream that benefits
 * from coalescing.
 */
internal fun renderDelayFor(
    previousScript: String?,
    inputs: RenderInputs,
    previousArtefact: String? = inputs.uiArtefact,
    previousSerial: Int = inputs.uiDocumentSerial,
): Long =
    when {
        previousScript == null -> 0L
        previousScript != inputs.script -> DesktopRenderController.DEFAULT_DEBOUNCE_MS
        // Only another view of the same document was chosen.
        previousArtefact != inputs.uiArtefact && previousSerial == inputs.uiDocumentSerial -> UI_VIEW_RENDER_DELAY_MS
        else -> 0L
    }

/**
 * Pure mapping from a [WorkspaceWriteGuard.Rejection] reason to its user-facing message
 * (bugfix, review finding) — extracted out of `reportKnowledgeSaveResult`'s `when` so the
 * exact cause→message mapping is unit-testable without a Compose/Swing harness, same
 * reasoning as [renderDelayFor] above. Every rejection used to be reported with
 * [Strings.docSaveOutsideRoot] regardless of the actual [WorkspaceWriteGuard.Rejection]
 * value, actively misleading the diagnosis for e.g. a `SYMLINK` rejection.
 */
internal fun rejectionMessage(
    rejection: WorkspaceWriteGuard.Rejection,
    strings: Strings,
): String =
    when (rejection) {
        WorkspaceWriteGuard.Rejection.OUTSIDE_ROOT -> strings.docSaveOutsideRoot
        WorkspaceWriteGuard.Rejection.SYMLINK -> strings.docSaveRejectedSymlink
        WorkspaceWriteGuard.Rejection.NOT_A_REGULAR_FILE -> strings.docSaveRejectedNotRegularFile
        WorkspaceWriteGuard.Rejection.UNKNOWN_DOCUMENT -> strings.docSaveRejectedUnknownDocument
        WorkspaceWriteGuard.Rejection.IO_ERROR -> strings.docSaveRejectedIoError
    }

/** Protocol revision of the desktop's Streamable-HTTP MCP endpoint (tool annotations need >= 2025-03-26). */
private const val DESKTOP_MCP_PROTOCOL_VERSION = "2025-03-26"

private const val SUBMENU_ICON_ATTEMPTS = 10
private const val SUBMENU_ICON_RETRY_MS = 100L
private const val STATUS_NOTICE_MS = 6_000L

/** What a Simulate request does for the diagram currently shown. */
enum class SimulateRequestOutcome { START, REFUSE_UNSUPPORTED }

/**
 * Decides a Simulate request from one snapshot of the render result: a diagram is refused only when one
 * was rendered ([lastSvg] not blank) and it is known not to be simulatable. With no diagram yet, or after a
 * render error, the request goes through to the session start, which reports the precise failure.
 */
internal fun simulateRequestOutcome(
    lastSvg: String,
    simulatable: Boolean,
): SimulateRequestOutcome =
    if (lastSvg.isNotBlank() && !simulatable) SimulateRequestOutcome.REFUSE_UNSUPPORTED else SimulateRequestOutcome.START

/**
 * One open LaTeX export dialog: the script and file name as they were at the click (the export is of exactly
 * that text), the first render in the preselected mode, and what the dialog shows.
 */
private class LatexDialogSession(
    val script: String,
    val baseName: String,
    val themeName: String,
    val initialMode: LatexMode,
    val firstRender: LatexRenderOutcome.Ready,
) {
    val dialogState =
        LatexDialogState(
            initialMode = initialMode,
            diagramCount = firstRender.diagramCount,
            firstDiagramName = firstRender.firstDiagramName,
        )
}

/**
 * Top-Level-Composable für das kUML Desktop Hauptfenster.
 * Deklariert die native [MenuBar] und legt [EditorPane] + [PreviewPane] nebeneinander.
 */
@Composable
fun FrameWindowScope.MainWindow(
    state: AppState,
    store: AppSettingsStore,
    vault: ApiKeyVault,
    onQuit: () -> Unit = {},
) {
    val strings = Strings.forLanguage(state.language)
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { DesktopRenderController(state = state, scope = scope) }
    val aiState = remember { AiPanelState(appState = state, scope = scope, vault = vault) }
    var showPluginManager by remember { mutableStateOf(false) }
    // V3.7.1 — AI provider settings dialog
    var showAiProviderSettings by remember { mutableStateOf(false) }
    // P6, design review — About dialog (the strings already existed, the dialog didn't).
    var showAboutDialog by remember { mutableStateOf(false) }
    // P2, design review — handle to the currently-mounted EditorPane's undo/redo, so the
    // Edit menu can wire real Undo/Redo instead of the previous `/* V3.0.11 */` no-ops.
    var editorActions by remember { mutableStateOf<EditorActions?>(null) }
    var showMcpDialog by remember { mutableStateOf(false) }

    // V3.6.4 — Knowledge Workspace viewer: the pending dialogs gating the opening of a workspace
    // live in AppState.pendingWorkspaceOpen (shared with the MCP tool kuml_desktop_workspace_open).

    // V3.x (FT-Desktop-New-Workspace) — "New Workspace…" scaffold dialog.
    var showNewWorkspaceDialog by remember { mutableStateOf(false) }

    // Wave F — "Export Workspace ▸ As PDF…" dialog.
    // The request carries the initial form: the File menu opens with the whole workspace, the per-document
    // icon in the document header with the scope set to that document.
    var pdfDialogRequest by remember { mutableStateOf<PdfExportFormState?>(null) }
    // "Export Workspace ▸ As LaTeX…" dialog (Knowledge and Engineering workspaces).
    var workspaceLatexDialogOpen by remember { mutableStateOf(false) }
    // LaTeX (TikZ) export: the open mode dialog, and a guard against a second click while the first render runs.
    var latexDialog by remember { mutableStateOf<LatexDialogSession?>(null) }
    var latexBusy by remember { mutableStateOf(false) }

    rememberAppSettingsBinding(state = state, store = store)

    // Local MCP server (Werkzeuge ▸ MCP-Server…). Off unless the persisted switch is on; the
    // tools read/write this window's live script through the same controller/editor handle the
    // UI itself uses.
    val currentStrings = rememberUpdatedState(strings)
    val mcpTools =
        remember(controller) {
            DesktopMcpTools(
                state = state,
                strings = { currentStrings.value },
                render = McpRenderPort { inputs -> controller.renderNow(inputs = inputs) },
                validate = McpValidatePort { script -> DesktopRenderPipeline.validate(script = script) },
                editorActions = { editorActions },
                onNotice = { notice -> state.mcpNotice = notice },
            )
        }
    val mcpManager =
        remember(mcpTools) {
            DesktopMcpServerManager(
                state = state,
                tokenStore = McpTokenStore(),
                handlerFactory = {
                    McpRequestHandler(
                        registry = desktopMcpRegistry(tools = mcpTools),
                        serverInfo = McpServerInfo(name = "kuml-desktop", version = AppVersion.current),
                        protocolVersion = DESKTOP_MCP_PROTOCOL_VERSION,
                    )
                },
            )
        }
    LaunchedEffect(mcpManager, state.mcpServerEnabled) { mcpManager.apply(enabled = state.mcpServerEnabled) }
    DisposableEffect(mcpManager) {
        state.mcpShutdown = { mcpManager.stop() }
        onDispose {
            mcpManager.stop()
            state.mcpShutdown = null
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.cancel() }
    }

    // V3.7.4 (design review P6) — the ONE render trigger, replacing the previous single
    // call site inside EditorPane's DocumentListener (which meant a theme/watermark change,
    // or ViewMode.DIAGRAM where EditorPane isn't even composed, never re-rendered anything
    // until the next keystroke). RenderInputs bundles every input a render actually depends
    // on; distinctUntilChanged() skips a redundant re-render on an unrelated recomposition
    // that happens not to change any of the three fields.
    //
    // snapshotFlow emits once immediately on collection start, which also fixes the
    // "welcome script never rendered" gap: state.script == the initial script at mount time,
    // so the very first emission already renders it, rather than waiting for a first edit
    // that (for the placeholder welcome script) may never happen.
    //
    // Keyed on `controller` (not Unit) — this effect owns `controller`'s only render calls,
    // so if the controller instance were ever replaced, the effect must restart against the
    // new one rather than silently keep driving a stale controller for the rest of the
    // composition's lifetime.
    LaunchedEffect(controller) {
        var previous: RenderInputs? = null
        snapshotFlow {
            RenderInputs(
                script = state.script,
                themeName = state.theme,
                watermark = state.showWatermark,
                uiArtefact = state.uiWantedKey,
                uiDocumentSerial = state.uiDocumentSerial,
            )
        }.distinctUntilChanged()
            .collect { inputs ->
                val delayMs =
                    renderDelayFor(
                        previousScript = previous?.script,
                        inputs = inputs,
                        previousArtefact = previous?.uiArtefact,
                        previousSerial = previous?.uiDocumentSerial ?: inputs.uiDocumentSerial,
                    )
                previous = inputs
                controller.scheduleRender(inputs = inputs, delayMs = delayMs)
            }
    }

    val windowHandle: java.awt.Window? = window

    // V3.6.4 — Knowledge Workspace viewer: mode dispatch + trust gate.
    //
    // WorkspaceScanner only reads/parses Markdown (no script evaluation), so scanning
    // ahead of the trust decision is safe — it's needed to know KNOWLEDGE/ENGINEERING/
    // UNKNOWN before deciding what to show. The trust gate itself runs strictly before
    // any document is selected/rendered, i.e. before any `kuml` block is evaluated.
    //
    // Shared with the MCP tool kuml_desktop_workspace_open via WorkspaceOpener: an open workspace in
    // the UI is always a trusted one; only the trust dialog's "Trust" button grants trust.
    fun applyDecision(decision: WorkspaceOpener.Decision) {
        when (decision) {
            is WorkspaceOpener.Decision.Open ->
                scope.launch {
                    val files =
                        if (decision.mode == WorkspaceMode.ENGINEERING) {
                            withContext(Dispatchers.IO) { EngineeringFileScanner.scan(decision.workspace.root) }
                        } else {
                            emptyList()
                        }
                    state.openWorkspace =
                        WorkspaceOpener.materialize(workspace = decision.workspace, mode = decision.mode, engineeringFiles = files)
                }
            is WorkspaceOpener.Decision.NeedsTrust ->
                state.pendingWorkspaceOpen =
                    PendingWorkspaceOpen.Trust(
                        workspace = decision.workspace,
                        forcedMode = decision.forcedMode,
                        requestedByMcp = false,
                    )
            is WorkspaceOpener.Decision.NeedsMode -> state.pendingWorkspaceOpen = PendingWorkspaceOpen.ChooseMode(decision.workspace)
        }
    }

    fun openWorkspaceDirectory(dir: File) {
        scope.launch {
            val workspace = withContext(Dispatchers.IO) { WorkspaceScanner.scan(root = dir) }
            val trusted = WorkspaceTrust.isTrusted(trustedPaths = state.trustedWorkspaces, root = dir)
            applyDecision(WorkspaceOpener.decide(workspace = workspace, trusted = trusted))
        }
    }

    fun saveCurrentFile(): Boolean {
        val file = state.currentFile
        return if (file != null) {
            FileMenu.writeScript(file = file, content = state.script)
            state.markSaved(file)
            true
        } else {
            val chosen =
                FileMenu.chooseSave(
                    parent = windowHandle,
                    initialDir = DialogDirs.resolve(stored = state.lastOpenDir),
                    suggestedName = "diagram.kuml.kts",
                    strings = strings,
                )
            if (chosen != null) {
                FileMenu.writeScript(file = chosen, content = state.script)
                state.markSaved(chosen)
                true
            } else {
                false
            }
        }
    }

    // V-next — editable Knowledge Workspace documents: surfaces a save outcome the
    // banner/tree dirty-marker can't show on their own (a refused write, an I/O failure, or
    // the too-large cap) as a modal dialog. `Written`/`Blocked` need no dialog here — the
    // banner and the tree's dirty marker already reflect them (see `WorkspaceState.save`).
    // Save-as-image for the toolbar buttons AND the File menu: one source ([shownSvg]) and one save path
    // ([saveShownDiagram]). The SVG is read at click time, never cached, so the export is what is on screen now.
    fun exportShownImage(format: ImageFormat) {
        val knowledge = state.openWorkspace as? OpenWorkspace.Knowledge
        val svg =
            shownSvg(
                workspaceMode = knowledge != null,
                docSvg = knowledge?.state?.docSvg,
                lastSvg =
                    singleFileSvg(
                        simulationBaseSvg = state.simulation?.baseSvg,
                        lastSvg = state.lastSvg,
                        fallbackStatic = state.simulationPreviewFallback,
                    ),
            )
        val baseName = FileMenu.exportBaseName(if (knowledge != null) knowledge.state.selected?.file else state.currentFile)
        // The suffix follows the image that is shown, not the choice (which may still be rendering).
        val suffix =
            when {
                knowledge != null ->
                    knowledge.state.docUi
                        ?.info
                        ?.fileSuffix
                state.simulation == null || state.simulationPreviewFallback -> state.uiView?.info?.fileSuffix
                else -> null
            }
        val target = exportTarget(format = format, svg = svg, baseName = baseName, suffix = suffix) ?: return
        val result =
            saveShownDiagram(
                parent = windowHandle,
                initialDir = DialogDirs.resolve(stored = state.lastExportDir),
                target = target,
                strings = strings,
            )
        if (result is ExportSaveResult.Saved) state.noteExported(result.file)
        if (result is ExportSaveResult.Failed) {
            JOptionPane.showMessageDialog(windowHandle, strings.previewExport.saveFailed.format(result.message))
        }
    }

    // LaTeX export. Always generated from the script text (editor buffer), never from the SVG on screen, so a
    // running simulation can not leak into the file. Available for a single file and for an Engineering workspace
    // (both edit a script); a Knowledge-Workspace document is Markdown.
    val latexReason =
        latexUnavailableReason(
            hasRenderedDiagram = state.lastSvg.isNotBlank(),
            renderFailed = state.lastError != null,
            latexCapable = state.lastDiagramLatexCapable,
            sourceIsScript = state.openWorkspace !is OpenWorkspace.Knowledge,
        )

    fun showLatexFailure(message: String) {
        JOptionPane.showMessageDialog(windowHandle, strings.previewExport.saveFailed.format(message))
    }

    // Step 1: render once in the remembered mode (this also tells how many diagrams the script holds), then ask.
    fun exportLatex() {
        if (latexReason != null || latexBusy) return
        val script = state.script
        val theme = state.theme
        val initialMode = latexModeOf(state.latexStandalone)
        val baseName = FileMenu.exportBaseName(state.currentFile)
        latexBusy = true
        scope.launch {
            try {
                val outcome =
                    withContext(Dispatchers.IO) {
                        renderLatex(
                            request = LatexExportRequest(script = script, themeName = theme, standalone = initialMode.isStandalone()),
                        )
                    }
                when (outcome) {
                    is LatexRenderOutcome.Failed -> showLatexFailure(outcome.message)
                    is LatexRenderOutcome.Ready ->
                        latexDialog =
                            LatexDialogSession(
                                script = script,
                                baseName = baseName,
                                themeName = theme,
                                initialMode = initialMode,
                                firstRender = outcome,
                            )
                }
            } finally {
                latexBusy = false
            }
        }
    }

    // Step 2: the dialog was confirmed. The chosen mode is remembered now (not on Cancel); the file chooser comes
    // after the dialog. A changed mode needs one more render. Success is silent, like SVG and PNG.
    fun confirmLatexExport(
        session: LatexDialogSession,
        mode: LatexMode,
    ) {
        latexDialog = null
        state.latexStandalone = mode.isStandalone()
        scope.launch {
            val outcome =
                if (mode == session.initialMode) {
                    session.firstRender
                } else {
                    withContext(Dispatchers.IO) {
                        renderLatex(
                            request =
                                LatexExportRequest(
                                    script = session.script,
                                    themeName = session.themeName,
                                    standalone = mode.isStandalone(),
                                ),
                        )
                    }
                }
            when (outcome) {
                is LatexRenderOutcome.Failed -> showLatexFailure(outcome.message)
                is LatexRenderOutcome.Ready -> {
                    val result =
                        withContext(Dispatchers.IO) {
                            val chosen =
                                chooseLatexFile(
                                    parent = windowHandle,
                                    initialDir = DialogDirs.resolve(stored = state.lastExportDir),
                                    suggestedName = latexSuggestedFileName(session.baseName),
                                    strings = strings,
                                )
                            chosen?.let { saveLatex(file = it, tex = outcome.tex) }
                        }
                    if (result is ExportSaveResult.Saved) state.noteExported(result.file)
                    if (result is ExportSaveResult.Failed) showLatexFailure(result.message)
                }
            }
        }
    }

    val latexToolbarHandler: (() -> Unit)? = if (latexReason == null) ({ exportLatex() }) else null
    val latexToolbarReason: String? = latexReason?.let { latexUnavailableText(reason = it, strings = strings) }

    fun reportKnowledgeSaveResult(result: OkfWriteResult) {
        val message =
            when (result) {
                is OkfWriteResult.Written, is OkfWriteResult.Blocked -> null
                is OkfWriteResult.Rejected -> rejectionMessage(rejection = result.rejection, strings = strings)
                is OkfWriteResult.CreateRejected -> strings.docSaveIoError.format(result.rejection.name)
                is OkfWriteResult.TooLarge -> strings.docSaveIoError.format("${result.bytes} > ${result.limit} bytes")
                is OkfWriteResult.Failed -> strings.docSaveIoError.format(result.cause.message ?: result.cause.javaClass.simpleName)
            }
        if (message != null) {
            JOptionPane.showMessageDialog(windowHandle, message)
        }
    }

    // V-next — saves the currently open Knowledge Workspace document, if any. Unlike
    // `saveCurrentFile` this is inherently asynchronous (`WorkspaceState.save` is `suspend`
    // — it validates and writes on `Dispatchers.IO`), so callers that need to gate a
    // follow-up action on success (`confirmUnsavedAndThen`) do so inside the `scope.launch`
    // block themselves rather than through this function's return value.
    fun saveKnowledgeDoc(knowledgeState: WorkspaceState) {
        scope.launch {
            val result = knowledgeState.save(themeName = state.theme, strings = strings, watermark = state.showWatermark)
            reportKnowledgeSaveResult(result)
        }
    }

    fun confirmUnsavedAndThen(action: () -> Unit) {
        val knowledgeState = (state.openWorkspace as? OpenWorkspace.Knowledge)?.state
        val knowledgeDirtyNow = knowledgeState?.isDirty == true
        // Bugfix (review finding) — this used to branch on "is a Knowledge Workspace open at
        // all" (`knowledgeState != null`), not on whether IT is actually dirty; see
        // `unsavedSaveTargetFor`'s KDoc for the failure this caused.
        val saveTarget = unsavedSaveTargetFor(scriptDirty = state.isDirty, knowledgeDirty = knowledgeDirtyNow)
        if (saveTarget == UnsavedSaveTarget.NONE) {
            action()
            return
        }
        val choice = FileMenu.confirmUnsaved(parent = windowHandle, strings = strings)
        val needsKnowledgeSave = saveTarget == UnsavedSaveTarget.KNOWLEDGE || saveTarget == UnsavedSaveTarget.BOTH
        if (choice == UnsavedChoice.SAVE && needsKnowledgeSave && knowledgeState != null) {
            // Async save path: the follow-up `action` only runs once the write(s) have
            // actually succeeded — a `Blocked`/`Rejected`/`Failed` result must NOT proceed
            // with whatever the user was about to do (switch documents, close the workspace,
            // quit). When BOTH buffers are dirty, the single-file script is saved right after
            // the Knowledge document, in sequence, before `action` runs.
            scope.launch {
                val result = knowledgeState.save(themeName = state.theme, strings = strings, watermark = state.showWatermark)
                reportKnowledgeSaveResult(result)
                if (result is OkfWriteResult.Written) {
                    val scriptSaveOk = saveTarget != UnsavedSaveTarget.BOTH || saveCurrentFile()
                    if (scriptSaveOk) action()
                }
            }
            return
        }
        val saveSucceeded = choice == UnsavedChoice.SAVE && saveCurrentFile()
        // Bugfix (review finding) — DISCARD used to proceed with `action()` while leaving
        // whichever buffer(s) `saveTarget` identified as dirty untouched: the plain script's
        // `state.isDirty` stayed `true` forever (nothing here ever reset it outside of a
        // fresh load), and an open Knowledge document's derived `isDirty` stayed `true`
        // because its `buffer` was never reverted. Either one re-armed this very dialog on
        // the very next guarded action (e.g. the next tree click), so "Verwerfen" never
        // actually let the user proceed past it.
        //
        // Bugfix (review finding, round 3) — `state.isDirty = false` alone cleared the FLAG
        // but left `state.script` holding the discarded edits: an action that doesn't
        // overwrite `script` itself (Workspace öffnen/schließen, Beenden) then carried those
        // edits forward with no dirty marker to warn about them — silently reappearing if the
        // user came back to the plain editor, or silently dropped with no further prompt on
        // quit. `discardScriptChanges()` reverts `script` to its last saved/loaded baseline
        // AND clears the flag, mirroring `knowledgeState.discardChanges()` on the line below.
        if (choice == UnsavedChoice.DISCARD) {
            if (saveTarget == UnsavedSaveTarget.SCRIPT || saveTarget == UnsavedSaveTarget.BOTH) {
                state.discardScriptChanges()
            }
            if ((saveTarget == UnsavedSaveTarget.KNOWLEDGE || saveTarget == UnsavedSaveTarget.BOTH) && knowledgeState != null) {
                knowledgeState.discardChanges()
            }
        }
        if (FileMenu.shouldProceedAfterUnsavedChoice(choice = choice, saveSucceeded = saveSucceeded)) {
            action()
        }
    }

    // V3.x — Live-Simulation von Zustandsautomaten im Editor (Werkzeuge ▸ Simulieren, Ctrl+R).
    fun stopSimulation() {
        state.simulation?.close()
        state.simulation = null
    }

    fun startSimulation() {
        // Review fix — re-entrancy guard. The menu item's own `enabled` check below already
        // keeps a second Ctrl+R/click from firing while a start is in flight, but this is a
        // second, independent line of defense (belt-and-braces, not "either/or"): if this
        // function is ever invoked a second time before the first `scope.launch` below has
        // resolved — e.g. a future caller that doesn't go through the menu item at all — bail
        // out instead of racing two SimulationSession.start() calls, each spinning up its own
        // TimeLimitedGuardEvaluator thread pool, for `state.simulation` to overwrite one with
        // the other and leak the loser's pool for the JVM's lifetime.
        if (state.simulationStarting) return
        // Nacharbeit 23 — a diagram that is known not to be simulatable is refused without side effects
        // (no stop, no view-mode switch, no IO); the reason shows briefly in the status bar.
        if (simulateRequestOutcome(lastSvg = state.lastSvg, simulatable = state.lastDiagramSimulatable) ==
            SimulateRequestOutcome.REFUSE_UNSUPPORTED
        ) {
            state.statusNotice = strings.simUnsupportedDiagram
            state.statusNoticeSerial++
            return
        }
        stopSimulation()
        // Spez. A4 — a simulation needs the diagram visible; SOURCE-only leaves nothing to
        // highlight, so switch to SPLIT (never DIAGRAM — the user might still want the editor).
        if (state.viewMode == AppState.ViewMode.SOURCE) state.viewMode = AppState.ViewMode.SPLIT
        state.simulationStarting = true
        scope.launch {
            try {
                when (
                    val result =
                        withContext(Dispatchers.IO) {
                            SimulationSession.start(script = state.script, themeName = state.theme)
                        }
                ) {
                    is SimulationStartResult.Started -> state.simulation = result.session
                    is SimulationStartResult.Unsupported -> state.lastError = strings.simUnsupportedDiagram
                    is SimulationStartResult.Failed -> state.lastError = strings.simStartFailed.format(result.message)
                }
            } finally {
                state.simulationStarting = false
            }
        }
    }

    // V3.x — every session that ends without close() leaks a kuml-sandbox-guard-* thread pool.
    DisposableEffect(Unit) {
        onDispose {
            state.simulation?.close()
            state.simulation = null
        }
    }

    // P2, design review — `showsEditor` gates the plain single-file script editor's own
    // View-menu concepts (the ViewMode submenu, the status bar's segmented control): the
    // Knowledge Workspace's three-column layout never reads `state.viewMode` at all,
    // editing or not, so this stays exactly "not a Knowledge workspace" (unchanged since
    // V3.6.4 — see its remaining usages below).
    val showsEditor = state.openWorkspace !is OpenWorkspace.Knowledge

    // V-next — editable Knowledge Workspace documents: a second, INDEPENDENT editor
    // (`DocumentEditorPane`'s `SyntaxTextEditor`) is now mounted while a Knowledge document
    // is open AND its Read/Edit toggle is set to Edit — `editorActions` (Undo/Redo/Find)
    // wires to whichever of the two editors is actually mounted (never both at once: the
    // Knowledge screen replaces the single-file editor entirely — see `MainWindow`'s Row
    // below).
    val knowledgeEditing = (state.openWorkspace as? OpenWorkspace.Knowledge)?.state?.editing == true

    // Review fix — `showsEditor` alone doesn't cover ViewMode.DIAGRAM: EditorPane (and FindBar)
    // aren't composed at all there either (see the `if (state.viewMode != DIAGRAM)` gate around
    // EditorPane below), so `editorActions` is null in that mode too. Undo/Redo already fall
    // through safely because their `enabled` reads `editorActions?.canUndo?.value ?: false`,
    // which is false once null — but Find's onClick unconditionally set
    // `state.findBarOpen = true` regardless of whether an editor existed to show it against,
    // so pressing Ctrl+F in Diagram mode silently armed a find bar that popped up unannounced
    // the next time the user switched back to Split/Source.
    //
    // V-next: widened with `|| knowledgeEditing` so Undo/Redo/Find (which now also reads
    // `showsEditorPane`, not just `showsEditor` — see the Undo/Redo `Item`s below) become
    // available the moment a Knowledge document's Read/Edit toggle switches to Edit, exactly
    // like they would for the plain script editor.
    val showsEditorPane = (showsEditor && state.viewMode != AppState.ViewMode.DIAGRAM) || knowledgeEditing

    // Nacharbeit 23 — Compose's `Menu` has no icon parameter, so the two File submenus get their symbols
    // through the underlying JMenu. Re-applied (idempotently) for a few frames because Compose builds the
    // JMenuBar asynchronously and may rebuild submenus when the recent-files list or workspace changes.
    val exportWorkspaceSubmenuIcon = menuIconToSwing(id = MenuEntryId.FILE_EXPORT_WORKSPACE_MENU)
    val recentSubmenuIcon = menuIconToSwing(id = MenuEntryId.FILE_RECENT_MENU)
    LaunchedEffect(strings, exportWorkspaceSubmenuIcon, recentSubmenuIcon, state.recentFiles.size, state.openWorkspace) {
        repeat(SUBMENU_ICON_ATTEMPTS) {
            applySubmenuIcons(
                menuBar = window.jMenuBar,
                topMenuText = strings.menuFile,
                icons =
                    mapOf(
                        strings.menuFileExportWorkspace to exportWorkspaceSubmenuIcon,
                        strings.menuFileRecent to recentSubmenuIcon,
                    ),
            )
            delay(SUBMENU_ICON_RETRY_MS)
        }
    }

    // Nacharbeit 23 — the "not simulatable" reason is shown only after an attempt, fades after a few seconds
    // and is cleared by any edit of the script.
    LaunchedEffect(state.statusNotice, state.statusNoticeSerial) {
        if (state.statusNotice != null) {
            delay(STATUS_NOTICE_MS)
            state.statusNotice = null
        }
    }
    LaunchedEffect(state.script) { state.statusNotice = null }
    SideEffect { state.uiReturnFocus = { editorActions?.endFind?.invoke() } }

    // The view list of the active surface (UI wireframe models), for the menu "View > UI view".
    val knowledgeViews = (state.openWorkspace as? OpenWorkspace.Knowledge)?.state
    val uiViews =
        if (knowledgeViews != null) {
            uiViewModel(
                view = knowledgeViews.docUi,
                wantedKey = knowledgeViews.uiWantedKey,
                hasError = knowledgeViews.docError != null,
            )
        } else if (state.viewMode != AppState.ViewMode.SOURCE && state.simulation == null) {
            uiViewModel(
                view = state.uiView,
                wantedKey = state.uiWantedKey,
                hasError = state.lastError != null,
                currentSerial = state.uiDocumentSerial,
            )
        } else {
            UiViewModel()
        }

    fun stepUiView(delta: Int) {
        if (knowledgeViews != null) {
            stepViewKey(view = knowledgeViews.docUi, wantedKey = knowledgeViews.uiWantedKey, delta = delta)
                ?.let { knowledgeViews.uiWantedKey = it }
        } else {
            stepViewKey(view = state.uiView, wantedKey = state.uiWantedKey, delta = delta)?.let { state.uiWantedKey = it }
        }
    }

    MenuBar {
        Menu(strings.menuFile) {
            Item(
                strings.menuFileNew,
                icon = menuIcon(id = MenuEntryId.FILE_NEW),
                shortcut = platformShortcut(key = Key.N),
                onClick = { confirmUnsavedAndThen { state.newScript() } },
            )
            Item(strings.menuFileOpen, icon = menuIcon(id = MenuEntryId.FILE_OPEN), shortcut = platformShortcut(key = Key.O), onClick = {
                confirmUnsavedAndThen {
                    val file =
                        FileMenu.chooseOpen(
                            parent = windowHandle,
                            initialDir = DialogDirs.resolve(stored = state.lastOpenDir),
                            strings = strings,
                        )
                    if (file != null) {
                        state.loadFrom(file = file, content = FileMenu.readScript(file))
                        state.isDirty = false
                    }
                }
            })
            Item(strings.menuFileNewWorkspace, icon = menuIcon(id = MenuEntryId.FILE_NEW_WORKSPACE), onClick = {
                confirmUnsavedAndThen { showNewWorkspaceDialog = true }
            })
            Item(strings.menuFileOpenWorkspace, icon = menuIcon(id = MenuEntryId.FILE_OPEN_WORKSPACE), onClick = {
                confirmUnsavedAndThen {
                    val dir =
                        FileMenu.chooseOpenDirectory(
                            parent = windowHandle,
                            initialDir = DialogDirs.resolve(stored = state.lastOpenDir),
                            strings = strings,
                        )
                    if (dir != null) {
                        state.noteOpenedDir(dir)
                        openWorkspaceDirectory(dir)
                    }
                }
            })
            if (state.openWorkspace != null) {
                // V-next — closing a workspace with unsaved OKF-document changes now goes
                // through the same guard as everything else (previously ungated: a
                // still-dirty knowledge document was silently discarded).
                Item(
                    strings.menuFileCloseWorkspace,
                    icon = menuIcon(id = MenuEntryId.FILE_CLOSE_WORKSPACE),
                    onClick = { confirmUnsavedAndThen { state.openWorkspace = null } },
                )
            }
            // V-next — Ctrl+S now also saves the open Knowledge Workspace document, if any;
            // `menuFileSave` never had a shortcut before this welle.
            Item(
                strings.menuFileSave,
                icon = menuIcon(id = MenuEntryId.FILE_SAVE),
                shortcut = platformShortcut(key = Key.S),
                onClick = {
                    val knowledgeState = (state.openWorkspace as? OpenWorkspace.Knowledge)?.state
                    // Bugfix (review finding) — this used to route on "is a Knowledge
                    // Workspace open at all" (`knowledgeState != null`), ignoring which of
                    // the two independent dirty buffers (plain script vs. Knowledge
                    // document) actually needs saving; see `unsavedSaveTargetFor`'s KDoc for
                    // the identical bug already fixed in `confirmUnsavedAndThen`. A dirty
                    // script with a workspace merely open (nothing selected, or a clean
                    // document selected) used to route here and fail with "No document
                    // selected" instead of ever reaching `saveCurrentFile()`. When NEITHER
                    // buffer is dirty, fall back to the same choice this made before the fix
                    // (still harmless either way — both saves are idempotent) rather than
                    // forcing a Save-As dialog onto a workspace with no plain script file.
                    when (unsavedSaveTargetFor(scriptDirty = state.isDirty, knowledgeDirty = knowledgeState?.isDirty == true)) {
                        UnsavedSaveTarget.KNOWLEDGE -> knowledgeState?.let { saveKnowledgeDoc(it) }
                        UnsavedSaveTarget.SCRIPT -> saveCurrentFile()
                        UnsavedSaveTarget.BOTH -> {
                            knowledgeState?.let { saveKnowledgeDoc(it) }
                            saveCurrentFile()
                        }
                        UnsavedSaveTarget.NONE ->
                            if (knowledgeState != null) saveKnowledgeDoc(knowledgeState) else saveCurrentFile()
                    }
                },
            )
            Item(
                strings.menuFileSaveAs,
                icon =
                    menuIcon(
                        id = MenuEntryId.FILE_SAVE_AS,
                    ),
                shortcut = platformShortcut(key = Key.S, shift = true),
                onClick = {
                    val chosen =
                        FileMenu.chooseSave(
                            parent = windowHandle,
                            initialDir = DialogDirs.resolve(stored = state.lastOpenDir),
                            suggestedName = state.currentFile?.name ?: "diagram.kuml.kts",
                            strings = strings,
                        )
                    if (chosen != null) {
                        FileMenu.writeScript(file = chosen, content = state.script)
                        state.markSaved(chosen)
                    }
                },
            )
            Separator()
            // P3, design review — Export the rendered diagram. Disabled until something has
            // actually been rendered; SVG export is zero-dependency (state.lastSvg is already
            // an in-memory SVG string), PNG goes through the existing kuml-io-png renderer.
            val knowledgeOpen = state.openWorkspace as? OpenWorkspace.Knowledge
            val menuSvg =
                shownSvg(
                    workspaceMode = knowledgeOpen != null,
                    docSvg = knowledgeOpen?.state?.docSvg,
                    lastSvg =
                        singleFileSvg(
                            simulationBaseSvg = state.simulation?.baseSvg,
                            lastSvg = state.lastSvg,
                            fallbackStatic = state.simulationPreviewFallback,
                        ),
                )
            val exportEnabled = menuSvg != null
            Item(
                strings.menuFileExportSvg,
                icon = menuIcon(id = MenuEntryId.FILE_EXPORT_SVG, enabled = exportEnabled),
                enabled = exportEnabled,
                onClick = { exportShownImage(ImageFormat.SVG) },
            )
            Item(
                strings.menuFileExportPng,
                icon = menuIcon(id = MenuEntryId.FILE_EXPORT_PNG, enabled = exportEnabled),
                enabled = exportEnabled,
                onClick = { exportShownImage(ImageFormat.PNG) },
            )
            Item(
                strings.latexExport.menuItem,
                icon = menuIcon(id = MenuEntryId.FILE_EXPORT_LATEX, enabled = latexReason == null),
                enabled = latexReason == null,
                onClick = { exportLatex() },
            )
            Menu(strings.menuFileExportWorkspace) {
                // macOS does not open a menu with fewer than three entries, hence the disabled captions
                // here, under Language and under Open Recent (see MenuMinimumEntriesTest).
                Item(strings.menuExtra.captionWorkspaceExport, enabled = false, onClick = {})
                // PDF needs the document tree of a Knowledge workspace. LaTeX works for both kinds: a Knowledge
                // workspace becomes one document, an Engineering folder one figure per script.
                val pdfEnabled = state.openWorkspace is OpenWorkspace.Knowledge
                Item(
                    strings.menuFileExportWorkspacePdf,
                    icon = menuIcon(id = MenuEntryId.FILE_EXPORT_WORKSPACE_PDF, enabled = pdfEnabled),
                    enabled = pdfEnabled,
                    onClick = { pdfDialogRequest = PdfExportFormState() },
                )
                val workspaceLatexEnabled = state.openWorkspace != null
                Item(
                    strings.workspaceLatexExport.menuItem,
                    icon = menuIcon(id = MenuEntryId.FILE_EXPORT_WORKSPACE_LATEX, enabled = workspaceLatexEnabled),
                    enabled = workspaceLatexEnabled,
                    onClick = { workspaceLatexDialogOpen = true },
                )
            }
            Separator()
            Menu(strings.menuFileRecent) {
                Item(strings.menuExtra.captionRecentFiles, enabled = false, onClick = {})
                if (state.recentFiles.isEmpty()) {
                    Item(strings.menuFileRecentEmpty, enabled = false, onClick = {})
                } else {
                    state.recentFiles.toList().forEach { path ->
                        Item(File(path).name, onClick = {
                            val file = File(path)
                            if (file.exists()) {
                                state.loadFrom(file = file, content = FileMenu.readScript(file))
                                state.isDirty = false
                            }
                        })
                    }
                }
                Separator()
                Item(
                    strings.menuFileRecentClear,
                    enabled = state.recentFiles.isNotEmpty(),
                    onClick = { state.recentFiles.clear() },
                )
            }
            Separator()
            Item(strings.menuFileQuit, icon = menuIcon(id = MenuEntryId.FILE_QUIT), onClick = {
                confirmUnsavedAndThen {
                    stopSimulation()
                    state.mcpShutdown?.invoke()
                    store.save(state.toSettings())
                    onQuit()
                }
            })
        }
        Menu(strings.menuEdit) {
            // P2, design review — wired to RSyntaxTextArea's built-in undo manager
            // (EditorPane.EditorActions) instead of the previous no-op placeholders.
            val undoEnabled = showsEditorPane && (editorActions?.canUndo?.value ?: false)
            val redoEnabled = showsEditorPane && (editorActions?.canRedo?.value ?: false)
            Item(
                strings.menuEditUndo,
                icon = menuIcon(id = MenuEntryId.EDIT_UNDO, enabled = undoEnabled),
                // V-next: `showsEditorPane` (not bare `showsEditor`) so this also enables
                // while editing a Knowledge document — see `showsEditorPane`'s KDoc above.
                enabled = undoEnabled,
                shortcut = platformShortcut(key = Key.Z),
                onClick = { editorActions?.undo?.invoke() },
            )
            Item(
                strings.menuEditRedo,
                icon = menuIcon(id = MenuEntryId.EDIT_REDO, enabled = redoEnabled),
                enabled = redoEnabled,
                shortcut = platformShortcut(key = Key.Z, shift = true),
                onClick = { editorActions?.redo?.invoke() },
            )
            Separator()
            // V3.7.4 (design review P8) — inline incremental find bar (see FindBar.kt).
            // V3.7.5 (review fix): gated on `showsEditorPane`, not just `showsEditor` — see its
            // definition above for why ViewMode.DIAGRAM needs the same guard as Undo/Redo. The
            // onClick body is also guarded directly (not just via `enabled`) so a shortcut that
            // somehow still fires while disabled can never latch `findBarOpen = true` with no
            // editor mounted to show it against.
            Item(
                strings.menuEditFind,
                icon = menuIcon(id = MenuEntryId.EDIT_FIND, enabled = showsEditorPane),
                enabled = showsEditorPane,
                shortcut = platformShortcut(key = Key.F),
                onClick = {
                    if (showsEditorPane) {
                        editorActions?.beginFind?.invoke()
                        state.findBarOpen = true
                    }
                },
            )
        }
        Menu(strings.menuView) {
            // V3.7.4 (design review P6): the old fallback list `listOf("plain", "dark",
            // "blueprint")` named two themes ("dark", "blueprint") that DesktopRenderPipeline's
            // theme lookup silently falls back to "kuml" for — selecting them visibly changed
            // nothing. That fallback was only ever reachable because ThemeRegistry.names() used
            // to be empty at MenuBar-build time (DesktopEngineInit.ensure() ran too late — see
            // Main.main()); now that init runs first, this ifEmpty is pure defensive fallback for
            // a genuinely empty registry, so it lists only the one theme that is guaranteed to
            // actually exist.
            val themeNames = remember { ThemeRegistry.names().ifEmpty { listOf("kuml") } }
            Menu(strings.menuViewTheme) {
                themeNames.forEach { name ->
                    // RadioButtonItem (not Item) so the active theme is visibly marked -- same
                    // reasoning as the language submenu right below and the view-mode submenu.
                    RadioButtonItem(
                        name.replaceFirstChar { it.uppercase() },
                        selected = state.theme == name,
                        onClick = { state.theme = name },
                    )
                }
            }
            Menu(strings.menuViewLanguage) {
                // V3.7.4 (design review P7): RadioButtonItem instead of Item, so the currently
                // active language is visibly marked -- same pattern as menuViewMode below.
                // Labels intentionally stay in their own language (not localized via `strings`),
                // matching the existing convention.
                Item(strings.menuExtra.captionLanguage, enabled = false, onClick = {})
                RadioButtonItem("Deutsch", selected = state.language == "de", onClick = { state.language = "de" })
                RadioButtonItem("English", selected = state.language == "en", onClick = { state.language = "en" })
            }
            Separator()
            // V3.7.4 (design review P9): opt-in "Powered by kUML" watermark, default off (parity
            // with the CLI's `kuml render` default -- see AppSettings.showWatermark's KDoc).
            // Placed here, before the Separator/view-mode submenu below -- toggling it re-renders
            // immediately via DesktopRenderController's RenderInputs (see P6's derivation).
            CheckboxItem(
                text = strings.menuViewWatermark,
                checked = state.showWatermark,
                onCheckedChange = { state.showWatermark = it },
            )
            Separator()
            // P5 — view-mode submenu, mirrors the segmented control in the status bar.
            // Shortcuts go through `platformShortcut` like every other menu item: ⌘ on macOS,
            // Ctrl on Windows/Linux (Compose does not translate `ctrl` to ⌘ on its own).
            //
            // Review fix — the Knowledge workspace viewer (KnowledgeWorkspaceScreen) ignores
            // state.viewMode entirely and always renders its fixed tree|editor|SVG
            // three-column layout (editing or not — see `showsEditor`'s KDoc above), so the
            // submenu (and its Ctrl+1/2/3 shortcuts) is hidden rather than shown-but-inert
            // while a Knowledge workspace is open. EngineeringWorkspaceScreen DOES read
            // state.viewMode (see its editorWeight/previewWeight), so the submenu stays
            // available there — `showsEditor` is exactly `openWorkspace !is Knowledge`.
            if (showsEditor) {
                Menu(strings.menuViewMode) {
                    RadioButtonItem(
                        strings.viewModeSource,
                        icon = menuIcon(id = MenuEntryId.VIEW_MODE_SOURCE),
                        selected = state.viewMode == AppState.ViewMode.SOURCE,
                        shortcut = platformShortcut(key = Key.One),
                        onClick = { state.viewMode = AppState.ViewMode.SOURCE },
                    )
                    RadioButtonItem(
                        strings.viewModeSplit,
                        icon = menuIcon(id = MenuEntryId.VIEW_MODE_SPLIT),
                        selected = state.viewMode == AppState.ViewMode.SPLIT,
                        shortcut = platformShortcut(key = Key.Two),
                        onClick = { state.viewMode = AppState.ViewMode.SPLIT },
                    )
                    RadioButtonItem(
                        strings.viewModeDiagram,
                        icon = menuIcon(id = MenuEntryId.VIEW_MODE_DIAGRAM),
                        selected = state.viewMode == AppState.ViewMode.DIAGRAM,
                        shortcut = platformShortcut(key = Key.Three),
                        onClick = { state.viewMode = AppState.ViewMode.DIAGRAM },
                    )
                }
            }
            if (uiViews.visible) {
                Menu(strings.previewView.uiViews.menu) {
                    Item(
                        strings.previewView.uiViews.next,
                        enabled = uiViews.canNext,
                        shortcut = uiViewShortcut(action = UiViewShortcut.NEXT),
                        onClick = { stepUiView(1) },
                    )
                    Item(
                        strings.previewView.uiViews.previous,
                        enabled = uiViews.canPrevious,
                        shortcut = uiViewShortcut(action = UiViewShortcut.PREVIOUS),
                        onClick = { stepUiView(-1) },
                    )
                    Item(
                        strings.previewView.uiViews.focusList,
                        shortcut = uiViewShortcut(action = UiViewShortcut.FOCUS_LIST),
                        onClick = {
                            if (knowledgeViews != null) knowledgeViews.uiListFocusSerial++ else state.uiListFocusSerial++
                        },
                    )
                    Item(
                        strings.previewView.uiViews.keep,
                        enabled = uiViews.notice == UiViewNotice.FALLBACK,
                        onClick = {
                            if (knowledgeViews != null) knowledgeViews.keepShownView() else state.keepShownView()
                        },
                    )
                }
            }
        }
        Menu(strings.menuHelp) {
            // P6, design review — actually opens the docs site instead of doing nothing.
            Item(
                strings.menuHelpDocs,
                icon = menuIcon(id = MenuEntryId.HELP_DOCS),
                onClick = { openInBrowser(DOCS_URL) },
            )
            Item(
                strings.menuExtra.helpReportIssue,
                icon = menuIcon(id = MenuEntryId.HELP_REPORT_ISSUE),
                onClick = { openInBrowser(ISSUES_URL) },
            )
            // P6, design review — the About text already existed in Strings; only the
            // dialog to show it was missing.
            Item(strings.menuHelpAbout, icon = menuIcon(id = MenuEntryId.HELP_ABOUT), onClick = { showAboutDialog = true })
        }
        // V3.0.24 — AI panel menu
        Menu(strings.menuAi) {
            // V3.7.1 — provider/model/key configuration, first item so it's found where a
            // user reporting a crash on "no api key configured" actually looked for it.
            Item(strings.menuAiProviderSettings, icon = menuIcon(id = MenuEntryId.AI_PROVIDER_SETTINGS), onClick = {
                showAiProviderSettings =
                    true
            })
            Separator()
            CheckboxItem(
                text = strings.aiPanelTitle,
                icon = menuIcon(id = MenuEntryId.AI_PANEL),
                checked = state.aiPanelOpen,
                onCheckedChange = { state.aiPanelOpen = it },
            )
            Item(strings.aiNewSession, icon = menuIcon(id = MenuEntryId.AI_NEW_SESSION), onClick = { aiState.newSession() })
        }
        // V3.0.13 — Tools menu
        Menu(strings.menuTools) {
            // V3.x — Live-Simulation von Zustandsautomaten im Editor. Additive to Spez. A5's
            // Esc + close-icon: the editor's RSyntaxTextArea is a heavyweight Swing component
            // that can swallow Esc before Window(onKeyEvent) ever sees it (see Main.kt), so a
            // menu item is the one route that always works.
            val simulateEnabled = state.simulation == null && !state.simulationStarting
            val simulationRunning = state.simulation != null
            Item(
                strings.menuToolsSimulate,
                icon = menuIcon(id = MenuEntryId.TOOLS_SIMULATE, enabled = simulateEnabled),
                // Review fix — also gated on `!state.simulationStarting`: `state.simulation`
                // isn't assigned until the async start (script eval + ELK layout, 1-3s) actually
                // finishes, so without this the item stayed enabled for that whole window and a
                // second Ctrl+R started a second SimulationSession (see `startSimulation()`'s
                // KDoc-level comment and `AppState.simulationStarting`'s KDoc).
                enabled = simulateEnabled,
                shortcut = platformShortcut(key = Key.R),
                onClick = { startSimulation() },
            )
            Item(
                strings.menuToolsSimulateStop,
                icon = menuIcon(id = MenuEntryId.TOOLS_STOP_SIMULATION, enabled = simulationRunning),
                enabled = simulationRunning,
                onClick = { stopSimulation() },
            )
            // Cmd/Ctrl+Shift+I lives here, not in a key handler: the editor's RSyntaxTextArea
            // swallows key presses, a menu accelerator is the one route that always works.
            Item(
                strings.menuToolsSimInspector,
                icon = menuIcon(id = MenuEntryId.TOOLS_SIM_INSPECTOR, enabled = simulationRunning),
                enabled = simulationRunning,
                shortcut = platformShortcut(key = Key.I, shift = true),
                onClick = { state.simulation?.let { it.inspectorVisible = !it.inspectorVisible } },
            )
            Separator()
            Item(strings.menuToolsMcpServer, icon = menuIcon(id = MenuEntryId.TOOLS_MCP_SERVER), onClick = { showMcpDialog = true })
            Separator()
            Item(strings.menuToolsPluginManager, icon = menuIcon(id = MenuEntryId.TOOLS_PLUGIN_MANAGER), onClick = {
                showPluginManager =
                    true
            })
        }
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Hauptbereich: (Editor | Vorschau) ODER Workspace-Ansicht | AI-Panel (optional)
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (val ws = state.openWorkspace) {
                        is OpenWorkspace.Knowledge ->
                            KnowledgeWorkspaceScreen(
                                state = ws.state,
                                themeName = state.theme,
                                strings = strings,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                showWatermark = state.showWatermark,
                                confirmUnsavedAndThen = { action -> confirmUnsavedAndThen(action) },
                                onEditorReady = { editorActions = it },
                                onSaveResult = { result -> reportKnowledgeSaveResult(result) },
                                onExportPdf = { path -> pdfDialogRequest = PdfExportFormState.forDocument(path) },
                                onExportImage = { format -> exportShownImage(format) },
                                navFraction = state.workspaceNavFraction,
                                onNavFractionChange = { state.workspaceNavFraction = it },
                                onNavFractionCommit = {
                                    state.workspaceNavFraction = it
                                    state.workspaceNavFractionCommitted = it
                                },
                                editorFraction = state.workspaceEditorFraction,
                                onEditorFractionChange = { state.workspaceEditorFraction = it },
                                onEditorFractionCommit = {
                                    state.workspaceEditorFraction = it
                                    state.workspaceEditorFractionCommitted = it
                                },
                            )
                        is OpenWorkspace.Engineering -> {
                            // The tree was scanned once when the workspace was opened, so a script
                            // created via Save / Save As never showed up. Rescan (off the UI thread)
                            // whenever the current file changes or a save clears the dirty flag.
                            //
                            // Scripts created, renamed, deleted or edited outside the app are picked
                            // up by the change poll below: it bumps [diskChangeTick] (re-running the
                            // rescan) and reloads the open script if it has no unsaved edits.
                            var diskChangeTick by remember { mutableIntStateOf(0) }
                            WorkspaceChangeEffect(root = ws.root) {
                                diskChangeTick++
                                val openFile = state.currentFile
                                if (openFile != null && !state.isDirty) {
                                    val onDisk = withContext(Dispatchers.IO) { runCatching { FileMenu.readScript(openFile) }.getOrNull() }
                                    if (onDisk != null && !state.isDirty && onDisk != state.script) {
                                        state.loadFrom(file = openFile, content = onDisk)
                                    }
                                }
                            }
                            val scriptFiles by produceState(
                                initialValue = ws.scriptFiles,
                                ws.root,
                                state.currentFile,
                                state.isDirty,
                                diskChangeTick,
                            ) {
                                value =
                                    withContext(
                                        Dispatchers.IO,
                                    ) { runCatching { EngineeringFileScanner.scan(ws.root) }.getOrDefault(ws.scriptFiles) }
                            }
                            EngineeringWorkspaceScreen(
                                state = state,
                                strings = strings,
                                scriptFiles = scriptFiles,
                                confirmUnsavedAndThen = { action -> confirmUnsavedAndThen(action) },
                                onEditorReady = { editorActions = it },
                                onExportImage = { format -> exportShownImage(format) },
                                onExportLatex = latexToolbarHandler,
                                latexDisabledReason = latexToolbarReason,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        null -> {
                            // P5 — Ansichtsmodus: der ausgeblendete Bereich wird NICHT komponiert
                            // (echtes if, keine Nullbreite). Das setzt bei jedem Umschalten den
                            // JSVGCanvas/SwingPanel-State von PreviewPane zurück — das ist KEIN
                            // neuer Fehler, sondern konsistent mit dem bestehenden Verhalten:
                            // PreviewPane setzt bei jeder Änderung von state.lastSvg ohnehin ein
                            // frisches SVGDocument, der Zoom wird also heute schon bei jedem
                            // Rendern zurückgesetzt (design review, Bill Atkinson/Alan Kay).
                            val editorColumn: @Composable (Modifier) -> Unit = { mod ->
                                Column(modifier = mod) {
                                    EditorPane(
                                        state = state,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        onEditorReady = { editorActions = it },
                                    )
                                    // V3.7.4 (design review P8) — below the editor, never an
                                    // overlay on top of it (SwingPanel is heavyweight, see
                                    // FindBar's own KDoc).
                                    if (state.findBarOpen) {
                                        FindBar(
                                            actions = editorActions,
                                            strings = strings,
                                            onClose = { state.findBarOpen = false },
                                        )
                                    }
                                }
                            }
                            when (state.viewMode) {
                                AppState.ViewMode.SOURCE ->
                                    editorColumn(Modifier.weight(1f).fillMaxHeight())
                                AppState.ViewMode.DIAGRAM ->
                                    PreviewPane(
                                        state = state,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        onExport = { format -> exportShownImage(format) },
                                        onExportLatex = latexToolbarHandler,
                                        latexDisabledReason = latexToolbarReason,
                                    )
                                // Draggable divider between editor and preview. Batik keeps the
                                // image centre on resize (recenterOnResize) and re-renders per
                                // frame, so a briefly stale image while dragging is accepted.
                                AppState.ViewMode.SPLIT ->
                                    ResizableSplit(
                                        fraction = state.editorSplitFraction,
                                        onFractionChange = { state.editorSplitFraction = it },
                                        onFractionCommit = {
                                            state.editorSplitFraction = it
                                            state.editorSplitFractionCommitted = it
                                        },
                                        dividerDescription = strings.splitDividerDescription,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        start = { editorColumn(Modifier.fillMaxSize()) },
                                        end = {
                                            PreviewPane(
                                                state = state,
                                                modifier = Modifier.fillMaxSize(),
                                                onExport = { format -> exportShownImage(format) },
                                                onExportLatex = latexToolbarHandler,
                                                latexDisabledReason = latexToolbarReason,
                                            )
                                        },
                                    )
                            }
                        }
                    }
                    // V3.0.24 — AI panel (conditionally visible)
                    if (state.aiPanelOpen) {
                        HorizontalDivider(modifier = Modifier.fillMaxHeight().width(1.dp))
                        AiPanel(
                            state = aiState,
                            strings = strings,
                            onOpenProviderSettings = { showAiProviderSettings = true },
                            modifier = Modifier.width(state.aiPanelWidthPx.dp).fillMaxHeight(),
                        )
                    }
                }
                // MCP notice -- plain Compose row ABOVE the status bar (never an overlay on the
                // heavyweight editor SwingPanel).
                state.mcpNotice?.let { notice ->
                    McpNoticeBar(
                        notice = notice,
                        state = state,
                        strings = strings,
                        editorActions = { editorActions },
                    )
                }
                // StatusBar — reines Compose, KEIN SwingPanel → immer sichtbar
                StatusBar(
                    state = state,
                    showsEditor = showsEditor,
                    mcpStatus = mcpManager.status.value,
                    mcpActivity = mcpManager.activity,
                    onOpenMcp = { showMcpDialog = true },
                )
            }
        }
    }

    // V3.0.13 — Plugin Manager Dialog (conditionally visible)
    if (showPluginManager) {
        PluginManagerPane(strings = strings, onClose = { showPluginManager = false })
    }

    // V3.7.1 — AI provider settings dialog (conditionally visible)
    if (showAiProviderSettings) {
        AiProviderSettingsDialog(
            settingsStore = aiState.settingsStore,
            vault = vault,
            strings = strings,
            onClose = {
                showAiProviderSettings = false
                // ZWINGEND — sonst sieht das Panel (Header-Privacy-Badge, Provider-Auswahl)
                // die im Dialog vorgenommenen Änderungen nicht (siehe AiPanel.kt LaunchedEffect,
                // das nur beim ersten Mount feuert).
                aiState.reloadSettings()
            },
        )
    }

    if (showMcpDialog) {
        McpServerDialog(state = state, manager = mcpManager, strings = strings, onClose = { showMcpDialog = false })
    }

    // P6, design review — About dialog.
    if (showAboutDialog) {
        AboutDialog(strings = strings, onClose = { showAboutDialog = false })
    }

    // V3.6.4 — Knowledge Workspace viewer: trust gate, shown BEFORE any document
    // in the workspace is selected/rendered (i.e. before any kuml-block eval).
    when (val pending = state.pendingWorkspaceOpen) {
        is PendingWorkspaceOpen.Trust ->
            TrustDialog(
                root = pending.workspace.root,
                strings = strings,
                requestedByMcp = pending.requestedByMcp,
                onTrust = {
                    val proceed = {
                        WorkspaceOpener.grantTrustFromUi(state = state, root = pending.workspace.root)
                        scope.launch(Dispatchers.IO) { store.save(state.toSettings()) }
                        state.pendingWorkspaceOpen = null
                        applyDecision(
                            WorkspaceOpener.decide(workspace = pending.workspace, trusted = true, forcedMode = pending.forcedMode),
                        )
                    }
                    // An MCP-requested open must never silently discard unsaved changes made while the
                    // dialog was pending (the menu path always confirms first); cancel keeps the dialog.
                    if (pending.requestedByMcp) confirmUnsavedAndThen(proceed) else proceed()
                },
                onDecline = {
                    if (pending.requestedByMcp) {
                        state.mcpTrustDeclined.add(WorkspaceTrust.canonicalPath(pending.workspace.root))
                        state.mcpTrustDeclineCount++
                    }
                    state.pendingWorkspaceOpen = null
                },
            )
        // V3.6.4 — WorkspaceMode.UNKNOWN fallback: let the user force a mode, or cancel.
        is PendingWorkspaceOpen.ChooseMode ->
            WorkspaceModeChooserDialog(
                strings = strings,
                onChooseKnowledge = {
                    state.pendingWorkspaceOpen = null
                    applyDecision(WorkspaceOpener.Decision.Open(workspace = pending.workspace, mode = WorkspaceMode.KNOWLEDGE))
                },
                onChooseEngineering = {
                    state.pendingWorkspaceOpen = null
                    applyDecision(WorkspaceOpener.Decision.Open(workspace = pending.workspace, mode = WorkspaceMode.ENGINEERING))
                },
                onCancel = { state.pendingWorkspaceOpen = null },
            )
        null -> Unit
    }

    latexDialog?.let { session ->
        LatexExportDialog(
            state = session.dialogState,
            strings = strings,
            onConfirm = { mode -> confirmLatexExport(session = session, mode = mode) },
            onCancel = { latexDialog = null },
        )
    }

    // Wave F — workspace PDF export.
    val pdfRequest = pdfDialogRequest
    if (pdfRequest != null) {
        val knowledge = state.openWorkspace as? OpenWorkspace.Knowledge
        if (knowledge == null) {
            pdfDialogRequest = null
        } else {
            val root = knowledge.state.workspace.root
            PdfExportDialog(
                strings = strings,
                workspaceRoot = root,
                trusted = WorkspaceTrust.isTrusted(trustedPaths = state.trustedWorkspaces.toList(), root = root),
                producerVersion = WorkspacePdfExport.producer,
                evalGate = mcpTools.evalGate,
                initialDir = DialogDirs.resolve(stored = state.lastExportDir),
                chooseSaveFile = { name, initial ->
                    FileMenu
                        .chooseExport(
                            parent = windowHandle,
                            initialDir = initial,
                            suggestedName = name,
                            description = "PDF (*.pdf)",
                            extension = "pdf",
                            strings = strings,
                        )?.also { state.noteExported(it) }
                },
                chooseSaveDirectory = { initial ->
                    FileMenu
                        .chooseOpenDirectory(
                            parent = windowHandle,
                            initialDir = initial,
                            strings = strings,
                            title = strings.pdfExportTitle,
                        )?.also { state.noteExportDir(it) }
                },
                onDismiss = { pdfDialogRequest = null },
                documentPath = knowledge.state.selected?.relativePath,
                documentDirty = knowledge.state.isDirty,
                initial = pdfRequest,
            )
        }
    }

    // "Export Workspace ▸ As LaTeX…" — the same code path as `kuml workspace export --format latex`.
    if (workspaceLatexDialogOpen) {
        val open = state.openWorkspace
        val themeNamesForExport = ThemeRegistry.names().ifEmpty { listOf("kuml") }
        val root =
            when (open) {
                is OpenWorkspace.Knowledge -> open.state.workspace.root
                is OpenWorkspace.Engineering -> open.root
                null -> null
            }
        if (root == null) {
            workspaceLatexDialogOpen = false
        } else {
            val desktopOpen =
                java.awt.Desktop.isDesktopSupported() &&
                    java.awt.Desktop
                        .getDesktop()
                        .isSupported(java.awt.Desktop.Action.OPEN)
            WorkspaceLatexExportDialog(
                strings = strings,
                workspaceRoot = root,
                trusted = WorkspaceTrust.isTrusted(trustedPaths = state.trustedWorkspaces.toList(), root = root),
                themeName = state.theme.takeIf { it in themeNamesForExport } ?: themeNamesForExport.first(),
                themeNames = themeNamesForExport,
                evalGate = mcpTools.evalGate,
                initialDir = DialogDirs.resolve(stored = state.lastExportDir),
                chooseSaveDirectory = { initial ->
                    FileMenu
                        .chooseOpenDirectory(
                            parent = windowHandle,
                            initialDir = initial,
                            strings = strings,
                            title = strings.workspaceLatexExport.title,
                        )?.also { state.noteExportDir(it) }
                },
                canOpenFolder = desktopOpen,
                openFolder = {
                    java.awt.Desktop
                        .getDesktop()
                        .open(it)
                },
                copyToClipboard = { SystemClipboardWriter.write(it) },
                onDismiss = { workspaceLatexDialogOpen = false },
                documentDirty = (open as? OpenWorkspace.Knowledge)?.state?.isDirty == true,
            )
        }
    }

    // V3.x (FT-Desktop-New-Workspace) — "New Workspace…" scaffold dialog.
    if (showNewWorkspaceDialog) {
        NewWorkspaceDialog(
            strings = strings,
            initialParentDir = DialogDirs.resolve(stored = state.lastOpenDir),
            chooseParentDir = { initial ->
                FileMenu.chooseOpenDirectory(
                    parent = windowHandle,
                    initialDir = initial,
                    strings = strings,
                    title = strings.newWorkspaceChooseParentTitle,
                )
            },
            onCreated = { dir ->
                state.lastOpenDir = dir.parentFile?.absolutePath
                showNewWorkspaceDialog = false
                openWorkspaceDirectory(dir)
            },
            onCancel = { showNewWorkspaceDialog = false },
        )
    }
}

/**
 * Non-modal notice shown when an MCP client replaced the script, with an explicit "Undo"
 * (offered only while the buffer still holds exactly the revision the client wrote -- so it can
 * never clobber edits the user made afterwards). Works in every view mode, including diagram-only
 * where no editor (and hence no Edit ▸ Undo) is mounted.
 */
@Composable
private fun McpNoticeBar(
    notice: McpNotice,
    state: AppState,
    strings: Strings,
    editorActions: () -> EditorActions?,
) {
    LaunchedEffect(notice) {
        delay(6_000)
        if (state.mcpNotice === notice) state.mcpNotice = null
    }
    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val message =
            when (notice) {
                is McpNotice.ScriptReplaced -> strings.mcpScriptReplacedNotice
                is McpNotice.WorkspaceDocumentWritten ->
                    (if (notice.created) strings.mcpNoticeWorkspaceCreated else strings.mcpNoticeWorkspaceWritten).format(notice.path)
                is McpNotice.WorkspaceDocumentDeleted -> strings.mcpNoticeWorkspaceDeleted.format(notice.path)
                is McpNotice.WorkspaceOpened -> strings.mcpHint.noticeWorkspaceOpened.format(notice.name)
            }
        Text(text = message, fontSize = 11.sp, modifier = Modifier.weight(1f))
        if (notice is McpNotice.ScriptReplaced && DesktopMcpTools.revisionOf(state.script) == notice.newRevision) {
            TextButton(onClick = {
                val actions = editorActions()
                if (actions != null && state.viewMode != AppState.ViewMode.DIAGRAM) {
                    actions.replaceAllUndoable(notice.previousScript)
                }
                if (state.script != notice.previousScript) {
                    state.isDirty = true
                    state.script = notice.previousScript
                }
                state.mcpNotice = null
            }) { IconLabel(action = ButtonAction.UNDO, text = strings.mcpUndo, compact = true, fontSize = 11.sp) }
        }
    }
}

/**
 * Statusleiste am unteren Rand.
 *
 * Zeigt Fehler (rot) oder Render-Status (grau). Liegt AUSSERHALB jedes SwingPanel,
 * sodass sie nie von AWT-Heavyweight-Komponenten verdeckt wird.
 */
@Composable
private fun StatusBar(
    state: AppState,
    showsEditor: Boolean,
    mcpStatus: McpServerStatus,
    mcpActivity: McpActivityTracker,
    onOpenMcp: () -> Unit,
) {
    val strings = Strings.forLanguage(state.language)
    val session = state.simulation

    // V3.x — a short-lived DiscardedSteps notice (Spez. E23) auto-dismisses back to Idle so it
    // doesn't linger and get mistaken for a persistent warning.
    LaunchedEffect(session, session?.status) {
        if (session != null && session.status is SimulationStatus.DiscardedSteps) {
            delay(4_000)
            session.clearDiscardedStepsNotice()
        }
    }

    val simLine = session?.let { simulationStatusLine(status = it.status, strings = strings) }
    val (text, color) =
        when {
            simLine != null -> simLine
            state.lastError != null -> state.lastError!! to Color(0xFFCC0000)
            // Nacharbeit 23 — the reason a simulation request was refused, shown only after the attempt.
            state.statusNotice != null -> state.statusNotice!! to Color.Gray
            state.isRendering -> strings.statusRendering to Color.Gray
            state.lastSvg.isNotBlank() -> strings.statusReady to Color(0xFF228822)
            else -> strings.statusNoDiagram to Color.Gray
        }
    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (mcpStatus is McpServerStatus.Running) {
            McpActivityIndicator(
                port = mcpStatus.port,
                activity = mcpActivity,
                strings = strings,
                onClick = onOpenMcp,
            )
        }
        // P5 — view-mode segmented control, only meaningful in single-file mode and the
        // Engineering workspace (EngineeringWorkspaceScreen reads the same state.viewMode
        // for its own editor/preview weights). Review fix — the Knowledge workspace viewer
        // (KnowledgeWorkspaceScreen) never reads state.viewMode at all and always renders
        // its fixed tree|editor|SVG three-column layout, so the control is hidden rather
        // than shown-but-inert while a Knowledge workspace is open. Same `showsEditor` gate
        // used for the View ▸ Ansichtsmodus submenu above (Undo/Redo/Find use the wider
        // `showsEditorPane`, which also covers editing a Knowledge document — see its KDoc).
        if (showsEditor) {
            ViewModeSegmentedControl(state = state, strings = strings)
        }
    }
}

/**
 * Translates a [SimulationStatus] into a status-bar (text, color) pair — `null` for
 * [SimulationStatus.Idle], which falls through to the regular render-status line above it.
 */
private fun simulationStatusLine(
    status: SimulationStatus,
    strings: Strings,
): Pair<String, Color>? =
    when (status) {
        SimulationStatus.Idle -> null
        is SimulationStatus.Stayed -> strings.simStayed.format(status.reason) to Color.Gray
        is SimulationStatus.GuardFailed ->
            strings.simGuardFailed.format(status.transitionId, status.message) to Color(0xFFCC0000)
        is SimulationStatus.GuardTimeout ->
            strings.simGuardTimeout.format(status.transitionId, status.message) to Color(0xFFCC0000)
        is SimulationStatus.Error -> strings.simError.format(status.message) to Color(0xFFCC0000)
        SimulationStatus.Terminated -> strings.simTerminated to Color.Gray
        is SimulationStatus.AutoStopped -> strings.simAutoStopped.format(status.reason.name) to Color.Gray
        is SimulationStatus.DiscardedSteps -> strings.simDiscardedSteps.format(status.count) to Color.Gray
        is SimulationStatus.InvalidPayload ->
            strings.simInvalidPayload.format(payloadErrorText(result = status.result, strings = strings)) to Color(0xFFCC0000)
    }

/**
 * Compact three-way segmented control for [AppState.ViewMode] (P5, design review). Uses
 * [IconTooltipButton] (same tooltip styling as [dev.kuml.desktop.preview.PreviewPane]'s
 * zoom/fit strip) so all three icon-only affordances in the app share one visual language.
 */
@Composable
private fun ViewModeSegmentedControl(
    state: AppState,
    strings: Strings,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        ViewModeSegment(
            mode = AppState.ViewMode.SOURCE,
            icon = KumlIcons.ViewSource,
            description = strings.viewModeSource,
            state = state,
        )
        ViewModeSegment(
            mode = AppState.ViewMode.SPLIT,
            icon = KumlIcons.ViewSplit,
            description = strings.viewModeSplit,
            state = state,
        )
        ViewModeSegment(
            mode = AppState.ViewMode.DIAGRAM,
            icon = KumlIcons.ViewDiagram,
            description = strings.viewModeDiagram,
            state = state,
        )
    }
}

// V3.7.4 (design review P5) — IconTooltipButton's tooltipPlacement parameter carries the
// experimental TooltipPlacement type in its own public signature, so every caller must opt in,
// even a call site (like this one) that never names TooltipPlacement explicitly.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ViewModeSegment(
    mode: AppState.ViewMode,
    icon: ImageVector,
    description: String,
    state: AppState,
) {
    val isActive = state.viewMode == mode
    Surface(
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        shape = MaterialTheme.shapes.small,
    ) {
        IconTooltipButton(
            icon = icon,
            description = description,
            onClick = { state.viewMode = mode },
            // Status bar, right-aligned, directly beneath the heavyweight editor/preview panels: a
            // tooltip above would be hidden by them, to the right it would leave the window.
            tooltipPlacement = tooltipStart(),
        )
    }
}

private const val DOCS_URL = "https://kuml.dev/docs"
private const val ISSUES_URL = "https://github.com/kuml-dev/kUML/issues"

/** Opens one of the fixed Help menu addresses; failures (no browser, headless) are ignored. */
private fun openInBrowser(url: String) {
    runCatching {
        if (java.awt.Desktop.isDesktopSupported()) {
            java.awt.Desktop
                .getDesktop()
                .browse(java.net.URI(url))
        }
    }
}
