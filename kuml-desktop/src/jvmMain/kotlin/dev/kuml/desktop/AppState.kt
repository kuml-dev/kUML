package dev.kuml.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import dev.kuml.desktop.io.AppSettings
import dev.kuml.desktop.io.DialogDirs
import dev.kuml.desktop.io.RecentFiles
import dev.kuml.desktop.mcp.McpNotice
import dev.kuml.desktop.preview.UiViewState
import dev.kuml.desktop.simulation.SimulationSession
import dev.kuml.desktop.ui.clampSplitFraction
import dev.kuml.desktop.workspace.OpenWorkspace
import dev.kuml.desktop.workspace.WORKSPACE_EDITOR_DEFAULT_FRACTION
import dev.kuml.desktop.workspace.WORKSPACE_EDITOR_MAX_FRACTION
import dev.kuml.desktop.workspace.WORKSPACE_NAV_DEFAULT_FRACTION
import dev.kuml.desktop.workspace.WORKSPACE_NAV_MAX_FRACTION
import dev.kuml.workspace.OkfWorkspace
import dev.kuml.workspace.WorkspaceMode
import java.io.File

/**
 * Zentraler Compose-State-Holder für die kUML Desktop App.
 *
 * Hält Script-Inhalt, Render-Ergebnis, aktives Theme/Sprache und Fehlerstatus.
 * V3.0.12 ergänzt persistente AppSettings (Datei-IO, Recent-Files, Window-Geometry).
 */
class AppState(
    initialSettings: AppSettings = AppSettings.DEFAULT,
) {
    /** Aktueller kUML-Script-Quelltext im Editor. */
    var script by mutableStateOf(WELCOME_SCRIPT)

    /**
     * The script's content at the last [loadFrom]/[markSaved]/[newScript] — the discard
     * baseline for [discardScriptChanges] (bugfix, review finding). Before this field
     * existed, "Verwerfen" (Discard) in `MainWindow.confirmUnsavedAndThen` reset only
     * [isDirty] to `false` and left [script] itself holding the very edits the user had just
     * asked to discard — invisible in the moment (the dialog closes, nothing looks wrong),
     * but a single further keystroke re-armed [isDirty] and a subsequent Ctrl+S would write
     * the "discarded" text to disk after all; worse, an action that doesn't touch [script]
     * (Workspace öffnen/schließen) would leave the discarded edits sitting silently in the
     * background editor with no dirty marker to warn about them, so quitting the app right
     * after would drop them with no prompt at all. Kept in lockstep with [script] by every
     * function here that also updates [isDirty] to `false`; deliberately NOT touched by plain
     * script edits (only [discardScriptChanges] itself reads it) so it always reflects the
     * last known-saved-or-explicitly-abandoned state.
     */
    private var savedScript by mutableStateOf(WELCOME_SCRIPT)

    /** Zuletzt erfolgreich gerenderter SVG-String; leer wenn noch kein Render. */
    var lastSvg by mutableStateOf("")

    /** Chosen view of a UI wireframe model (catalog key); `null` = first view. Never persisted. */
    var uiWantedKey by mutableStateOf<String?>(null)

    /** Bumped when another document replaces the current one; see [RenderInputs.uiDocumentSerial]. */
    var uiDocumentSerial by mutableIntStateOf(0)
        private set

    /** View list of [lastSvg]; `null` for every other diagram. Set together with [lastSvg]. */
    internal var uiView by mutableStateOf<UiViewState?>(null)

    /** Bumped by the menu entry "Focus view list". */
    internal var uiListFocusSerial by mutableIntStateOf(0)

    /** Moves the keyboard focus back to the editor; installed by `MainWindow`. */
    internal var uiReturnFocus: (() -> Unit)? = null

    /** Makes the shown view the chosen one, which ends the fallback notice. */
    internal fun keepShownView() {
        val view = uiView ?: return
        val shown = view.info.shownKey ?: return
        uiWantedKey = shown
        uiView = view.copy(answeredKey = shown)
    }

    private fun resetUiSelection() {
        uiWantedKey = null
        uiDocumentSerial++
    }

    /** Letzter Render-/Compile-Fehler; null wenn kein Fehler. */
    var lastError by mutableStateOf<String?>(null)

    /** Short-lived grey status-bar notice (e.g. why Simulate was refused); runtime-only, never persisted. */
    var statusNotice by mutableStateOf<String?>(null)

    /** Bumped on every notice so that repeating the same one restarts its expiry timer. */
    internal var statusNoticeSerial by mutableIntStateOf(0)

    /** Aktives Theme (eines aus ThemeRegistry.names()). */
    var theme by mutableStateOf(initialSettings.theme)

    /** UI-Sprachcode: "de" oder "en". */
    var language by mutableStateOf(initialSettings.language)

    /** Gibt an, ob gerade ein Render-Vorgang läuft (für Spinner-Anzeige). */
    var isRendering by mutableStateOf(false)

    /** Aktuell geöffnete Datei; null wenn noch nicht gespeichert/geöffnet. */
    var currentFile by mutableStateOf<File?>(null)

    /** Gibt an, ob ungespeicherte Änderungen vorliegen. */
    var isDirty by mutableStateOf(false)

    /** Liste der zuletzt geöffneten Dateien (Pfade). */
    val recentFiles: SnapshotStateList<String> = mutableStateListOf(*initialSettings.recentFiles.toTypedArray())

    /** Start directory for open-type dialogs (Open, Save As, workspace dialogs). */
    var lastOpenDir by mutableStateOf<String?>(initialSettings.lastOpenDir ?: initialSettings.lastDir)

    /** Start directory for export-type dialogs (SVG/PNG, LaTeX, PDF). */
    var lastExportDir by mutableStateOf<String?>(initialSettings.lastExportDir ?: initialSettings.lastDir)

    /** Fensterbreite in Pixeln. */
    var windowWidth by mutableStateOf(initialSettings.windowWidth)

    /** Fensterhöhe in Pixeln. */
    var windowHeight by mutableStateOf(initialSettings.windowHeight)

    /** Fenster-X-Position; -1 = Plattform-Default. */
    var windowX by mutableStateOf(initialSettings.windowX)

    /** Fenster-Y-Position; -1 = Plattform-Default. */
    var windowY by mutableStateOf(initialSettings.windowY)

    // V3.0.24 — AI panel

    /** Gibt an, ob der AI-Assistant-Panel offen ist. */
    var aiPanelOpen by mutableStateOf(initialSettings.aiPanelOpen)

    /** Breite des AI-Panels in Pixeln. */
    var aiPanelWidthPx by mutableStateOf(initialSettings.aiPanelWidthPx)

    // V3.6.4 — Knowledge Workspace viewer

    /** Kanonische Pfade der vom Nutzer explizit vertrauten Workspace-Wurzeln. */
    val trustedWorkspaces: SnapshotStateList<String> =
        mutableStateListOf(*initialSettings.trustedWorkspaces.toTypedArray())

    /** Aktuell geöffneter Workspace (Knowledge oder Engineering); null = Single-File-Modus. */
    var openWorkspace by mutableStateOf<OpenWorkspace?>(null)

    // P5 — Ansichtsmodus (Quelltext/Geteilt/Diagramm)

    /** Aktiver Ansichtsmodus zwischen Editor- und Vorschau-Pane. */
    var viewMode by mutableStateOf(
        runCatching { ViewMode.valueOf(initialSettings.viewMode) }.getOrDefault(ViewMode.SPLIT),
    )

    /** Live editor share in SPLIT mode (changes on every drag frame). Clamped on load. */
    var editorSplitFraction by mutableStateOf(
        clampSplitFraction(
            fraction = initialSettings.editorSplitFraction,
            totalPx = Float.POSITIVE_INFINITY,
            minPanePx = 0f,
        ),
    )

    /** Persistence trigger only: set once per drag gesture (see AppSettingsBinding). */
    var editorSplitFractionCommitted by mutableStateOf(editorSplitFraction)

    /** Live Knowledge Workspace tree share (changes on every drag frame). Clamped on load. */
    var workspaceNavFraction by mutableStateOf(
        clampSplitFraction(
            fraction = initialSettings.workspaceNavFraction,
            totalPx = Float.POSITIVE_INFINITY,
            minPanePx = 0f,
            endMinPx = 0f,
            maxFraction = WORKSPACE_NAV_MAX_FRACTION,
            fallback = WORKSPACE_NAV_DEFAULT_FRACTION,
        ),
    )

    /** Persistence trigger only: set once per drag gesture (see AppSettingsBinding). */
    var workspaceNavFractionCommitted by mutableStateOf(workspaceNavFraction)

    /** Live Knowledge Workspace editor share of the area right of the tree. Clamped on load. */
    var workspaceEditorFraction by mutableStateOf(
        clampSplitFraction(
            fraction = initialSettings.workspaceEditorFraction,
            totalPx = Float.POSITIVE_INFINITY,
            minPanePx = 0f,
            endMinPx = 0f,
            maxFraction = WORKSPACE_EDITOR_MAX_FRACTION,
            fallback = WORKSPACE_EDITOR_DEFAULT_FRACTION,
        ),
    )

    /** Persistence trigger only: set once per drag gesture (see AppSettingsBinding). */
    var workspaceEditorFractionCommitted by mutableStateOf(workspaceEditorFraction)

    // V3.7.4 — opt-in "Powered by kUML" watermark (View ▸ Wasserzeichen). See
    // AppSettings.showWatermark's KDoc for the default-off rationale.
    var showWatermark by mutableStateOf(initialSettings.showWatermark)

    /** LaTeX export dialog: last confirmed mode (true = complete document), preselected next time. */
    var latexStandalone by mutableStateOf(initialSettings.latexStandalone)

    // Local MCP server (Werkzeuge ▸ MCP-Server…) -- persisted switch + remembered port.
    var mcpServerEnabled by mutableStateOf(initialSettings.mcpServerEnabled)
    var mcpServerPort by mutableStateOf(initialSettings.mcpServerPort)

    /**
     * Stops the local MCP server; installed by `MainWindow`, invoked by `Main.kt`'s
     * `onCloseRequest` (the HttpServer's dispatcher thread is not a daemon, so the JVM would
     * otherwise not exit). Not Compose state, not persisted.
     */
    internal var mcpShutdown: (() -> Unit)? = null

    /** Transient, non-persisted notice raised when an MCP client changed the script. */
    internal var mcpNotice by mutableStateOf<McpNotice?>(null)

    /**
     * The dialog gating the opening of a workspace (trust prompt, then mode chooser), raised by the
     * File menu and by the MCP tool `kuml_desktop_workspace_open`. Transient, NOT part of
     * [toSettings].
     */
    internal var pendingWorkspaceOpen by mutableStateOf<PendingWorkspaceOpen?>(null)

    /**
     * Session-only (not persisted): canonical roots whose MCP-requested trust prompt the user declined.
     * An MCP client does not get to ask again for the same root during this session.
     */
    internal val mcpTrustDeclined: MutableSet<String> = mutableSetOf()

    /** Session-only: number of declined MCP-requested trust prompts (any root); see `MAX_MCP_TRUST_DECLINES`. */
    internal var mcpTrustDeclineCount: Int = 0

    // P8 — editor find bar. Deliberately transient (NOT persisted in AppSettings/toSettings()
    // below): an open search bar is not session state a user expects to see again after
    // restarting the app, unlike viewMode/showWatermark/theme/language.
    var findBarOpen by mutableStateOf(false)

    // V3.x — Live-Simulation von Zustandsautomaten im Editor. Deliberately NOT persisted (like
    // findBarOpen above): a running simulation is not state a user expects to see resumed after
    // an app restart — the sandboxed runtime/thread pool behind it doesn't survive a restart
    // anyway. `internal` (not public, unlike every other AppState property) because
    // SimulationSession itself is internal to this module — a public var can't expose an
    // internal type. AppState is only ever used from within kuml-desktop, so this costs nothing.
    internal var simulation by mutableStateOf<SimulationSession?>(null)

    /**
     * Review fix — `true` while `MainWindow.startSimulation()`'s script-eval + ELK-layout work
     * (dispatched on `Dispatchers.IO`, see `SimulationSession.start`) is in flight, i.e. the
     * window between the user triggering "Werkzeuge ▸ Simulieren"/Ctrl+R and [simulation]
     * actually being assigned. Without this, the menu item's `enabled` check
     * (`simulation == null && lastDiagramSimulatable`) stayed true for that entire 1-3s window,
     * so a second Ctrl+R (the async start gives no visible feedback) started a SECOND
     * `SimulationSession` — including its own `TimeLimitedGuardEvaluator` cached thread pool —
     * whose result then silently overwrote the first in [simulation] without ever closing it: a
     * `kuml-sandbox-guard-*` thread-pool leak for the JVM's lifetime. Deliberately NOT persisted,
     * same reasoning as [simulation] itself.
     */
    internal var simulationStarting by mutableStateOf(false)

    /**
     * Set by the preview pane while a simulation is active but its frozen base SVG cannot be shown, so the
     * plain render is displayed instead (Nacharbeit 24). Export must then deliver the plain render, too.
     */
    internal var simulationPreviewFallback by mutableStateOf(false)

    /** Whether the last successfully rendered diagram type can be simulated (Spez. A3). */
    var lastDiagramSimulatable by mutableStateOf(false)

    /** Whether the last successfully rendered diagram can be exported as LaTeX (UML, C4, SysML 2, BPMN, Blueprint; not packages or ERM). */
    var lastDiagramLatexCapable by mutableStateOf(false)

    /**
     * Lädt Dateiinhalt in den Editor und aktualisiert Metadaten.
     * Setzt isDirty=false, aktualisiert currentFile, lastOpenDir und recentFiles.
     */
    fun loadFrom(
        file: File,
        content: String,
    ) {
        // Only another document resets the view choice: an external reload of the same file keeps it.
        if (currentFile?.absoluteFile?.normalize() != file.absoluteFile.normalize()) resetUiSelection()
        script = content
        savedScript = content
        currentFile = file
        isDirty = false
        lastOpenDir = file.parentFile?.absolutePath
        val updated = RecentFiles.add(list = recentFiles.toList(), path = file.absolutePath)
        recentFiles.clear()
        recentFiles.addAll(updated)
    }

    /** Remembers the directory of an exported file as the next export start directory. */
    fun noteExported(file: File) {
        lastExportDir = file.parentFile?.absolutePath ?: lastExportDir
    }

    /** Remembers a chosen export target directory itself as the next export start directory. */
    fun noteExportDir(dir: File) {
        lastExportDir = DialogDirs.dirOfDirectoryChoice(dir)
    }

    /** Remembers the parent of a chosen workspace directory as the next open start directory. */
    fun noteOpenedDir(dir: File) {
        lastOpenDir = DialogDirs.parentOfDirectoryChoice(dir)
    }

    /**
     * Markiert den aktuellen Zustand als gespeichert unter der gegebenen Datei.
     * Setzt isDirty=false, aktualisiert currentFile, lastOpenDir und recentFiles.
     */
    fun markSaved(file: File) {
        savedScript = script
        currentFile = file
        isDirty = false
        lastOpenDir = file.parentFile?.absolutePath
        val updated = RecentFiles.add(list = recentFiles.toList(), path = file.absolutePath)
        recentFiles.clear()
        recentFiles.addAll(updated)
    }

    /**
     * Resets [script] to an empty document, as if nothing were open (Datei ▸ Neu). Bundles
     * [savedScript] into the reset (bugfix, review finding — see that field's KDoc) so a
     * subsequent [discardScriptChanges] can't resurrect content from whatever was open
     * before "Neu" was chosen.
     */
    fun newScript() {
        resetUiSelection()
        script = ""
        savedScript = ""
        currentFile = null
        isDirty = false
    }

    /**
     * Reverts [script] to [savedScript] — i.e. discards any in-memory edits without writing
     * anything to disk (bugfix, review finding — see [savedScript]'s KDoc for the failure
     * this fixes). Mirrors `WorkspaceState.discardChanges()`'s role for the Knowledge
     * Workspace's document buffer.
     */
    fun discardScriptChanges() {
        script = savedScript
        isDirty = false
    }

    /** Serialisiert den aktuellen State in persistierbare AppSettings. */
    fun toSettings(): AppSettings =
        AppSettings(
            theme = theme,
            language = language,
            recentFiles = recentFiles.toList(),
            lastOpenDir = lastOpenDir,
            lastExportDir = lastExportDir,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            windowX = windowX,
            windowY = windowY,
            aiPanelOpen = aiPanelOpen,
            aiPanelWidthPx = aiPanelWidthPx,
            trustedWorkspaces = trustedWorkspaces.toList(),
            viewMode = viewMode.name,
            showWatermark = showWatermark,
            mcpServerEnabled = mcpServerEnabled,
            mcpServerPort = mcpServerPort,
            editorSplitFraction = editorSplitFraction,
            workspaceNavFraction = workspaceNavFraction,
            workspaceEditorFraction = workspaceEditorFraction,
            latexStandalone = latexStandalone,
        )

    /** Ansichtsmodus zwischen Editor (Quelltext) und Vorschau (Diagramm). Siehe [viewMode]. */
    enum class ViewMode { SOURCE, SPLIT, DIAGRAM }

    companion object {
        val WELCOME_SCRIPT: String =
            """
import dev.kuml.uml.*

classDiagram(name = "Beispiel") {
    val fahrzeug = classOf(name = "Fahrzeug") {
        attribute(name = "id", type = "Long")
        attribute(name = "kennzeichen", type = "String")
    }
    val motor = classOf(name = "Motor") {
        attribute(name = "leistung", type = "Int")
    }
    association(source = fahrzeug, target = motor)
}
            """.trimIndent()
    }
}

/** A workspace open request that waits for the user (see [AppState.pendingWorkspaceOpen]). */
internal sealed interface PendingWorkspaceOpen {
    /** The trust dialog; [requestedByMcp] marks it as raised by an MCP client. [forcedMode] is applied after trust. */
    data class Trust(
        val workspace: OkfWorkspace,
        val forcedMode: WorkspaceMode?,
        val requestedByMcp: Boolean,
    ) : PendingWorkspaceOpen

    /** The mode chooser for a trusted workspace whose mode could not be detected. */
    data class ChooseMode(
        val workspace: OkfWorkspace,
    ) : PendingWorkspaceOpen
}
