package dev.kuml.desktop.i18n

/**
 * Lokalisierte UI-Strings für die kUML Desktop App.
 * EN ist der Default-Fallback; DE explizit wählbar.
 */
data class Strings(
    val menuFile: String,
    val menuFileNew: String,
    val menuFileOpen: String,
    val menuFileSave: String,
    val menuFileSaveAs: String,
    val menuFileRecent: String,
    val menuFileRecentEmpty: String,
    val menuFileRecentClear: String,
    val menuFileQuit: String,
    val menuEdit: String,
    val menuEditUndo: String,
    val menuEditRedo: String,
    val menuEditFind: String,
    val menuView: String,
    val menuViewTheme: String,
    val menuViewLanguage: String,
    val menuHelp: String,
    val menuHelpDocs: String,
    val menuHelpAbout: String,
    val statusRendering: String,
    val statusReady: String,
    val statusNoDiagram: String,
    val dialogOpenTitle: String,
    val dialogSaveTitle: String,
    val dialogUnsavedTitle: String,
    val dialogUnsavedMessage: String,
    val dialogUnsavedSave: String,
    val dialogUnsavedDiscard: String,
    val dialogUnsavedCancel: String,
    val dialogFileNotFound: String,
    val dialogIoError: String,
    val dialogClose: String,
    // V3.7.x — Export (design-review P3)
    val menuFileExportSvg: String,
    val menuFileExportPng: String,
    val menuFileExportWorkspace: String,
    val menuFileExportWorkspacePdf: String,
    val pdfExportTitle: String,
    val pdfPresetHandbook: String,
    val pdfPresetPerDocument: String,
    val pdfPresetDiagrams: String,
    val pdfAdvanced: String,
    val pdfScopeAll: String,
    val pdfScopeFolder: String,
    val pdfScopeFolderHint: String,
    val pdfPage: String,
    val pdfOrientation: String,
    val pdfOrientationAuto: String,
    val pdfOrientationPortrait: String,
    val pdfOrientationLandscape: String,
    val pdfCover: String,
    val pdfToc: String,
    val pdfHeaderFooter: String,
    val pdfDraft: String,
    val pdfAuthor: String,
    val pdfVersion: String,
    val pdfDate: String,
    val pdfSplit: String,
    val pdfDisabledTocForDiagrams: String,
    val pdfDisabledCoverForDiagrams: String,
    val pdfDisabledSplitNotDiagrams: String,
    val pdfUntrustedReason: String,
    val pdfScaleWarning: String,
    val pdfExportAnyway: String,
    val pdfProgress: String,
    val pdfExportDone: String,
    val pdfExportFailed: String,
    val pdfOverwriteConfirm: String,
    val pdfOverwriteDirConfirm: String,
    val pdfDiagramFailures: String,
    val pdfBusy: String,
    val pdfExportButton: String,
    val pdfSaveButton: String,
    val pdfCancel: String,
    val pdfClose: String,
    val pdfEngineeringReason: String,
    val dialogExportTitle: String,
    // V3.0.24 — AI panel strings
    val menuAi: String,
    val aiPanelTitle: String,
    val aiSend: String,
    val aiStop: String,
    val aiNewSession: String,
    val aiTokenLabel: String,
    val aiCostLabel: String,
    val aiNoApiKey: String,
    val aiPrivacyBlocked: String,
    // V3.0.13 — Plugin Manager
    val menuTools: String,
    val menuToolsPluginManager: String,
    val pluginManagerTitle: String,
    // V3.6.4 — Knowledge Workspace viewer
    val menuFileOpenWorkspace: String,
    val menuFileCloseWorkspace: String,
    val dialogOpenWorkspaceTitle: String,
    val workspaceTrustTitle: String,
    val workspaceTrustMessage: String,
    val workspaceTrustAccept: String,
    val workspaceTrustDecline: String,
    val workspaceUnknownTitle: String,
    val workspaceUnknownMessage: String,
    val workspaceOpenAsKnowledge: String,
    val workspaceOpenAsEngineering: String,
    val workspaceOpenCancel: String,
    val previewProseEmpty: String,
    val previewNotTrusted: String,
    val previewFit: String,
    // P2 — zoom control tooltips (icon buttons replaced "+"/"–" text glyphs, design review)
    val previewZoomIn: String,
    val previewZoomOut: String,
    val workspaceBadgeDiagram: String,
    val workspaceBadgeProse: String,
    val workspaceBadgeUnknown: String,
    val workspaceBadgeUnknownNamed: String,
    val workspaceBacklinksLabel: String,
    // V3.7.x — Plugin Manager i18n (design-review P5)
    val pluginManagerHeadline: String,
    val pluginManagerTabThemes: String,
    val pluginManagerTabTransformers: String,
    val pluginManagerTabReverseEngines: String,
    val pluginManagerTabRegistry: String,
    val pluginManagerNoThemes: String,
    val pluginManagerNoTransformers: String,
    val pluginManagerNoReverseEngines: String,
    val pluginManagerRegistryUnreachable: String,
    val pluginManagerRegistryEmpty: String,
    val pluginManagerShowLess: String,
    val pluginManagerShowAllReviews: String,
    val pluginManagerScreenshotTitle: String,
    // V3.7.x — AI input placeholder i18n (design-review P5)
    val aiInputPlaceholder: String,
    // V3.7.1 — AI provider settings
    val menuAiProviderSettings: String,
    val aiProviderSettingsHeadline: String,
    val aiManageProviders: String,
    val aiPrivacyModeLabel: String,
    val aiPrivacyModeHint: String,
    val aiPrivacyConfirmTitle: String,
    val aiPrivacyConfirmBody: String,
    val aiPrivacyConfirmAccept: String,
    val aiPrivacyConfirmCancel: String,
    val aiPrivacyBadge: String,
    val aiProviderLocal: String,
    val aiProviderCloud: String,
    val aiProviderNoModels: String,
    val aiProviderNeedsKey: String,
    val aiProviderBlockedByPrivacy: String,
    val aiProviderNeedsModel: String,
    val aiKeySave: String,
    val aiKeyChange: String,
    val aiKeyDelete: String,
    val aiKeyPlaceholder: String,
    val aiVaultPlainWarning: String,
    val aiDefaultProvider: String,
    val aiDefaultModel: String,
    // P3 — real Ollama model list (dropdown Loading/Unavailable states)
    val aiOllamaModelsLoading: String,
    val aiOllamaModelsUnavailable: String,
    val aiOllamaPullHint: String,
    // P5 — view mode segmented control (source/split/diagram)
    val viewModeSource: String,
    val viewModeSplit: String,
    val viewModeDiagram: String,
    val menuViewMode: String,
    // V3.7.4 — AI input Enter-to-send hint (design-review P2)
    val aiInputHint: String,
    // V3.7.4 — macOS Keychain credential-misrouting fix: legacy shared-item notice (P1)
    val aiVaultLegacyKeychainNotice: String,
    // V3.7.5 — dismiss button for the above (review fix: notice never had a way to go away)
    val aiVaultLegacyKeychainDismiss: String,
    // V3.7.4 — desktop watermark toggle (design-review P9)
    val menuViewWatermark: String,
    // V3.7.4 — editor find bar (design-review P8)
    val findPlaceholder: String,
    val findNext: String,
    val findPrevious: String,
    val findClose: String,
    val findMatchCase: String,
    val findNoMatch: String,
    // V3.x — Live-Simulation von Zustandsautomaten im Editor (Tools ▸ Simulieren)
    val menuToolsSimulate: String,
    val menuToolsSimulateStop: String,
    val simUnsupportedDiagram: String,
    val simStep: String,
    val simAutoAdvance: String,
    val simPause: String,
    val simReset: String,
    val simClose: String,
    val simMoreEvents: String,
    val simEventNotEnabled: String,
    val simStaleModel: String,
    val simScrubbing: String,
    val simDiscardedSteps: String,
    val simStayed: String,
    val simGuardFailed: String,
    val simGuardTimeout: String,
    val simTerminated: String,
    val simError: String,
    val simStartFailed: String,
    val simAutoStopped: String,
    val simTraceTitle: String,
    // Simulator inspector, variables and payload texts: a separate class because a JVM constructor
    // is limited to 255 parameters and this one would exceed it.
    val simulator: SimulatorStrings,
    val pdfExport: PdfExportStrings,
    // About dialog texts: a separate class (JVM constructor limit of 255 parameters).
    val about: AboutStrings,
    // Preview toolbar: 1:1, center and fit shortcut texts (JVM constructor limit of 255 parameters).
    val previewView: PreviewViewStrings,
    // Knowledge Workspace column dividers: a separate class (JVM constructor limit of 255 parameters).
    val workspaceLayout: WorkspaceLayoutStrings,
    // V-next — editable OKF Knowledge Workspace documents (Read/Edit toggle, save gate)
    val docEditRead: String,
    val docEditEdit: String,
    val docEditType: String,
    val docEditTitle: String,
    val docEditCustomType: String,
    val docEditDirty: String,
    val docSaveIoError: String,
    val docSaveOutsideRoot: String,
    // Bugfix (review finding) — one message per WorkspaceWriteGuard.Rejection reason,
    // replacing docSaveOutsideRoot being (mis)used for every rejection regardless of cause.
    val docSaveRejectedSymlink: String,
    val docSaveRejectedNotRegularFile: String,
    val docSaveRejectedUnknownDocument: String,
    val docSaveRejectedIoError: String,
    // V3.x — "New Workspace…" dialog (FT-Desktop-New-Workspace)
    val menuFileNewWorkspace: String,
    val newWorkspaceTitle: String,
    val newWorkspaceNameLabel: String,
    val newWorkspaceNameHint: String,
    val newWorkspaceNameEmpty: String,
    val newWorkspaceModeLabel: String,
    val newWorkspaceModeKnowledge: String,
    val newWorkspaceModeKnowledgeHint: String,
    val newWorkspaceModeEngineering: String,
    val newWorkspaceModeEngineeringHint: String,
    val newWorkspaceTargetLabel: String,
    val newWorkspaceBrowse: String,
    val newWorkspaceChooseParentTitle: String,
    val newWorkspaceTargetNotEmpty: String,
    val newWorkspaceCreate: String,
    val newWorkspaceCancel: String,
    val newWorkspaceFailed: String,
    // Local MCP server (Tools ▸ MCP-Server…)
    val menuToolsMcpServer: String,
    val mcpDialogTitle: String,
    val mcpEnabled: String,
    val mcpStatusOff: String,
    val mcpStatusRunning: String,
    val mcpStatusError: String,
    val mcpPortLabel: String,
    val mcpPortChanged: String,
    val mcpTokenLabel: String,
    val mcpCopyToken: String,
    val mcpRegenerateToken: String,
    val mcpRegenerateWarning: String,
    val mcpCopyCommand: String,
    val mcpCommandWarning: String,
    val mcpCopied: String,
    val mcpScriptReplacedNotice: String,
    val mcpStatusBarIndicator: String,
    val mcpUndo: String,
    val mcpNoticeWorkspaceWritten: String,
    val mcpNoticeWorkspaceCreated: String,
    val mcpNoticeWorkspaceDeleted: String,
    val workspaceDiskConflictMessage: String,
    val workspaceDiskConflictReload: String,
    val workspaceDiskConflictKeep: String,
    val mcpSecurityNotice: String,
    val splitDividerDescription: String,
) {
    // Nested in about (255-parameter constructor limit): the MCP dialog hint.
    val mcpHint: McpHintStrings get() = about.mcpHint

    // Nested in about (255-parameter constructor limit): plugin warnings of the Plugin Manager.
    val pluginWarnings: PluginWarningStrings get() = about.pluginWarnings

    // Nested in pdfExport: Strings itself is at the JVM constructor limit of 255 parameters.
    val pdfStatus: PdfStatusStrings get() = pdfExport.status
    val pdfPageStrategy: String get() = pdfExport.pdfPageStrategy
    val pdfPageStrategyAuto: String get() = pdfExport.pdfPageStrategyAuto
    val pdfPageStrategyFixed: String get() = pdfExport.pdfPageStrategyFixed
    val pdfTiling: String get() = pdfExport.pdfTiling
    val pdfPageStrategyHint: String get() = pdfExport.pdfPageStrategyHint
    val pdfMinScale: String get() = pdfExport.pdfMinScale
    val pdfLayoutSummary: String get() = pdfExport.pdfLayoutSummary
    val pdfDisabledOrientationAuto: String get() = pdfExport.pdfDisabledOrientationAuto
    val previewExport: PreviewExportStrings get() = pdfExport.previewExport

    // The Strings constructor is at the JVM parameter limit, so the OKF alias texts live in the nested group.
    val workspaceAliasChangeTo: String get() = pdfExport.previewExport.aliasChangeTo
    val workspaceAliasNoLongerAlias: String get() = pdfExport.previewExport.aliasNoLongerAlias
    val menuExtra: MenuExtraStrings get() = about.menu
    val latexExport: LatexExportStrings get() = pdfExport.latexExport
    val workspaceLatexExport: WorkspaceLatexExportStrings get() = pdfExport.workspaceLatex
    val aiDialog: AiDialogStrings get() = simulator.aiDialog
    val simInspectorTitle: String get() = simulator.simInspectorTitle
    val simVariablesTitle: String get() = simulator.simVariablesTitle
    val simInspectorToggle: String get() = simulator.simInspectorToggle
    val simAdvance1s: String get() = simulator.simAdvance1s
    val simAdvance10s: String get() = simulator.simAdvance10s
    val simNextTimer: String get() = simulator.simNextTimer
    val simNextTimerIn: String get() = simulator.simNextTimerIn
    val simNoTimerArmed: String get() = simulator.simNoTimerArmed
    val simTimersTitle: String get() = simulator.simTimersTitle
    val simTimerRow: String get() = simulator.simTimerRow
    val simActiveLeaves: String get() = simulator.simActiveLeaves
    val simHistoryTitle: String get() = simulator.simHistoryTitle
    val simProseTitle: String get() = simulator.simProseTitle
    val simProseQuestion: String get() = simulator.simProseQuestion
    val simYes: String get() = simulator.simYes
    val simNo: String get() = simulator.simNo
    val simGuardProse: String get() = simulator.simGuardProse
    val simTimeLimit: String get() = simulator.simTimeLimit
    val menuToolsSimInspector: String get() = simulator.menuToolsSimInspector
    val simSectionCollapsed: String get() = simulator.simSectionCollapsed
    val simSectionExpanded: String get() = simulator.simSectionExpanded
    val simSidePanelResize: String get() = simulator.simSidePanelResize
    val simInheritedFrom: String get() = simulator.simInheritedFrom
    val simCompletionTrigger: String get() = simulator.simCompletionTrigger
    val simNoGuard: String get() = simulator.simNoGuard
    val simGuardTrue: String get() = simulator.simGuardTrue
    val simGuardFalse: String get() = simulator.simGuardFalse
    val simGuardError: String get() = simulator.simGuardError
    val simEvaluating: String get() = simulator.simEvaluating
    val simNoTransitionsHere: String get() = simulator.simNoTransitionsHere
    val simDraftPayloadFootnote: String get() = simulator.simDraftPayloadFootnote
    val simScrubbingFootnote: String get() = simulator.simScrubbingFootnote
    val simNotEnabledTitle: String get() = simulator.simNotEnabledTitle
    val simWhyNoTransition: String get() = simulator.simWhyNoTransition
    val simWhyGuardFalse: String get() = simulator.simWhyGuardFalse
    val simWhyGuardError: String get() = simulator.simWhyGuardError
    val simNotSet: String get() = simulator.simNotSet
    val simEditGuard: String get() = simulator.simEditGuard
    val simEditGuardReturnLive: String get() = simulator.simEditGuardReturnLive
    val simGuardEdited: String get() = simulator.simGuardEdited
    val simRevertGuard: String get() = simulator.simRevertGuard
    val simOriginalGuard: String get() = simulator.simOriginalGuard
    val simTemporaryBand: String get() = simulator.simTemporaryBand
    val simProtectedConfirmTitle: String get() = simulator.simProtectedConfirmTitle
    val simProtectedConfirmBody: String get() = simulator.simProtectedConfirmBody
    val simConfirm: String get() = simulator.simConfirm
    val simCancel: String get() = simulator.simCancel
    val simGuardField: String get() = simulator.simGuardField
    val simApply: String get() = simulator.simApply
    val simGuardTooLong: String get() = simulator.simGuardTooLong
    val simVarSet: String get() = simulator.simVarSet
    val simVarUnset: String get() = simulator.simVarUnset
    val simVarAdd: String get() = simulator.simVarAdd
    val simVarName: String get() = simulator.simVarName
    val simVarValue: String get() = simulator.simVarValue
    val simVarTypeBool: String get() = simulator.simVarTypeBool
    val simVarTypeNumber: String get() = simulator.simVarTypeNumber
    val simVarTypeText: String get() = simulator.simVarTypeText
    val simVarReadOnly: String get() = simulator.simVarReadOnly
    val simViewingHistory: String get() = simulator.simViewingHistory
    val simVarNone: String get() = simulator.simVarNone
    val simVarReferenced: String get() = simulator.simVarReferenced
    val simVarSwitchA11y: String get() = simulator.simVarSwitchA11y
    val simVarErrEmpty: String get() = simulator.simVarErrEmpty
    val simVarErrNotNumber: String get() = simulator.simVarErrNotNumber
    val simVarErrRange: String get() = simulator.simVarErrRange
    val simVarErrNotFinite: String get() = simulator.simVarErrNotFinite
    val simVarErrTooLong: String get() = simulator.simVarErrTooLong
    val simVarErrName: String get() = simulator.simVarErrName
    val simVarErrTooMany: String get() = simulator.simVarErrTooMany
    val simVarErrExists: String get() = simulator.simVarErrExists
    val simVarErrReadOnly: String get() = simulator.simVarErrReadOnly
    val simPayloadLabel: String get() = simulator.simPayloadLabel
    val simPayloadErrTooLarge: String get() = simulator.simPayloadErrTooLarge
    val simPayloadErrTooDeep: String get() = simulator.simPayloadErrTooDeep
    val simPayloadErrSyntax: String get() = simulator.simPayloadErrSyntax
    val simPayloadErrNotObject: String get() = simulator.simPayloadErrNotObject
    val simPayloadErrReserved: String get() = simulator.simPayloadErrReserved
    val simPayloadAtPosition: String get() = simulator.simPayloadAtPosition
    val simInvalidPayload: String get() = simulator.simInvalidPayload
    val simPreviewFallbackHint: String get() = simulator.simPreviewFallbackHint
    val simPreviewUnavailable: String get() = simulator.simPreviewUnavailable

    companion object {
        val DE =
            Strings(
                menuFile = "Datei",
                menuFileNew = "Neu",
                menuFileOpen = "Öffnen…",
                menuFileSave = "Speichern",
                menuFileSaveAs = "Speichern unter…",
                menuFileRecent = "Zuletzt geöffnet",
                menuFileRecentEmpty = "(Keine zuletzt geöffneten Dateien)",
                menuFileRecentClear = "Verlauf löschen",
                menuFileQuit = "Beenden",
                menuEdit = "Bearbeiten",
                menuEditUndo = "Rückgängig",
                menuEditRedo = "Wiederholen",
                menuEditFind = "Suchen…",
                menuView = "Ansicht",
                menuViewTheme = "Theme",
                menuViewLanguage = "Sprache",
                menuHelp = "Hilfe",
                menuHelpDocs = "Dokumentation…",
                menuHelpAbout = "Über kUML…",
                statusRendering = "Rendering…",
                statusReady = "Bereit",
                statusNoDiagram = "Kein Diagramm",
                dialogOpenTitle = "kUML-Skript öffnen",
                dialogSaveTitle = "kUML-Skript speichern",
                dialogUnsavedTitle = "Ungespeicherte Änderungen",
                dialogUnsavedMessage = "Das Dokument hat ungespeicherte Änderungen. Möchten Sie es vor dem Schließen speichern?",
                dialogUnsavedSave = "Speichern",
                dialogUnsavedDiscard = "Verwerfen",
                dialogUnsavedCancel = "Abbrechen",
                dialogFileNotFound = "Datei nicht gefunden",
                dialogIoError = "Fehler beim Lesen/Schreiben der Datei",
                dialogClose = "Schließen",
                menuFileExportSvg = "SVG exportieren…",
                menuFileExportPng = "PNG exportieren…",
                menuFileExportWorkspace = "Workspace exportieren",
                menuFileExportWorkspacePdf = "Als PDF…",
                pdfExportTitle = "Workspace als PDF exportieren",
                pdfPresetHandbook = "Handbuch (ein Buch)",
                pdfPresetPerDocument = "Je Dokument eine PDF",
                pdfPresetDiagrams = "Diagramm-Mappe",
                pdfAdvanced = "Erweitert",
                pdfScopeAll = "Alle Dokumente",
                pdfScopeFolder = "Nur Ordner",
                pdfScopeFolderHint = "Ordner relativ zum Workspace, z. B. articles",
                pdfPage = "Papierformat",
                pdfOrientation = "Ausrichtung",
                pdfOrientationAuto = "Automatisch",
                pdfOrientationPortrait = "Hochformat",
                pdfOrientationLandscape = "Querformat",
                pdfCover = "Deckblatt",
                pdfToc = "Inhaltsverzeichnis",
                pdfHeaderFooter = "Kopf- und Fußzeile",
                pdfDraft = "Wasserzeichen ENTWURF",
                pdfAuthor = "Autor",
                pdfVersion = "Version",
                pdfDate = "Datum (JJJJ-MM-TT)",
                pdfSplit = "Eine Datei je Diagramm",
                pdfDisabledTocForDiagrams = "Nicht verfügbar: die Diagramm-Mappe hat kein Inhaltsverzeichnis.",
                pdfDisabledCoverForDiagrams = "Nicht verfügbar: die Diagramm-Mappe hat kein Deckblatt.",
                pdfDisabledSplitNotDiagrams = "Nur für die Diagramm-Mappe verfügbar.",
                pdfUntrustedReason =
                    "Dieser Workspace ist nicht als vertrauenswürdig markiert. " +
                        "Der Export führt die Diagramm-Skripte aus; bitte zuerst vertrauen.",
                pdfScaleWarning = "%1\$d Diagramm(e) sind unleserlich: %2\$s",
                pdfExportAnyway = "Trotzdem exportieren",
                pdfProgress = "%1\$d von %2\$d Dokumenten",
                pdfExportDone = "PDF geschrieben: %1\$s",
                pdfExportFailed = "Export fehlgeschlagen: %1\$s",
                pdfOverwriteConfirm = "Die Datei existiert bereits. Überschreiben?",
                pdfOverwriteDirConfirm = "%1\$d Datei(en) im Zielordner existieren bereits (%2\$s). Überschreiben?",
                pdfDiagramFailures = "%1\$d Diagramm(e) konnten nicht gerendert werden und fehlen im PDF: %2\$s",
                pdfBusy = "Gerade wird ein anderes Diagramm gerendert. Bitte kurz warten.",
                pdfExportButton = "Prüfen und exportieren",
                pdfSaveButton = "Speichern…",
                pdfCancel = "Abbrechen",
                pdfClose = "Schließen",
                pdfEngineeringReason = "Der PDF-Export gilt für Wissens-Workspaces, nicht für Engineering-Workspaces.",
                dialogExportTitle = "Diagramm exportieren",
                menuAi = "KI",
                aiPanelTitle = "AI Assistant",
                aiSend = "Senden",
                aiStop = "Stopp",
                aiNewSession = "Neue Sitzung",
                aiTokenLabel = "Tokens",
                aiCostLabel = "Kosten",
                aiNoApiKey = "API-Schlüssel fehlt",
                aiPrivacyBlocked = "Privacy-Modus: Cloud blockiert",
                menuTools = "Tools",
                menuToolsPluginManager = "Plugin Manager…",
                pluginManagerTitle = "Plugin Manager",
                menuFileOpenWorkspace = "Workspace öffnen…",
                menuFileCloseWorkspace = "Workspace schließen",
                dialogOpenWorkspaceTitle = "OKF-Workspace öffnen",
                workspaceTrustTitle = "Workspace vertrauen?",
                workspaceTrustMessage =
                    "Dieser Workspace enthält kUML-Skripte, die beim Öffnen von Diagrammen " +
                        "ausgeführt werden. Öffnen Sie ihn nur, wenn Sie der Quelle vertrauen.\n\nPfad: %s",
                workspaceTrustAccept = "Vertrauen",
                workspaceTrustDecline = "Nicht vertrauen",
                workspaceUnknownTitle = "Workspace-Modus unbekannt",
                workspaceUnknownMessage =
                    "Es konnte weder ein Knowledge- noch ein Engineering-Workspace erkannt werden. " +
                        "Wie soll das Verzeichnis geöffnet werden?",
                workspaceOpenAsKnowledge = "Als Knowledge-Workspace öffnen",
                workspaceOpenAsEngineering = "Als Engineering-Workspace öffnen",
                workspaceOpenCancel = "Abbrechen",
                previewProseEmpty = "Kein Diagramm in diesem Dokument",
                previewNotTrusted = "Workspace nicht vertraut — Rendering deaktiviert",
                previewFit = "Anpassen",
                previewZoomIn = "Vergrößern",
                previewZoomOut = "Verkleinern",
                workspaceBadgeDiagram = "Enthält ein Diagramm (%s)",
                workspaceBadgeProse = "Prosa oder Sammlung, kein Diagramm",
                workspaceBadgeUnknown = "Unbekannter Dokumenttyp",
                workspaceBadgeUnknownNamed = "Unbekannter Dokumenttyp „%s“",
                workspaceBacklinksLabel = "Verlinkt von:",
                pluginManagerHeadline = "Geladene Erweiterungen",
                pluginManagerTabThemes = "Themes",
                pluginManagerTabTransformers = "Transformer",
                pluginManagerTabReverseEngines = "Reverse-Engines",
                pluginManagerTabRegistry = "Registry",
                pluginManagerNoThemes = "Keine Themes geladen",
                pluginManagerNoTransformers = "Keine Transformer geladen",
                pluginManagerNoReverseEngines = "Keine Reverse-Engines geladen",
                pluginManagerRegistryUnreachable = "Registry nicht erreichbar",
                pluginManagerRegistryEmpty = "Keine Plugins in der Registry",
                pluginManagerShowLess = "Weniger anzeigen",
                pluginManagerShowAllReviews = "Alle Reviews anzeigen (%d)",
                pluginManagerScreenshotTitle = "Screenshot",
                aiInputPlaceholder = "Modell beschreiben…",
                menuAiProviderSettings = "KI-Anbieter…",
                aiProviderSettingsHeadline = "KI-Anbieter",
                aiManageProviders = "Anbieter…",
                aiPrivacyModeLabel = "Privacy-Modus",
                aiPrivacyModeHint =
                    "Solange der Privacy-Modus aktiv ist, verlässt kein Modellinhalt Ihren Rechner — " +
                        "nur lokale Anbieter wie Ollama sind wählbar.",
                aiPrivacyConfirmTitle = "Privacy-Modus ausschalten?",
                aiPrivacyConfirmBody =
                    "Ab dem nächsten Aufruf werden Prompts, Diagramm-Quelltext und Dateiinhalte an " +
                        "den ausgewählten Cloud-Anbieter übertragen. Fortfahren?",
                aiPrivacyConfirmAccept = "Deaktivieren und fortfahren",
                aiPrivacyConfirmCancel = "Aktiv lassen",
                aiPrivacyBadge = "Privat",
                aiProviderLocal = "Lokal",
                aiProviderCloud = "Cloud",
                aiProviderNoModels = "Für diesen Anbieter ist derzeit kein Modell auflösbar.",
                aiProviderNeedsKey = "Tragen Sie einen API-Schlüssel ein, um diesen Anbieter zu aktivieren.",
                aiProviderBlockedByPrivacy = "Im Privacy-Modus gesperrt.",
                aiProviderNeedsModel = "Tragen Sie zuerst ein Modell ein, um diesen Anbieter zu aktivieren.",
                aiKeySave = "Speichern",
                aiKeyChange = "Ändern",
                aiKeyDelete = "Löschen",
                aiKeyPlaceholder = "API-Schlüssel",
                aiVaultPlainWarning = "Kein OS-Schlüsselspeicher verfügbar — Schlüssel werden unverschlüsselt abgelegt.",
                aiDefaultProvider = "Standard",
                aiDefaultModel = "Modell",
                aiOllamaModelsLoading = "Lädt Modelle…",
                aiOllamaModelsUnavailable = "Ollama nicht erreichbar: %s",
                aiOllamaPullHint =
                    "Prüfen Sie, ob Ollama unter http://localhost:11434 läuft, und laden Sie ein " +
                        "Modell mit \"ollama pull <modell>\" herunter.",
                viewModeSource = "Quelltext",
                viewModeSplit = "Geteilt",
                viewModeDiagram = "Diagramm",
                menuViewMode = "Ansichtsmodus",
                aiInputHint = "Enter senden · Shift+Enter Zeilenumbruch",
                aiVaultLegacyKeychainNotice =
                    "Aus einer früheren Version liegt im Schlüsselbund noch ein gemeinsamer Eintrag, dessen " +
                        "Anbieter nicht mehr eindeutig bestimmbar ist. kUML verwendet ihn nicht mehr — bitte " +
                        "tragen Sie die betroffenen API-Schlüssel hier neu ein.",
                aiVaultLegacyKeychainDismiss = "Verstanden",
                menuViewWatermark = "Wasserzeichen „Powered by kUML“",
                findPlaceholder = "Suchen…",
                findNext = "Nächster Treffer",
                findPrevious = "Voriger Treffer",
                findClose = "Schließen",
                findMatchCase = "Groß-/Kleinschreibung",
                findNoMatch = "Kein Treffer",
                menuToolsSimulate = "Simulieren",
                menuToolsSimulateStop = "Simulation beenden",
                simUnsupportedDiagram = "Simulation nur für UML-Zustandsautomaten und SysML-2-STM",
                simStep = "Schritt",
                simAutoAdvance = "Automatisch weiter",
                simPause = "Pause",
                simReset = "Zurücksetzen",
                simClose = "Simulation beenden",
                simMoreEvents = "Weitere…",
                simEventNotEnabled = "Im aktuellen Zustand nicht möglich",
                simStaleModel = "Skript geändert — Simulation zeigt den alten Stand",
                simScrubbing = "Schritt %1\$d von %2\$d — Live-Ende verlassen",
                simDiscardedSteps = "%d Schritte verworfen",
                simStayed = "Kein Übergang: %s",
                simGuardFailed = "Guard von %1\$s nicht erfüllt: %2\$s",
                simGuardTimeout = "Guard von %1\$s abgebrochen (Sandbox): %2\$s",
                simTerminated = "Automat beendet",
                simError = "Simulationsfehler: %s",
                simStartFailed = "Simulation konnte nicht gestartet werden: %s",
                simAutoStopped = "Automatisch angehalten: %s",
                simTraceTitle = "Verlauf",
                previewView =
                    PreviewViewStrings(
                        actualSize = "Tatsächliche Größe (1:1)",
                        center = "Zentrieren",
                        fitWithShortcuts = "Anpassen (%1\$s0 oder %2\$s)",
                        homeKey = "Pos1",
                        ctrlKey = "Strg+",
                        uiViews =
                            UiViewStrings(
                                menu = "UI-Ansicht",
                                next = "Nächste Ansicht",
                                previous = "Vorige Ansicht",
                                focusList = "Ansichtenliste fokussieren",
                                keep = "Diese Ansicht behalten",
                                listLabel = "Ansichten",
                                heading = "Ansichten · %1\$d von %2\$d",
                                variantLabel = "Variante: %1\$s (%2\$s)",
                                dialogLabel = "Dialog: %1\$s (%2\$s)",
                                variantShort = "Variante: %1\$s",
                                dialogShort = "Dialog: %1\$s",
                                updating = "Vorschau wird aktualisiert: %1\$s.",
                                pendingError =
                                    "„%1\$s“ wird angezeigt, sobald der Skriptfehler behoben ist. " +
                                        "Gezeigt und exportiert wird „%2\$s“.",
                                fallback = "Die gewählte Ansicht ist nicht mehr im Modell. Gezeigt wird %1\$s.",
                                truncated =
                                    "Gezeigt werden die ersten 500 von %1\$d Ansichten. Weitere Screens und Varianten: " +
                                        "\"kuml render --screen\" (mit \"--variant\"). " +
                                        "Dialoge jenseits der Grenze sind nur nach Aufteilen des Modells sichtbar.",
                                duplicateFileName =
                                    "Zwei Varianten ergeben denselben Dateinamen. \"kuml render\" schreibt erst wieder " +
                                        "alle Bilder, wenn eine umbenannt ist.",
                                warningsCount = "%1\$d Hinweise",
                                oneWarning = "1 Hinweis",
                                moreWarnings = "und %1\$d weitere",
                            ),
                    ),
                about =
                    AboutStrings(
                        menu =
                            MenuExtraStrings(
                                helpReportIssue = "Problem melden…",
                                captionLanguage = "Oberflächensprache",
                                captionWorkspaceExport = "Exportformat",
                                captionRecentFiles = "Zuletzt geöffnete Dateien",
                            ),
                        title = "Über kUML Desktop",
                        body = "Die native Desktop-App für die kUML-Modellierungssprache.",
                        version = "Version",
                        productName = "kUML Desktop",
                        copyright = "© 2025–2026 Irakli Betchvaia",
                        buildDate = "Build-Datum",
                        java = "Java",
                        unknown = "unbekannt",
                        copyInfo = "Versionsinfo kopieren",
                        copied = "Kopiert",
                        openLicenses = "Open-Source-Lizenzen",
                        linkWebsiteA11y = "kUML-Webseite im Browser öffnen",
                        linkLicenseA11y = "Apache-2.0-Lizenztext im Browser öffnen",
                        browserFailed = "Der Browser konnte nicht geöffnet werden.",
                        licensesTitle = "Open-Source-Lizenzen",
                        licensesUnavailable = "Der Lizenztext konnte nicht geladen werden.",
                        mcpHint =
                            McpHintStrings(
                                appMustRun =
                                    "Der MCP-Server läuft nur, solange kUML Desktop geöffnet und der Schalter oben eingeschaltet ist. " +
                                        "Sonst meldet der Client connection refused.",
                                portStable =
                                    "Der Port bleibt über Neustarts erhalten, solange er frei ist. Ist er belegt, wird ein neuer Port " +
                                        "mit neuem Token vergeben, und der Befehl muss erneut kopiert werden.",
                                workspaceTrustRequestedByMcp =
                                    "Ein MCP-Client (KI-Agent) hat darum gebeten, diesen Workspace zu öffnen. " +
                                        "Vertrauen Sie ihm nur, wenn Sie damit gerechnet haben.",
                                noticeWorkspaceOpened = "Ein MCP-Client hat den Workspace \"%s\" geöffnet.",
                                activityRecentTitle = "Letzte MCP-Aufrufe",
                                activityNoCalls = "Noch kein Aufruf",
                                activityBusy = "läuft",
                                activityFailed = "Fehler",
                            ),
                        pluginWarnings =
                            PluginWarningStrings(
                                localNotLoadable = "kUML lädt die installierte Datei nicht.",
                                localIncompatible = "Das installierte Plugin ist mit dieser kUML-Version nicht kompatibel.",
                                signatureNotVerified = "Ohne geprüfte Signatur installiert (--allow-unsigned).",
                                signatureCheckSkipped = "Mit übersprungener Signaturprüfung installiert.",
                                signatureNotChecked = "In den Installationsnachweis übernommen; eine Signatur wurde nicht geprüft.",
                                duplicateId = "Die Registry führt diese Plugin-ID mehrfach; verwendet wird der erste lesbare Eintrag.",
                                entryPartlyUnreadable = "Einige Releases dieses Registry-Eintrags sind nicht lesbar.",
                                noSigningKey = "Die Registry nennt keinen Signaturschlüssel für dieses Plugin.",
                                noUsableKey = "Die Registry nennt keinen heute nutzbaren Signaturschlüssel.",
                                noCompatibleRelease = "Kein aufgeführtes Release lässt sich auf dieser kUML-Version installieren.",
                                versionNotListed = "Die installierte Version ist in der Registry nicht aufgeführt.",
                                versionAmbiguous = "Die Registry führt die installierte Version mehrfach.",
                                hashDiffers = "Die installierte Datei weicht vom Registry-Release derselben Version ab.",
                                keyRevokedNote = "Mindestens ein Signaturschlüssel ist widerrufen; ein anderer ist nutzbar.",
                                noRelease = "Die Registry führt kein installierbares Release.",
                                warningLine = "⚠ Warnung: %s",
                                noteLine = "Hinweis: %s",
                                detail = "Details (englisch): %s",
                                disclaimer =
                                    "Hinweise stammen aus den Registry-Daten und sind keine Sicherheitsprüfung. Plugins laufen " +
                                        "mit Ihren vollen Benutzerrechten.",
                                skipped = "Nicht lesbare Einträge oder Releases der Registry: %d",
                                rangeNotChecked = "Nicht geprüft: kUML-Versionsbereich der Plugins (diese kUML-Version ist nicht lesbar).",
                                unavailableNote = "Ob etwas gegen ein Plugin spricht, ist daher unbekannt.",
                                keyActive = "aktiv",
                                keyNotYetValid = "noch nicht gültig",
                                keyExpired = "abgelaufen",
                                keyRevoked = "widerrufen",
                                keyUnreadableDate = "Datum nicht lesbar",
                            ),
                    ),
                workspaceLayout =
                    WorkspaceLayoutStrings(
                        navDividerDescription = "Trenner zwischen Dateibaum und Editor",
                        editorDividerDescription = "Trenner zwischen Editor und Diagrammvorschau",
                    ),
                pdfExport =
                    PdfExportStrings(
                        pdfPageStrategy = "Seitengröße",
                        pdfPageStrategyAuto = "Automatisch (empfohlen)",
                        pdfPageStrategyFixed = "Fest",
                        pdfTiling = "Große Diagramme auf mehrere Seiten aufteilen",
                        pdfPageStrategyHint =
                            "Automatisch: große Diagramme erhalten ein eigenes Querformat oder A3; " +
                                "was darüber hinausgeht, wird aufgeteilt, damit kein Diagramm unter %1\$d %% verkleinert wird.",
                        pdfMinScale = "Mindestgröße",
                        pdfLayoutSummary = "%1\$d auf A3 gesetzt, %2\$d aufgeteilt (%3\$d Seiten)",
                        pdfDisabledOrientationAuto = "Bei automatischer Seitengröße wählt kUML die Ausrichtung je Diagramm.",
                        status =
                            PdfStatusStrings(
                                idleHint = "Das Layout wird vor dem Speichern geprüft.",
                                warnHeadScale = "%1\$d Diagramm(e) zu klein zum Lesen",
                                warnHeadFailures = "%1\$d Diagramm(e) nicht gerendert",
                                useA3Landscape = "A3 quer verwenden",
                                minScaleHint = "Tipp: Unter „Erweitert“ die Mindestgröße senken.",
                                andMore = "… und %1\$d weitere",
                                overwriteButton = "Überschreiben",
                            ),
                        previewExport =
                            PreviewExportStrings(
                                saveSvg = "Als SVG speichern",
                                savePng = "Als PNG speichern",
                                nothingToSave = "Kein Diagramm zum Speichern",
                                pdfThisDocument = "Dieses Dokument als PDF exportieren",
                                scopeDocument = "Aktuelles Dokument (%s)",
                                noDocumentOpen = "Kein Dokument geöffnet",
                                saveFailed = "Das Diagramm konnte nicht gespeichert werden: %s",
                                unsavedHint = "Ungespeicherte Änderungen sind im PDF nicht enthalten. Speichern Sie das Dokument vorher.",
                                aliasChangeTo = "In %s ändern",
                                aliasNoLongerAlias = "Der Typ ist kein Alias mehr. Es wurde nichts geändert.",
                            ),
                        latexExport =
                            LatexExportStrings(
                                menuItem = "LaTeX (TikZ) exportieren…",
                                toolbarTooltip = "Als LaTeX (TikZ) speichern",
                                unsupportedDiagram =
                                    "Der LaTeX-Export unterstützt UML-, C4-, SysML-2-, BPMN- und Blueprint-Diagramme " +
                                        "(nicht Paket- und ER-Diagramme).",
                                needsScript =
                                    "Der LaTeX-Export braucht ein kUML-Skript mit einem Diagramm; " +
                                        "Markdown-Dokumente werden nicht unterstützt.",
                                dialogTitle = "LaTeX (TikZ) exportieren",
                                standaloneLabel = "Vollständiges Dokument",
                                standaloneHint = "Eine .tex-Datei, die sich direkt mit pdflatex übersetzen lässt.",
                                snippetLabel = "Nur die Abbildung",
                                snippetHint = "Nur die tikzpicture-Umgebung, zum Einbinden in ein eigenes Dokument.",
                                multiDiagramHint = "Das Skript enthält %1\$d Diagramme. Exportiert wird nur das erste: „%2\$s“.",
                                cancel = "Abbrechen",
                                export = "Exportieren…",
                                fileDescription = "LaTeX/TikZ (*.tex)",
                                rendering = "LaTeX wird erzeugt…",
                            ),
                        workspaceLatex =
                            WorkspaceLatexExportStrings(
                                menuItem = "Als LaTeX (TikZ)…",
                                title = "Workspace als LaTeX exportieren",
                                modeDetecting = "Workspace-Typ wird erkannt…",
                                modeKnowledge = "Knowledge-Workspace: ein Dokument mit Kapiteln, Abbildungen und Bildern",
                                modeEngineering = "Engineering-Ordner: pro kUML-Skript eine TikZ-Abbildung, dazu main.tex",
                                targetLabel = "Ausgabeordner",
                                browse = "Wählen…",
                                strictLabel =
                                    "Streng: nichts schreiben, wenn ein Diagramm fehlschlägt, übersprungen wird oder eine Warnung erzeugt",
                                themeLabel = "Diagramm-Theme",
                                idleHint =
                                    "Der Export führt die Diagramm-Skripte dieses Workspace aus. " +
                                        "Er schreibt main.tex, kuml-preamble.tex und die Abbildungen in den Ausgabeordner.",
                                unsavedHint = "Ungespeicherte Änderungen werden nicht exportiert. Speichern Sie das Dokument vorher.",
                                preparing = "Diagramme werden gerendert…",
                                writing = "Dateien werden geschrieben…",
                                exportButton = "Exportieren",
                                cancel = "Abbrechen",
                                close = "Schließen",
                                targetIsRoot = "Der Ausgabeordner darf nicht der Workspace-Ordner selbst sein.",
                                targetInvalid = "Geben Sie einen Ausgabeordner an (ohne Steuerzeichen).",
                                overwriteHeadline = "%1\$d vorhandene Datei(en) würden ersetzt, zum Beispiel: %2\$s",
                                overwriteButton = "Ersetzen",
                                keepExisting = "Vorhandene behalten",
                                strictBlockedHeadline = "Strenger Modus: Es wurde nichts geschrieben.",
                                nothingToExport = "Es konnte kein Diagramm exportiert werden. Es wurde nichts geschrieben.",
                                doneHeadline = "Exportiert nach %s",
                                failedHeadline = "Export fehlgeschlagen: %s",
                                ioError = "Ein-/Ausgabefehler: %s",
                                busy = "Der Renderer ist beschäftigt. Versuchen Sie es gleich noch einmal.",
                                cancelled = "Abgebrochen. Es wurde nichts geschrieben.",
                                showFolder = "Ordner anzeigen",
                                copyReport = "Bericht kopieren",
                                openFolderFailed = "Der Ordner konnte nicht geöffnet werden: %s",
                                moreLines = "… und %d weitere Zeile(n). „Bericht kopieren“ enthält alle.",
                            ),
                    ),
                simulator =
                    SimulatorStrings(
                        simInspectorTitle = "Inspektor",
                        simVariablesTitle = "Variablen",
                        simInspectorToggle = "Inspektor ein- oder ausblenden",
                        simAdvance1s = "+1 s",
                        simAdvance10s = "+10 s",
                        simNextTimer = "Nächster Timer",
                        simNextTimerIn = "Nächster Timer (in %s)",
                        simNoTimerArmed = "Kein Timer scharf: im aktiven Zustand ist kein after- oder at-Übergang definiert",
                        simTimersTitle = "Timer",
                        simTimerRow = "%s (von %s): fällig in %s",
                        simActiveLeaves = "Aktive Blätter",
                        simHistoryTitle = "History-Speicher",
                        simProseTitle = "Freitext-Bedingung",
                        simProseQuestion = "Ist diese Bedingung erfüllt?",
                        simYes = "Ja",
                        simNo = "Nein",
                        simGuardProse = "Freitext, wird nicht ausgewertet",
                        simTimeLimit = "Simulationsgrenze erreicht: %s",
                        menuToolsSimInspector = "Simulations-Inspektor",
                        simSectionCollapsed = "eingeklappt",
                        simSectionExpanded = "aufgeklappt",
                        simSidePanelResize = "Breite des Seitenbereichs ändern",
                        simInheritedFrom = "geerbt von %s",
                        simCompletionTrigger = "(automatisch)",
                        simNoGuard = "kein Guard",
                        simGuardTrue = "wahr",
                        simGuardFalse = "falsch",
                        simGuardError = "Fehler: %s",
                        simEvaluating = "wird ausgewertet…",
                        simNoTransitionsHere = "Keine Übergänge aus dem aktuellen Zustand",
                        simDraftPayloadFootnote = "Ausgewertet mit dem Payload-Entwurf",
                        simScrubbingFootnote = "Mit den aktuellen Guards ausgewertet",
                        simNotEnabledTitle = "Nicht aktiv",
                        simWhyNoTransition = "Kein Übergang aus %s",
                        simWhyGuardFalse = "Alle Guards sind falsch",
                        simWhyGuardError = "Guard nicht auswertbar: %s",
                        simNotSet = "nicht gesetzt",
                        simEditGuard = "Guard bearbeiten",
                        simEditGuardReturnLive = "Zum Live-Stand zurückkehren, um zu bearbeiten",
                        simGuardEdited = "bearbeitet",
                        simRevertGuard = "Ursprünglichen Guard wiederherstellen",
                        simOriginalGuard = "Original: %s",
                        simTemporaryBand = "Temporär, nicht im Skript gespeichert (%d)",
                        simProtectedConfirmTitle = "Geschützten Übergang bearbeiten?",
                        simProtectedConfirmBody =
                            "Der Übergang %s ist geschützt. " +
                                "Bestätigen Sie, um seinen Guard in dieser Simulation zu ändern.",
                        simConfirm = "Bestätigen",
                        simCancel = "Abbrechen",
                        simGuardField = "Guard (OCL)",
                        simApply = "Übernehmen",
                        simGuardTooLong = "Guard auf %d Zeichen begrenzt",
                        simVarSet = "Setzen",
                        simVarUnset = "Entfernen",
                        simVarAdd = "+ Variable hinzufügen",
                        simVarName = "Name",
                        simVarValue = "Wert",
                        simVarTypeBool = "Wahrheitswert",
                        simVarTypeNumber = "Zahl",
                        simVarTypeText = "Text",
                        simVarReadOnly = "in dieser Version schreibgeschützt",
                        simViewingHistory = "Verlauf wird angezeigt, zum Bearbeiten abzweigen",
                        simVarNone = "Keine Variablen",
                        simVarReferenced = "Von Guards gelesen, nicht gesetzt",
                        simVarSwitchA11y = "Wert von %s",
                        simVarErrEmpty = "Bitte einen Wert eingeben",
                        simVarErrNotNumber = "Keine gültige Zahl",
                        simVarErrRange = "Zahl außerhalb des Wertebereichs",
                        simVarErrNotFinite = "Zahl ist nicht endlich",
                        simVarErrTooLong = "Text zu lang (höchstens %d Zeichen)",
                        simVarErrName = "Ungültiger Name (Buchstaben, Ziffern, Unterstrich; höchstens 64 Zeichen)",
                        simVarErrTooMany = "Zu viele Variablen (höchstens %d)",
                        simVarErrExists = "Name ist schon vergeben",
                        simVarErrReadOnly = "Dieser Typ ist schreibgeschützt",
                        simPayloadLabel = "Payload (JSON)",
                        simPayloadErrTooLarge = "Payload zu groß (höchstens %d Byte)",
                        simPayloadErrTooDeep = "Payload zu tief verschachtelt (höchstens %d Ebenen)",
                        simPayloadErrSyntax = "Ungültiges JSON",
                        simPayloadErrNotObject = "Der Payload muss ein JSON-Objekt sein",
                        simPayloadErrReserved = "Schlüssel '%s' ist reserviert",
                        simPayloadAtPosition = " an Position %d",
                        simInvalidPayload = "Payload ungültig, nichts gesendet: %s",
                        simPreviewFallbackHint = "Hervorhebung nicht verfügbar – Diagramm ohne Zustandsmarkierung",
                        simPreviewUnavailable = "Simulation beendet: Das Diagramm konnte nicht angezeigt werden",
                        aiDialog =
                            run {
                                val rejectAll = "Alle ablehnen"
                                AiDialogStrings(
                                    acceptAll = "Alle übernehmen",
                                    rejectAll = rejectAll,
                                    accept = "Übernehmen",
                                    reject = "Ablehnen",
                                    inspect = "Ansehen",
                                    patchFooterWarning = "Hinweis: „$rejectAll“ rollt auch bereits übernommene Patches zurück.",
                                )
                            },
                    ),
                docEditRead = "Lesen",
                docEditEdit = "Bearbeiten",
                docEditType = "Typ",
                docEditTitle = "Titel",
                docEditCustomType = "Eigener Typ…",
                docEditDirty = "Ungespeicherte Änderungen",
                docSaveIoError = "Speichern fehlgeschlagen: %s",
                docSaveOutsideRoot = "Speichern abgelehnt: Ziel liegt außerhalb der Workspace-Wurzel.",
                docSaveRejectedSymlink = "Speichern abgelehnt: Ziel ist ein symbolischer Link.",
                docSaveRejectedNotRegularFile = "Speichern abgelehnt: Ziel ist keine reguläre Datei.",
                docSaveRejectedUnknownDocument = "Speichern abgelehnt: Datei ist dem Workspace nicht bekannt.",
                docSaveRejectedIoError = "Speichern abgelehnt: Dateisystemfehler beim Prüfen des Ziels.",
                menuFileNewWorkspace = "Neuer Workspace…",
                newWorkspaceTitle = "Neuer Workspace",
                newWorkspaceNameLabel = "Name",
                newWorkspaceNameHint = "Pflichtfeld",
                newWorkspaceNameEmpty = "Bitte einen Namen eingeben.",
                newWorkspaceModeLabel = "Modus",
                newWorkspaceModeKnowledge = "Knowledge",
                newWorkspaceModeKnowledgeHint = "Prosa und Diagramme in Markdown — Artikel, Modelle, Glossar.",
                newWorkspaceModeEngineering = "Engineering",
                newWorkspaceModeEngineeringHint = "Reine .kuml.kts-Skripte, keine Prosa.",
                newWorkspaceTargetLabel = "Zielverzeichnis",
                newWorkspaceBrowse = "Durchsuchen…",
                newWorkspaceChooseParentTitle = "Übergeordneten Ordner wählen",
                newWorkspaceTargetNotEmpty = "Zielverzeichnis existiert bereits und ist nicht leer.",
                newWorkspaceCreate = "Erstellen",
                newWorkspaceCancel = "Abbrechen",
                newWorkspaceFailed = "Erstellen fehlgeschlagen: %s",
                menuToolsMcpServer = "MCP-Server…",
                mcpDialogTitle = "MCP-Server",
                mcpEnabled = "MCP-Server aktivieren",
                mcpStatusOff = "Aus",
                mcpStatusRunning = "Läuft auf 127.0.0.1:%d",
                mcpStatusError = "Fehler: %s",
                mcpPortLabel = "Port",
                mcpPortChanged =
                    "Der bisherige Port war belegt. Port und Token wurden neu " +
                        "vergeben — bitte kopieren Sie den Befehl erneut.",
                mcpTokenLabel = "Token",
                mcpCopyToken = "Token kopieren",
                mcpRegenerateToken = "Token neu erzeugen",
                mcpRegenerateWarning = "Das bisherige Token wird ungültig; verbundene Clients müssen neu eingerichtet werden.",
                mcpCopyCommand = "Befehl kopieren",
                mcpCommandWarning =
                    "Der Befehl enthält das Token im Klartext. Teilen Sie ihn mit niemandem; die " +
                        "Zwischenablage kann von anderen Programmen und Clipboard-Managern mitgelesen werden.",
                mcpCopied = "Kopiert",
                mcpScriptReplacedNotice = "Ein MCP-Client hat das Skript ersetzt. Nichts wurde gespeichert.",
                mcpStatusBarIndicator = "● MCP :%d",
                mcpUndo = "Rückgängig",
                mcpNoticeWorkspaceWritten = "Ein MCP-Client hat das Dokument %s geändert und gespeichert.",
                mcpNoticeWorkspaceCreated = "Ein MCP-Client hat das Dokument %s angelegt.",
                mcpNoticeWorkspaceDeleted = "Ein MCP-Client hat das Dokument %s gelöscht.",
                workspaceDiskConflictMessage = "Die Datei wurde außerhalb von kUML geändert. Ungespeicherte Änderungen bleiben erhalten.",
                workspaceDiskConflictReload = "Von Platte neu laden (verwirft)",
                workspaceDiskConflictKeep = "Meine Version behalten",
                mcpSecurityNotice = "Clients mit diesem Token können kUML-Skripte (Kotlin-Code) auf diesem Rechner ausführen.",
                splitDividerDescription = "Trennlinie zwischen Editor und Vorschau, ziehen zum Anpassen der Breite",
            )

        val EN =
            Strings(
                menuFile = "File",
                menuFileNew = "New",
                menuFileOpen = "Open…",
                menuFileSave = "Save",
                menuFileSaveAs = "Save As…",
                menuFileRecent = "Open Recent",
                menuFileRecentEmpty = "(No recent files)",
                menuFileRecentClear = "Clear Recent",
                menuFileQuit = "Quit",
                menuEdit = "Edit",
                menuEditUndo = "Undo",
                menuEditRedo = "Redo",
                menuEditFind = "Find…",
                menuView = "View",
                menuViewTheme = "Theme",
                menuViewLanguage = "Language",
                menuHelp = "Help",
                menuHelpDocs = "Documentation…",
                menuHelpAbout = "About kUML…",
                statusRendering = "Rendering…",
                statusReady = "Ready",
                statusNoDiagram = "No diagram",
                dialogOpenTitle = "Open kUML Script",
                dialogSaveTitle = "Save kUML Script",
                dialogUnsavedTitle = "Unsaved Changes",
                dialogUnsavedMessage = "The document has unsaved changes. Do you want to save before closing?",
                dialogUnsavedSave = "Save",
                dialogUnsavedDiscard = "Discard",
                dialogUnsavedCancel = "Cancel",
                dialogFileNotFound = "File not found",
                dialogIoError = "Error reading/writing file",
                dialogClose = "Close",
                menuFileExportSvg = "Export SVG…",
                menuFileExportPng = "Export PNG…",
                menuFileExportWorkspace = "Export Workspace",
                menuFileExportWorkspacePdf = "As PDF…",
                pdfExportTitle = "Export workspace as PDF",
                pdfPresetHandbook = "Handbook (one book)",
                pdfPresetPerDocument = "One PDF per document",
                pdfPresetDiagrams = "Diagram folio",
                pdfAdvanced = "Advanced",
                pdfScopeAll = "All documents",
                pdfScopeFolder = "Folder only",
                pdfScopeFolderHint = "Folder relative to the workspace, e.g. articles",
                pdfPage = "Paper format",
                pdfOrientation = "Orientation",
                pdfOrientationAuto = "Automatic",
                pdfOrientationPortrait = "Portrait",
                pdfOrientationLandscape = "Landscape",
                pdfCover = "Cover page",
                pdfToc = "Table of contents",
                pdfHeaderFooter = "Header and footer",
                pdfDraft = "DRAFT watermark",
                pdfAuthor = "Author",
                pdfVersion = "Version",
                pdfDate = "Date (YYYY-MM-DD)",
                pdfSplit = "One file per diagram",
                pdfDisabledTocForDiagrams = "Not available: the diagram folio has no table of contents.",
                pdfDisabledCoverForDiagrams = "Not available: the diagram folio has no cover page.",
                pdfDisabledSplitNotDiagrams = "Only available for the diagram folio.",
                pdfUntrustedReason = "This workspace is not trusted. The export runs the diagram scripts; please trust it first.",
                pdfScaleWarning = "%1\$d diagram(s) are illegible: %2\$s",
                pdfExportAnyway = "Export anyway",
                pdfProgress = "%1\$d of %2\$d documents",
                pdfExportDone = "PDF written: %1\$s",
                pdfExportFailed = "Export failed: %1\$s",
                pdfOverwriteConfirm = "The file already exists. Overwrite?",
                pdfOverwriteDirConfirm = "%1\$d file(s) in the target folder already exist (%2\$s). Overwrite?",
                pdfDiagramFailures = "%1\$d diagram(s) could not be rendered and are missing from the PDF: %2\$s",
                pdfBusy = "Another diagram is being rendered. Please wait a moment.",
                pdfExportButton = "Check and export",
                pdfSaveButton = "Save…",
                pdfCancel = "Cancel",
                pdfClose = "Close",
                pdfEngineeringReason = "PDF export applies to knowledge workspaces, not engineering workspaces.",
                dialogExportTitle = "Export Diagram",
                menuAi = "AI",
                aiPanelTitle = "AI Assistant",
                aiSend = "Send",
                aiStop = "Stop",
                aiNewSession = "New session",
                aiTokenLabel = "Tokens",
                aiCostLabel = "Cost",
                aiNoApiKey = "API key missing",
                aiPrivacyBlocked = "Privacy mode: cloud blocked",
                menuTools = "Tools",
                menuToolsPluginManager = "Plugin Manager…",
                pluginManagerTitle = "Plugin Manager",
                menuFileOpenWorkspace = "Open Workspace…",
                menuFileCloseWorkspace = "Close Workspace",
                dialogOpenWorkspaceTitle = "Open OKF Workspace",
                workspaceTrustTitle = "Trust this workspace?",
                workspaceTrustMessage =
                    "This workspace contains kUML scripts that get executed when opening " +
                        "diagrams. Only open it if you trust the source.\n\nPath: %s",
                workspaceTrustAccept = "Trust",
                workspaceTrustDecline = "Don't Trust",
                workspaceUnknownTitle = "Unknown workspace mode",
                workspaceUnknownMessage =
                    "Neither a Knowledge nor an Engineering workspace could be detected. " +
                        "How should the directory be opened?",
                workspaceOpenAsKnowledge = "Open as Knowledge Workspace",
                workspaceOpenAsEngineering = "Open as Engineering Workspace",
                workspaceOpenCancel = "Cancel",
                previewProseEmpty = "No diagram in this document",
                previewNotTrusted = "Workspace not trusted — rendering disabled",
                previewFit = "Fit",
                previewZoomIn = "Zoom in",
                previewZoomOut = "Zoom out",
                workspaceBadgeDiagram = "Contains a diagram (%s)",
                workspaceBadgeProse = "Prose or collection, no diagram",
                workspaceBadgeUnknown = "Unknown document type",
                workspaceBadgeUnknownNamed = "Unknown document type “%s”",
                workspaceBacklinksLabel = "Linked from:",
                pluginManagerHeadline = "Loaded Extensions",
                pluginManagerTabThemes = "Themes",
                pluginManagerTabTransformers = "Transformers",
                pluginManagerTabReverseEngines = "Reverse-Engines",
                pluginManagerTabRegistry = "Registry",
                pluginManagerNoThemes = "No themes loaded",
                pluginManagerNoTransformers = "No transformers loaded",
                pluginManagerNoReverseEngines = "No reverse engines loaded",
                pluginManagerRegistryUnreachable = "Registry unreachable",
                pluginManagerRegistryEmpty = "No plugins in the registry",
                pluginManagerShowLess = "Show less",
                pluginManagerShowAllReviews = "Show all reviews (%d)",
                pluginManagerScreenshotTitle = "Screenshot",
                aiInputPlaceholder = "Describe your model…",
                menuAiProviderSettings = "AI Providers…",
                aiProviderSettingsHeadline = "AI Providers",
                aiManageProviders = "Providers…",
                aiPrivacyModeLabel = "Privacy mode",
                aiPrivacyModeHint =
                    "While privacy mode is on, no model content leaves your machine — only local " +
                        "providers such as Ollama can be selected.",
                aiPrivacyConfirmTitle = "Turn off privacy mode?",
                aiPrivacyConfirmBody =
                    "From the next request on, prompts, diagram source, and file contents will be " +
                        "sent to the selected cloud provider. Continue?",
                aiPrivacyConfirmAccept = "Disable and continue",
                aiPrivacyConfirmCancel = "Keep it on",
                aiPrivacyBadge = "Private",
                aiProviderLocal = "Local",
                aiProviderCloud = "Cloud",
                aiProviderNoModels = "No model can currently be resolved for this provider.",
                aiProviderNeedsKey = "Enter an API key to enable this provider.",
                aiProviderBlockedByPrivacy = "Blocked while privacy mode is on.",
                aiProviderNeedsModel = "Enter a model first to enable this provider.",
                aiKeySave = "Save",
                aiKeyChange = "Change",
                aiKeyDelete = "Delete",
                aiKeyPlaceholder = "API key",
                aiVaultPlainWarning = "No OS keystore available — keys are stored unencrypted.",
                aiDefaultProvider = "Default",
                aiDefaultModel = "Model",
                aiOllamaModelsLoading = "Loading models…",
                aiOllamaModelsUnavailable = "Ollama unavailable: %s",
                aiOllamaPullHint = "Check that Ollama is running at http://localhost:11434, and pull a model with \"ollama pull <model>\".",
                viewModeSource = "Source",
                viewModeSplit = "Split",
                viewModeDiagram = "Diagram",
                menuViewMode = "View Mode",
                aiInputHint = "Enter to send · Shift+Enter for a new line",
                aiVaultLegacyKeychainNotice =
                    "A shared keychain entry from an earlier version is still present; which provider it " +
                        "belongs to can no longer be determined. kUML no longer uses it — please re-enter " +
                        "the affected API keys here.",
                aiVaultLegacyKeychainDismiss = "Got it",
                menuViewWatermark = "“Powered by kUML” watermark",
                findPlaceholder = "Find…",
                findNext = "Next match",
                findPrevious = "Previous match",
                findClose = "Close",
                findMatchCase = "Match case",
                findNoMatch = "No match",
                menuToolsSimulate = "Simulate",
                menuToolsSimulateStop = "Stop simulation",
                simUnsupportedDiagram = "Simulation is only available for UML state machines and SysML 2 STM",
                simStep = "Step",
                simAutoAdvance = "Auto-advance",
                simPause = "Pause",
                simReset = "Reset",
                simClose = "Close simulation",
                simMoreEvents = "More…",
                simEventNotEnabled = "Not possible in the current state",
                simStaleModel = "Script changed — the simulation shows the previous version",
                simScrubbing = "Step %1\$d of %2\$d — left the live end",
                simDiscardedSteps = "%d steps discarded",
                simStayed = "No transition: %s",
                simGuardFailed = "Guard of %1\$s not satisfied: %2\$s",
                simGuardTimeout = "Guard of %1\$s aborted (sandbox): %2\$s",
                simTerminated = "State machine terminated",
                simError = "Simulation error: %s",
                simStartFailed = "Could not start simulation: %s",
                simAutoStopped = "Auto-advance stopped: %s",
                simTraceTitle = "Trace",
                previewView =
                    PreviewViewStrings(
                        actualSize = "Actual size (1:1)",
                        center = "Center",
                        fitWithShortcuts = "Fit (%1\$s0 or %2\$s)",
                        homeKey = "Home",
                        ctrlKey = "Ctrl+",
                        uiViews =
                            UiViewStrings(
                                menu = "UI view",
                                next = "Next view",
                                previous = "Previous view",
                                focusList = "Focus view list",
                                keep = "Keep this view",
                                listLabel = "Views",
                                heading = "Views · %1\$d of %2\$d",
                                variantLabel = "Variant: %1\$s (%2\$s)",
                                dialogLabel = "Dialog: %1\$s (%2\$s)",
                                variantShort = "Variant: %1\$s",
                                dialogShort = "Dialog: %1\$s",
                                updating = "Updating preview: %1\$s.",
                                pendingError = "%1\$s will be shown once the script error is fixed. Shown and exported: %2\$s.",
                                fallback = "The selected view is no longer in the model. Showing %1\$s.",
                                truncated =
                                    "Showing the first 500 of %1\$d views. Further screens and variants: " +
                                        "\"kuml render --screen\" (with \"--variant\"). " +
                                        "Dialogs beyond the limit are only visible after splitting the model.",
                                duplicateFileName =
                                    "Two variants share a file name. \"kuml render\" refuses to write all images " +
                                        "until one is renamed.",
                                warningsCount = "%1\$d warnings",
                                oneWarning = "1 warning",
                                moreWarnings = "and %1\$d more",
                            ),
                    ),
                about =
                    AboutStrings(
                        menu =
                            MenuExtraStrings(
                                helpReportIssue = "Report an Issue…",
                                captionLanguage = "Interface Language",
                                captionWorkspaceExport = "Export Format",
                                captionRecentFiles = "Recently Opened Files",
                            ),
                        title = "About kUML Desktop",
                        body = "The native desktop app for the kUML modelling language.",
                        version = "Version",
                        productName = "kUML Desktop",
                        copyright = "© 2025–2026 Irakli Betchvaia",
                        buildDate = "Build date",
                        java = "Java",
                        unknown = "unknown",
                        copyInfo = "Copy version info",
                        copied = "Copied",
                        openLicenses = "Open-source licenses",
                        linkWebsiteA11y = "Open the kUML website in the browser",
                        linkLicenseA11y = "Open the Apache 2.0 license text in the browser",
                        browserFailed = "The browser could not be opened.",
                        licensesTitle = "Open-source licenses",
                        licensesUnavailable = "The license text could not be loaded.",
                        mcpHint =
                            McpHintStrings(
                                appMustRun =
                                    "The MCP server only runs while kUML Desktop is open and the switch above is on. " +
                                        "Otherwise the client reports connection refused.",
                                portStable =
                                    "The port is kept across restarts as long as it is free. If it is taken, a new port " +
                                        "and a new token are assigned and you need to copy the command again.",
                                workspaceTrustRequestedByMcp =
                                    "An MCP client (AI agent) asked to open this workspace. Only trust it if you expected this.",
                                noticeWorkspaceOpened = "An MCP client opened the workspace \"%s\".",
                                activityRecentTitle = "Recent MCP calls",
                                activityNoCalls = "No calls yet",
                                activityBusy = "running",
                                activityFailed = "failed",
                            ),
                        pluginWarnings =
                            PluginWarningStrings(
                                localNotLoadable = "kUML will not load the installed file.",
                                localIncompatible = "The installed plugin is not compatible with this kUML.",
                                signatureNotVerified = "Installed without a verified signature (--allow-unsigned).",
                                signatureCheckSkipped = "Installed with the signature check skipped.",
                                signatureNotChecked = "Adopted into the install record; no signature was checked.",
                                duplicateId = "The registry lists this plugin ID more than once; the first readable entry is used.",
                                entryPartlyUnreadable = "Some releases of this registry entry could not be read.",
                                noSigningKey = "The registry lists no signing key for this plugin.",
                                noUsableKey = "The registry lists no signing key that is usable today.",
                                noCompatibleRelease = "No listed release can be installed on this kUML.",
                                versionNotListed = "The installed version is not listed in the registry.",
                                versionAmbiguous = "The registry lists the installed version more than once.",
                                hashDiffers = "The installed file differs from the registry release of the same version.",
                                keyRevokedNote = "One or more signing keys are revoked; another key is usable.",
                                noRelease = "The registry lists no installable release.",
                                warningLine = "⚠ Warning: %s",
                                noteLine = "Note: %s",
                                detail = "Details: %s",
                                disclaimer =
                                    "Warnings come from registry data and are not a safety review. Plugins run with your full " +
                                        "user rights.",
                                skipped = "Unreadable registry entries or releases: %d",
                                rangeNotChecked = "Not checked: kUML version range of the plugins (this kUML has no readable version).",
                                unavailableNote = "Whether anything speaks against a plugin is therefore unknown.",
                                keyActive = "active",
                                keyNotYetValid = "not yet valid",
                                keyExpired = "expired",
                                keyRevoked = "revoked",
                                keyUnreadableDate = "unreadable date",
                            ),
                    ),
                workspaceLayout =
                    WorkspaceLayoutStrings(
                        navDividerDescription = "Divider between file tree and editor",
                        editorDividerDescription = "Divider between editor and diagram preview",
                    ),
                pdfExport =
                    PdfExportStrings(
                        pdfPageStrategy = "Page size",
                        pdfPageStrategyAuto = "Automatic (recommended)",
                        pdfPageStrategyFixed = "Fixed",
                        pdfTiling = "Split large diagrams across pages",
                        pdfPageStrategyHint =
                            "Automatic: large diagrams get a landscape page or A3 of their own; " +
                                "anything beyond that is split so that no diagram is scaled below %1\$d %%.",
                        pdfMinScale = "Minimum scale",
                        pdfLayoutSummary = "%1\$d set on A3, %2\$d split (%3\$d pages)",
                        pdfDisabledOrientationAuto = "With automatic page size, kUML picks the orientation per diagram.",
                        status =
                            PdfStatusStrings(
                                idleHint = "The layout is checked before saving.",
                                warnHeadScale = "%1\$d diagram(s) too small to read",
                                warnHeadFailures = "%1\$d diagram(s) failed to render",
                                useA3Landscape = "Use A3 landscape",
                                minScaleHint = "Tip: lower the minimum scale under Advanced.",
                                andMore = "… and %1\$d more",
                                overwriteButton = "Overwrite",
                            ),
                        previewExport =
                            PreviewExportStrings(
                                saveSvg = "Save as SVG",
                                savePng = "Save as PNG",
                                nothingToSave = "No diagram to save",
                                pdfThisDocument = "Export this document as PDF",
                                scopeDocument = "Current document (%s)",
                                noDocumentOpen = "No document open",
                                saveFailed = "The diagram could not be saved: %s",
                                unsavedHint = "Unsaved changes are not included in the PDF. Save the document first.",
                                aliasChangeTo = "Change to %s",
                                aliasNoLongerAlias = "The type is no longer an alias. Nothing was changed.",
                            ),
                        latexExport =
                            LatexExportStrings(
                                menuItem = "Export LaTeX (TikZ)…",
                                toolbarTooltip = "Save as LaTeX (TikZ)",
                                unsupportedDiagram =
                                    "LaTeX export supports UML, C4, SysML 2, BPMN and Blueprint diagrams " +
                                        "(not package or ER diagrams).",
                                needsScript = "LaTeX export needs a kUML script with a diagram; Markdown documents are not supported.",
                                dialogTitle = "Export LaTeX (TikZ)",
                                standaloneLabel = "Complete document",
                                standaloneHint = "A .tex file that compiles directly with pdflatex.",
                                snippetLabel = "Figure only",
                                snippetHint = "Just the tikzpicture environment, to include in your own document.",
                                multiDiagramHint = "The script contains %1\$d diagrams. Only the first one is exported: \"%2\$s\".",
                                cancel = "Cancel",
                                export = "Export…",
                                fileDescription = "LaTeX/TikZ (*.tex)",
                                rendering = "Generating LaTeX…",
                            ),
                        workspaceLatex =
                            WorkspaceLatexExportStrings(
                                menuItem = "As LaTeX (TikZ)…",
                                title = "Export workspace as LaTeX",
                                modeDetecting = "Detecting the workspace type…",
                                modeKnowledge = "Knowledge workspace: one document with chapters, figures and images",
                                modeEngineering = "Engineering folder: one TikZ figure per kUML script, plus main.tex",
                                targetLabel = "Output folder",
                                browse = "Choose…",
                                strictLabel = "Strict: write nothing if a diagram fails, is skipped or produces a warning",
                                themeLabel = "Diagram theme",
                                idleHint =
                                    "The export runs the diagram scripts of this workspace. " +
                                        "It writes main.tex, kuml-preamble.tex and the figures into the output folder.",
                                unsavedHint = "Unsaved changes are not exported. Save the document first.",
                                preparing = "Rendering the diagrams…",
                                writing = "Writing the files…",
                                exportButton = "Export",
                                cancel = "Cancel",
                                close = "Close",
                                targetIsRoot = "The output folder must not be the workspace folder itself.",
                                targetInvalid = "Enter an output folder (no control characters).",
                                overwriteHeadline = "%1\$d existing file(s) would be replaced, for example: %2\$s",
                                overwriteButton = "Replace",
                                keepExisting = "Keep existing",
                                strictBlockedHeadline = "Strict mode: nothing was written.",
                                nothingToExport = "No diagram could be exported. Nothing was written.",
                                doneHeadline = "Exported to %s",
                                failedHeadline = "Export failed: %s",
                                ioError = "I/O error: %s",
                                busy = "The renderer is busy. Try again in a moment.",
                                cancelled = "Cancelled. Nothing was written.",
                                showFolder = "Show folder",
                                copyReport = "Copy report",
                                openFolderFailed = "The folder could not be opened: %s",
                                moreLines = "… and %d more line(s). “Copy report” has all of them.",
                            ),
                    ),
                simulator =
                    SimulatorStrings(
                        simInspectorTitle = "Inspector",
                        simVariablesTitle = "Variables",
                        simInspectorToggle = "Show or hide the inspector",
                        simAdvance1s = "+1 s",
                        simAdvance10s = "+10 s",
                        simNextTimer = "Next timer",
                        simNextTimerIn = "Next timer (in %s)",
                        simNoTimerArmed = "No timer armed: the active state has no after or at transition",
                        simTimersTitle = "Timers",
                        simTimerRow = "%s (from %s): due in %s",
                        simActiveLeaves = "Active leaves",
                        simHistoryTitle = "History memory",
                        simProseTitle = "Free-text condition",
                        simProseQuestion = "Is this condition met?",
                        simYes = "Yes",
                        simNo = "No",
                        simGuardProse = "Free text, not evaluated",
                        simTimeLimit = "Simulation limit reached: %s",
                        menuToolsSimInspector = "Simulation inspector",
                        simSectionCollapsed = "collapsed",
                        simSectionExpanded = "expanded",
                        simSidePanelResize = "Resize the side panel",
                        simInheritedFrom = "inherited from %s",
                        simCompletionTrigger = "(completion)",
                        simNoGuard = "no guard",
                        simGuardTrue = "true",
                        simGuardFalse = "false",
                        simGuardError = "error: %s",
                        simEvaluating = "evaluating…",
                        simNoTransitionsHere = "No transitions from the current state",
                        simDraftPayloadFootnote = "Evaluated with the draft payload",
                        simScrubbingFootnote = "Evaluated with the current guards",
                        simNotEnabledTitle = "Not enabled",
                        simWhyNoTransition = "No transition from %s",
                        simWhyGuardFalse = "All guards are false",
                        simWhyGuardError = "Guard could not be evaluated: %s",
                        simNotSet = "not set",
                        simEditGuard = "Edit guard",
                        simEditGuardReturnLive = "Return to live to edit",
                        simGuardEdited = "edited",
                        simRevertGuard = "Restore the original guard",
                        simOriginalGuard = "Original: %s",
                        simTemporaryBand = "Temporary, not saved to the script (%d)",
                        simProtectedConfirmTitle = "Edit protected transition?",
                        simProtectedConfirmBody = "Transition %s is protected. Confirm to change its guard in this simulation.",
                        simConfirm = "Confirm",
                        simCancel = "Cancel",
                        simGuardField = "Guard (OCL)",
                        simApply = "Apply",
                        simGuardTooLong = "Guard limited to %d characters",
                        simVarSet = "Set",
                        simVarUnset = "Unset",
                        simVarAdd = "+ Add variable",
                        simVarName = "Name",
                        simVarValue = "Value",
                        simVarTypeBool = "Boolean",
                        simVarTypeNumber = "Number",
                        simVarTypeText = "Text",
                        simVarReadOnly = "read-only in this version",
                        simViewingHistory = "Viewing history, fork to edit",
                        simVarNone = "No variables",
                        simVarReferenced = "Read by guards, not set",
                        simVarSwitchA11y = "Value of %s",
                        simVarErrEmpty = "Please enter a value",
                        simVarErrNotNumber = "Not a valid number",
                        simVarErrRange = "Number out of range",
                        simVarErrNotFinite = "Number is not finite",
                        simVarErrTooLong = "Text too long (max %d characters)",
                        simVarErrName = "Invalid name (letters, digits, underscore; at most 64 characters)",
                        simVarErrTooMany = "Too many variables (max %d)",
                        simVarErrExists = "Name already in use",
                        simVarErrReadOnly = "This type is read-only",
                        simPayloadLabel = "Payload (JSON)",
                        simPayloadErrTooLarge = "Payload too large (max %d bytes)",
                        simPayloadErrTooDeep = "Payload nested too deeply (max %d levels)",
                        simPayloadErrSyntax = "Invalid JSON",
                        simPayloadErrNotObject = "Payload must be a JSON object",
                        simPayloadErrReserved = "Key '%s' is reserved",
                        simPayloadAtPosition = " at position %d",
                        simInvalidPayload = "Invalid payload, nothing sent: %s",
                        simPreviewFallbackHint = "Highlighting unavailable – showing the diagram without state markers",
                        simPreviewUnavailable = "Simulation ended: the diagram could not be displayed",
                        aiDialog =
                            run {
                                val rejectAll = "Reject all"
                                AiDialogStrings(
                                    acceptAll = "Accept all",
                                    rejectAll = rejectAll,
                                    accept = "Accept",
                                    reject = "Reject",
                                    inspect = "Inspect",
                                    patchFooterWarning = "Note: “$rejectAll” also rolls back patches that were already accepted.",
                                )
                            },
                    ),
                docEditRead = "Read",
                docEditEdit = "Edit",
                docEditType = "Type",
                docEditTitle = "Title",
                docEditCustomType = "Custom type…",
                docEditDirty = "Unsaved changes",
                docSaveIoError = "Save failed: %s",
                docSaveOutsideRoot = "Save refused: target is outside the workspace root.",
                docSaveRejectedSymlink = "Save refused: target is a symbolic link.",
                docSaveRejectedNotRegularFile = "Save refused: target is not a regular file.",
                docSaveRejectedUnknownDocument = "Save refused: file is not known to the workspace.",
                docSaveRejectedIoError = "Save refused: a filesystem error occurred while checking the target.",
                menuFileNewWorkspace = "New Workspace…",
                newWorkspaceTitle = "New Workspace",
                newWorkspaceNameLabel = "Name",
                newWorkspaceNameHint = "Required",
                newWorkspaceNameEmpty = "Please enter a name.",
                newWorkspaceModeLabel = "Mode",
                newWorkspaceModeKnowledge = "Knowledge",
                newWorkspaceModeKnowledgeHint = "Prose and diagrams in Markdown — articles, models, glossary.",
                newWorkspaceModeEngineering = "Engineering",
                newWorkspaceModeEngineeringHint = "Bare .kuml.kts scripts, no prose.",
                newWorkspaceTargetLabel = "Target directory",
                newWorkspaceBrowse = "Browse…",
                newWorkspaceChooseParentTitle = "Choose parent directory",
                newWorkspaceTargetNotEmpty = "Target directory already exists and is not empty.",
                newWorkspaceCreate = "Create",
                newWorkspaceCancel = "Cancel",
                newWorkspaceFailed = "Failed to create workspace: %s",
                menuToolsMcpServer = "MCP server…",
                mcpDialogTitle = "MCP server",
                mcpEnabled = "Enable MCP server",
                mcpStatusOff = "Off",
                mcpStatusRunning = "Running on 127.0.0.1:%d",
                mcpStatusError = "Error: %s",
                mcpPortLabel = "Port",
                mcpPortChanged = "The previous port was in use. Port and token were reassigned — please copy the command again.",
                mcpTokenLabel = "Token",
                mcpCopyToken = "Copy token",
                mcpRegenerateToken = "Regenerate token",
                mcpRegenerateWarning = "The current token becomes invalid; connected clients must be set up again.",
                mcpCopyCommand = "Copy command",
                mcpCommandWarning =
                    "The command contains the token in plain text. Do not share it; other " +
                        "programs and clipboard managers can read the clipboard.",
                mcpCopied = "Copied",
                mcpScriptReplacedNotice = "An MCP client replaced the script. Nothing was saved.",
                mcpStatusBarIndicator = "● MCP :%d",
                mcpUndo = "Undo",
                mcpNoticeWorkspaceWritten = "An MCP client changed and saved the document %s.",
                mcpNoticeWorkspaceCreated = "An MCP client created the document %s.",
                mcpNoticeWorkspaceDeleted = "An MCP client deleted the document %s.",
                workspaceDiskConflictMessage = "The file was changed outside kUML. Your unsaved changes are kept.",
                workspaceDiskConflictReload = "Reload from disk (discards mine)",
                workspaceDiskConflictKeep = "Keep my version",
                mcpSecurityNotice = "Clients holding this token can run kUML scripts (Kotlin code) on this computer.",
                splitDividerDescription = "Divider between editor and preview, drag to resize",
            )

        fun forLanguage(lang: String): Strings = if (lang == "de") DE else EN
    }
}

/** Simulator inspector, variables and payload texts (see [Strings.simulator]). */
data class SimulatorStrings(
    val simInspectorTitle: String,
    val simVariablesTitle: String,
    val simInspectorToggle: String,
    val simAdvance1s: String,
    val simAdvance10s: String,
    val simNextTimer: String,
    val simNextTimerIn: String,
    val simNoTimerArmed: String,
    val simTimersTitle: String,
    val simTimerRow: String,
    val simActiveLeaves: String,
    val simHistoryTitle: String,
    val simProseTitle: String,
    val simProseQuestion: String,
    val simYes: String,
    val simNo: String,
    val simGuardProse: String,
    val simTimeLimit: String,
    val menuToolsSimInspector: String,
    val simSectionCollapsed: String,
    val simSectionExpanded: String,
    val simSidePanelResize: String,
    val simInheritedFrom: String,
    val simCompletionTrigger: String,
    val simNoGuard: String,
    val simGuardTrue: String,
    val simGuardFalse: String,
    val simGuardError: String,
    val simEvaluating: String,
    val simNoTransitionsHere: String,
    val simDraftPayloadFootnote: String,
    val simScrubbingFootnote: String,
    val simNotEnabledTitle: String,
    val simWhyNoTransition: String,
    val simWhyGuardFalse: String,
    val simWhyGuardError: String,
    val simNotSet: String,
    val simEditGuard: String,
    val simEditGuardReturnLive: String,
    val simGuardEdited: String,
    val simRevertGuard: String,
    val simOriginalGuard: String,
    val simTemporaryBand: String,
    val simProtectedConfirmTitle: String,
    val simProtectedConfirmBody: String,
    val simConfirm: String,
    val simCancel: String,
    val simGuardField: String,
    val simApply: String,
    val simGuardTooLong: String,
    val simVarSet: String,
    val simVarUnset: String,
    val simVarAdd: String,
    val simVarName: String,
    val simVarValue: String,
    val simVarTypeBool: String,
    val simVarTypeNumber: String,
    val simVarTypeText: String,
    val simVarReadOnly: String,
    val simViewingHistory: String,
    val simVarNone: String,
    val simVarReferenced: String,
    val simVarSwitchA11y: String,
    val simVarErrEmpty: String,
    val simVarErrNotNumber: String,
    val simVarErrRange: String,
    val simVarErrNotFinite: String,
    val simVarErrTooLong: String,
    val simVarErrName: String,
    val simVarErrTooMany: String,
    val simVarErrExists: String,
    val simVarErrReadOnly: String,
    val simPayloadLabel: String,
    val simPayloadErrTooLarge: String,
    val simPayloadErrTooDeep: String,
    val simPayloadErrSyntax: String,
    val simPayloadErrNotObject: String,
    val simPayloadErrReserved: String,
    val simPayloadAtPosition: String,
    val simInvalidPayload: String,
    val simPreviewFallbackHint: String,
    val simPreviewUnavailable: String,
    // Nested here, not in Strings: Strings itself is at the JVM constructor limit of 255 parameters.
    val aiDialog: AiDialogStrings,
)

/** Texts of the AI patch preview dialog and the tool-call card (see [Strings.aiDialog]; stored in [SimulatorStrings]). */
data class AiDialogStrings(
    val acceptAll: String,
    val rejectAll: String,
    val accept: String,
    val reject: String,
    val inspect: String,
    val patchFooterWarning: String,
)

/** Page-layout texts of the PDF export dialog (see [Strings.pdfExport]). */
data class PdfExportStrings(
    val pdfPageStrategy: String,
    val pdfPageStrategyAuto: String,
    val pdfPageStrategyFixed: String,
    val pdfTiling: String,
    val pdfPageStrategyHint: String,
    val pdfMinScale: String,
    val pdfLayoutSummary: String,
    val pdfDisabledOrientationAuto: String,
    val status: PdfStatusStrings,
    val previewExport: PreviewExportStrings,
    val latexExport: LatexExportStrings,
    val workspaceLatex: WorkspaceLatexExportStrings,
)

/** Texts of the LaTeX (TikZ) export: menu item, toolbar button, the mode dialog (see [Strings.latexExport]). */
data class LatexExportStrings(
    val menuItem: String,
    val toolbarTooltip: String,
    // Why the export is unavailable, one text per cause.
    val unsupportedDiagram: String,
    val needsScript: String,
    val dialogTitle: String,
    val standaloneLabel: String,
    val standaloneHint: String,
    val snippetLabel: String,
    val snippetHint: String,
    // Format with (diagram count: %1$d, first diagram name: %2$s).
    val multiDiagramHint: String,
    val cancel: String,
    val export: String,
    val fileDescription: String,
    val rendering: String,
)

/** Texts of the workspace LaTeX export dialog (see [Strings.workspaceLatexExport]); formats are noted per field. */
data class WorkspaceLatexExportStrings(
    val menuItem: String,
    val title: String,
    val modeDetecting: String,
    val modeKnowledge: String,
    val modeEngineering: String,
    val targetLabel: String,
    val browse: String,
    val strictLabel: String,
    val themeLabel: String,
    val idleHint: String,
    val unsavedHint: String,
    val preparing: String,
    val writing: String,
    val exportButton: String,
    val cancel: String,
    val close: String,
    val targetIsRoot: String,
    val targetInvalid: String,
    // Format with (count: %1$d, first file names: %2$s).
    val overwriteHeadline: String,
    val overwriteButton: String,
    val keepExisting: String,
    val strictBlockedHeadline: String,
    val nothingToExport: String,
    // Format with the output folder: exactly one %s.
    val doneHeadline: String,
    // Format with the reason: exactly one %s.
    val failedHeadline: String,
    // Format with the exception class name: exactly one %s.
    val ioError: String,
    val busy: String,
    val cancelled: String,
    val showFolder: String,
    val copyReport: String,
    // Format with the reason: exactly one %s.
    val openFolderFailed: String,
    // Format with the number of hidden lines: exactly one %d.
    val moreLines: String,
)

/** Texts of the preview's "Save as SVG / PNG" buttons and the per-document PDF export (see [Strings.previewExport]). */
data class PreviewExportStrings(
    val saveSvg: String,
    val savePng: String,
    val nothingToSave: String,
    val pdfThisDocument: String,
    // Format with the document path: exactly one %s.
    val scopeDocument: String,
    val noDocumentOpen: String,
    // Format with the failure reason: exactly one %s.
    val saveFailed: String,
    val unsavedHint: String,
    // Format with the canonical type id: exactly one %s.
    val aliasChangeTo: String,
    val aliasNoLongerAlias: String,
)

/** Texts of the fixed status area in the PDF export dialog (see [Strings.pdfStatus]). */
data class PdfStatusStrings(
    val idleHint: String,
    val warnHeadScale: String,
    val warnHeadFailures: String,
    val useA3Landscape: String,
    val minScaleHint: String,
    val andMore: String,
    val overwriteButton: String,
)

/** Texts of the Knowledge Workspace column dividers (see [Strings.workspaceLayout]). */
data class WorkspaceLayoutStrings(
    val navDividerDescription: String,
    val editorDividerDescription: String,
)

/** Menu entries added so that no menu has fewer than three entries (macOS does not open shorter ones). */
data class MenuExtraStrings(
    val helpReportIssue: String,
    val captionLanguage: String,
    val captionWorkspaceExport: String,
    val captionRecentFiles: String,
)

/** Texts of the preview toolbar's 1:1, center and fit buttons (see [Strings.previewView]). */
data class PreviewViewStrings(
    val actualSize: String,
    val center: String,
    // Format with (modifier, home key): "%1$s0" is the modifier followed by the digit 0.
    val fitWithShortcuts: String,
    val homeKey: String,
    // Modifier label on non-macOS platforms, including the trailing "+".
    val ctrlKey: String,
    // View list of a UI wireframe model; here because Strings is at the JVM limit.
    val uiViews: UiViewStrings,
)

/** Texts of the view list of a UI wireframe model and of its menu. */
data class UiViewStrings(
    val menu: String,
    val next: String,
    val previous: String,
    val focusList: String,
    val keep: String,
    val listLabel: String,
    // "%1$d of %2$d"
    val heading: String,
    // "%1$s" = view title, "%2$s" = screen title
    val variantLabel: String,
    val dialogLabel: String,
    val variantShort: String,
    val dialogShort: String,
    val updating: String,
    // "%1$s" = wanted view, "%2$s" = shown view
    val pendingError: String,
    val fallback: String,
    // "%1$d" = total number of views
    val truncated: String,
    val duplicateFileName: String,
    val warningsCount: String,
    val oneWarning: String,
    val moreWarnings: String,
)

/** Persistent hint in the MCP server dialog (see [Strings.mcpHint]); separate class (JVM 255-parameter limit). */
data class McpHintStrings(
    val appMustRun: String,
    val portStable: String,
    // Workspace opening requested by an MCP client (kuml_desktop_workspace_open); here because Strings is at the JVM limit.
    val workspaceTrustRequestedByMcp: String,
    val noticeWorkspaceOpened: String,
    // Status-bar activity tooltip; here because Strings is at the JVM limit.
    val activityRecentTitle: String,
    val activityNoCalls: String,
    val activityBusy: String,
    val activityFailed: String,
)

/** Texts of the plugin warnings in the Plugin Manager (see [Strings.pluginWarnings]). */
data class PluginWarningStrings(
    val localNotLoadable: String,
    val localIncompatible: String,
    val signatureNotVerified: String,
    val signatureCheckSkipped: String,
    val signatureNotChecked: String,
    val duplicateId: String,
    val entryPartlyUnreadable: String,
    val noSigningKey: String,
    val noUsableKey: String,
    val noCompatibleRelease: String,
    val versionNotListed: String,
    val versionAmbiguous: String,
    val hashDiffers: String,
    val keyRevokedNote: String,
    val noRelease: String,
    // Formats with the sentence above.
    val warningLine: String,
    val noteLine: String,
    // Format with the English detail.
    val detail: String,
    val disclaimer: String,
    // Format with the number of unreadable entries and releases.
    val skipped: String,
    val rangeNotChecked: String,
    val unavailableNote: String,
    val keyActive: String,
    val keyNotYetValid: String,
    val keyExpired: String,
    val keyRevoked: String,
    val keyUnreadableDate: String,
)

/** Texts of the About dialog and its license view (see [Strings.about]). */
data class AboutStrings(
    // Nested here because [Strings] has no constructor parameters left.
    val menu: MenuExtraStrings,
    val title: String,
    val body: String,
    val version: String,
    val productName: String,
    val copyright: String,
    val buildDate: String,
    val java: String,
    val unknown: String,
    val copyInfo: String,
    val copied: String,
    val openLicenses: String,
    val linkWebsiteA11y: String,
    val linkLicenseA11y: String,
    val browserFailed: String,
    val licensesTitle: String,
    val licensesUnavailable: String,
    // MCP server dialog hint; nested here because Strings is at the JVM 255-parameter constructor limit.
    val mcpHint: McpHintStrings,
    // Plugin Manager warnings; nested here for the same reason.
    val pluginWarnings: PluginWarningStrings,
)
