package dev.kuml.desktop.i18n

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotBeBlank

class StringsTest :
    FunSpec({

        // --- forLanguage dispatch ---
        test("forLanguage(en) returns EN") { Strings.forLanguage("en") shouldBe Strings.EN }
        test("forLanguage(de) returns DE") { Strings.forLanguage("de") shouldBe Strings.DE }
        test("forLanguage(unknown) defaults to EN") { Strings.forLanguage("fr") shouldBe Strings.EN }
        test("forLanguage(empty) defaults to EN") { Strings.forLanguage("") shouldBe Strings.EN }

        // --- EN content ---
        test("EN menuFile is 'File'") { Strings.EN.menuFile shouldBe "File" }
        test("EN menuHelp is 'Help'") { Strings.EN.menuHelp shouldBe "Help" }
        test("EN statusReady is 'Ready'") { Strings.EN.statusReady shouldBe "Ready" }
        test("EN statusNoDiagram is 'No diagram'") { Strings.EN.statusNoDiagram shouldBe "No diagram" }

        // --- DE content ---
        test("DE menuFile is 'Datei'") { Strings.DE.menuFile shouldBe "Datei" }
        test("DE menuHelp is 'Hilfe'") { Strings.DE.menuHelp shouldBe "Hilfe" }
        test("DE statusReady is 'Bereit'") { Strings.DE.statusReady shouldBe "Bereit" }
        test("DE statusNoDiagram is 'Kein Diagramm'") { Strings.DE.statusNoDiagram shouldBe "Kein Diagramm" }

        // --- EN ≠ DE ---
        test("EN and DE differ on menuFile") { Strings.EN.menuFile shouldNotBe Strings.DE.menuFile }
        test("EN and DE differ on menuEdit") { Strings.EN.menuEdit shouldNotBe Strings.DE.menuEdit }
        test("EN and DE differ on statusReady") { Strings.EN.statusReady shouldNotBe Strings.DE.statusReady }
        test("EN and DE differ on statusNoDiagram") { Strings.EN.statusNoDiagram shouldNotBe Strings.DE.statusNoDiagram }

        // --- V3.0.12 new keys (both languages non-empty) ---
        test("EN menuFileRecent is non-empty") { Strings.EN.menuFileRecent.isNotEmpty() shouldBe true }
        test("DE menuFileRecent is non-empty") { Strings.DE.menuFileRecent.isNotEmpty() shouldBe true }
        test("EN menuFileRecentEmpty is non-empty") { Strings.EN.menuFileRecentEmpty.isNotEmpty() shouldBe true }
        test("DE menuFileRecentEmpty is non-empty") { Strings.DE.menuFileRecentEmpty.isNotEmpty() shouldBe true }
        test("EN dialogUnsavedTitle is non-empty") { Strings.EN.dialogUnsavedTitle.isNotEmpty() shouldBe true }
        test("DE dialogUnsavedTitle is non-empty") { Strings.DE.dialogUnsavedTitle.isNotEmpty() shouldBe true }
        test("EN aboutTitle is non-empty") {
            Strings.EN.about.title
                .isNotEmpty() shouldBe true
        }
        test("DE aboutTitle is non-empty") {
            Strings.DE.about.title
                .isNotEmpty() shouldBe true
        }

        // --- V3.6.4 — Knowledge Workspace viewer keys (both languages non-empty, EN ≠ DE) ---
        test("EN menuFileOpenWorkspace is non-empty") { Strings.EN.menuFileOpenWorkspace.isNotEmpty() shouldBe true }
        test("DE menuFileOpenWorkspace is non-empty") { Strings.DE.menuFileOpenWorkspace.isNotEmpty() shouldBe true }
        test("EN and DE differ on menuFileOpenWorkspace") { Strings.EN.menuFileOpenWorkspace shouldNotBe Strings.DE.menuFileOpenWorkspace }

        test("EN workspaceTrustTitle is non-empty") { Strings.EN.workspaceTrustTitle.isNotEmpty() shouldBe true }
        test("DE workspaceTrustTitle is non-empty") { Strings.DE.workspaceTrustTitle.isNotEmpty() shouldBe true }
        test("EN and DE differ on workspaceTrustTitle") { Strings.EN.workspaceTrustTitle shouldNotBe Strings.DE.workspaceTrustTitle }

        test("EN workspaceTrustMessage contains a %s placeholder for the root path") {
            Strings.EN.workspaceTrustMessage shouldContain "%s"
        }
        test("DE workspaceTrustMessage contains a %s placeholder for the root path") {
            Strings.DE.workspaceTrustMessage shouldContain "%s"
        }

        test("EN previewNotTrusted is non-empty") { Strings.EN.previewNotTrusted.isNotEmpty() shouldBe true }
        test("DE previewNotTrusted is non-empty") { Strings.DE.previewNotTrusted.isNotEmpty() shouldBe true }

        test("EN workspaceUnknownMessage is non-empty") { Strings.EN.workspaceUnknownMessage.isNotEmpty() shouldBe true }
        test("DE workspaceUnknownMessage is non-empty") { Strings.DE.workspaceUnknownMessage.isNotEmpty() shouldBe true }

        // --- Workspace tree type-badge tooltips (retroactive UI/UX-team review) ---
        test("EN workspaceBadgeDiagram is non-empty") { Strings.EN.workspaceBadgeDiagram.isNotEmpty() shouldBe true }
        test("DE workspaceBadgeDiagram is non-empty") { Strings.DE.workspaceBadgeDiagram.isNotEmpty() shouldBe true }
        test("EN and DE differ on workspaceBadgeDiagram") { Strings.EN.workspaceBadgeDiagram shouldNotBe Strings.DE.workspaceBadgeDiagram }

        test("EN workspaceBadgeProse is non-empty") { Strings.EN.workspaceBadgeProse.isNotEmpty() shouldBe true }
        test("DE workspaceBadgeProse is non-empty") { Strings.DE.workspaceBadgeProse.isNotEmpty() shouldBe true }
        test("EN and DE differ on workspaceBadgeProse") { Strings.EN.workspaceBadgeProse shouldNotBe Strings.DE.workspaceBadgeProse }

        test("badge diagram and named-unknown tooltips take one %s placeholder") {
            listOf(Strings.EN, Strings.DE).forEach {
                it.workspaceBadgeDiagram.contains("%s") shouldBe true
                it.workspaceBadgeUnknownNamed.contains("%s") shouldBe true
            }
        }

        test("EN workspaceBadgeUnknown is non-empty") { Strings.EN.workspaceBadgeUnknown.isNotEmpty() shouldBe true }
        test("DE workspaceBadgeUnknown is non-empty") { Strings.DE.workspaceBadgeUnknown.isNotEmpty() shouldBe true }
        test("EN and DE differ on workspaceBadgeUnknown") { Strings.EN.workspaceBadgeUnknown shouldNotBe Strings.DE.workspaceBadgeUnknown }

        test("EN workspaceBacklinksLabel is non-empty") { Strings.EN.workspaceBacklinksLabel.isNotEmpty() shouldBe true }
        test("DE workspaceBacklinksLabel is non-empty") { Strings.DE.workspaceBacklinksLabel.isNotEmpty() shouldBe true }
        test("EN and DE differ on workspaceBacklinksLabel") {
            Strings.EN.workspaceBacklinksLabel shouldNotBe
                Strings.DE.workspaceBacklinksLabel
        }

        // --- Design-review pass: Export (P3), dialogClose (P6), Plugin Manager i18n (P5),
        //     AI input placeholder (P5) ---

        test("EN menuFileExportSvg is non-empty") { Strings.EN.menuFileExportSvg.isNotEmpty() shouldBe true }
        test("DE menuFileExportSvg is non-empty") { Strings.DE.menuFileExportSvg.isNotEmpty() shouldBe true }
        test("EN and DE differ on menuFileExportSvg") { Strings.EN.menuFileExportSvg shouldNotBe Strings.DE.menuFileExportSvg }

        test("EN menuFileExportPng is non-empty") { Strings.EN.menuFileExportPng.isNotEmpty() shouldBe true }
        test("DE menuFileExportPng is non-empty") { Strings.DE.menuFileExportPng.isNotEmpty() shouldBe true }

        test("EN dialogExportTitle is non-empty") { Strings.EN.dialogExportTitle.isNotEmpty() shouldBe true }
        test("DE dialogExportTitle is non-empty") { Strings.DE.dialogExportTitle.isNotEmpty() shouldBe true }

        test("EN dialogClose is non-empty") { Strings.EN.dialogClose.isNotEmpty() shouldBe true }
        test("DE dialogClose is non-empty") { Strings.DE.dialogClose.isNotEmpty() shouldBe true }
        test("EN and DE differ on dialogClose") { Strings.EN.dialogClose shouldNotBe Strings.DE.dialogClose }

        test("EN pluginManagerHeadline is non-empty") { Strings.EN.pluginManagerHeadline.isNotEmpty() shouldBe true }
        test("DE pluginManagerHeadline is non-empty") { Strings.DE.pluginManagerHeadline.isNotEmpty() shouldBe true }
        test("EN and DE differ on pluginManagerHeadline") {
            Strings.EN.pluginManagerHeadline shouldNotBe Strings.DE.pluginManagerHeadline
        }

        test("EN pluginManagerTabTransformers is 'Transformers'") {
            Strings.EN.pluginManagerTabTransformers shouldBe "Transformers"
        }
        test("DE pluginManagerTabTransformers is 'Transformer'") {
            Strings.DE.pluginManagerTabTransformers shouldBe "Transformer"
        }

        test("EN pluginManagerRegistryUnreachable is non-empty") {
            Strings.EN.pluginManagerRegistryUnreachable.isNotEmpty() shouldBe true
        }
        test("DE pluginManagerRegistryUnreachable is non-empty") {
            Strings.DE.pluginManagerRegistryUnreachable.isNotEmpty() shouldBe true
        }

        test("EN pluginManagerShowAllReviews contains a %d placeholder") {
            Strings.EN.pluginManagerShowAllReviews shouldContain "%d"
        }
        test("DE pluginManagerShowAllReviews contains a %d placeholder") {
            Strings.DE.pluginManagerShowAllReviews shouldContain "%d"
        }

        test("EN aiInputPlaceholder is non-empty") { Strings.EN.aiInputPlaceholder.isNotEmpty() shouldBe true }
        test("DE aiInputPlaceholder is non-empty") { Strings.DE.aiInputPlaceholder.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiInputPlaceholder") {
            Strings.EN.aiInputPlaceholder shouldNotBe Strings.DE.aiInputPlaceholder
        }

        // --- V3.7.1 — AI provider settings (both languages non-empty; EN vs DE parity) ---
        test("EN menuAiProviderSettings is non-empty") { Strings.EN.menuAiProviderSettings.isNotEmpty() shouldBe true }
        test("DE menuAiProviderSettings is non-empty") { Strings.DE.menuAiProviderSettings.isNotEmpty() shouldBe true }
        test("EN and DE differ on menuAiProviderSettings") {
            Strings.EN.menuAiProviderSettings shouldNotBe Strings.DE.menuAiProviderSettings
        }

        test("EN aiProviderSettingsHeadline is non-empty") { Strings.EN.aiProviderSettingsHeadline.isNotEmpty() shouldBe true }
        test("DE aiProviderSettingsHeadline is non-empty") { Strings.DE.aiProviderSettingsHeadline.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiProviderSettingsHeadline") {
            Strings.EN.aiProviderSettingsHeadline shouldNotBe Strings.DE.aiProviderSettingsHeadline
        }

        test("EN aiManageProviders is non-empty") { Strings.EN.aiManageProviders.isNotEmpty() shouldBe true }
        test("DE aiManageProviders is non-empty") { Strings.DE.aiManageProviders.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiManageProviders") {
            Strings.EN.aiManageProviders shouldNotBe Strings.DE.aiManageProviders
        }

        test("EN aiPrivacyModeLabel is non-empty") { Strings.EN.aiPrivacyModeLabel.isNotEmpty() shouldBe true }
        test("DE aiPrivacyModeLabel is non-empty") { Strings.DE.aiPrivacyModeLabel.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiPrivacyModeLabel") {
            Strings.EN.aiPrivacyModeLabel shouldNotBe Strings.DE.aiPrivacyModeLabel
        }

        test("EN aiPrivacyModeHint is non-empty") { Strings.EN.aiPrivacyModeHint.isNotEmpty() shouldBe true }
        test("DE aiPrivacyModeHint is non-empty") { Strings.DE.aiPrivacyModeHint.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiPrivacyModeHint") {
            Strings.EN.aiPrivacyModeHint shouldNotBe Strings.DE.aiPrivacyModeHint
        }

        test("EN aiPrivacyConfirmTitle is non-empty") { Strings.EN.aiPrivacyConfirmTitle.isNotEmpty() shouldBe true }
        test("DE aiPrivacyConfirmTitle is non-empty") { Strings.DE.aiPrivacyConfirmTitle.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiPrivacyConfirmTitle") {
            Strings.EN.aiPrivacyConfirmTitle shouldNotBe Strings.DE.aiPrivacyConfirmTitle
        }

        // The confirmation body must name the concrete consequence (data leaving the machine),
        // never a generic "Are you sure?" — verified here so a future edit can't silently regress it.
        test("EN aiPrivacyConfirmBody names the provider explicitly") {
            Strings.EN.aiPrivacyConfirmBody shouldContain "provider"
        }
        test("DE aiPrivacyConfirmBody names the provider explicitly") {
            Strings.DE.aiPrivacyConfirmBody shouldContain "Anbieter"
        }
        test("EN and DE differ on aiPrivacyConfirmBody") {
            Strings.EN.aiPrivacyConfirmBody shouldNotBe Strings.DE.aiPrivacyConfirmBody
        }

        test("EN aiPrivacyConfirmAccept is non-empty") { Strings.EN.aiPrivacyConfirmAccept.isNotEmpty() shouldBe true }
        test("DE aiPrivacyConfirmAccept is non-empty") { Strings.DE.aiPrivacyConfirmAccept.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiPrivacyConfirmAccept") {
            Strings.EN.aiPrivacyConfirmAccept shouldNotBe Strings.DE.aiPrivacyConfirmAccept
        }

        test("EN aiPrivacyConfirmCancel is non-empty") { Strings.EN.aiPrivacyConfirmCancel.isNotEmpty() shouldBe true }
        test("DE aiPrivacyConfirmCancel is non-empty") { Strings.DE.aiPrivacyConfirmCancel.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiPrivacyConfirmCancel") {
            Strings.EN.aiPrivacyConfirmCancel shouldNotBe Strings.DE.aiPrivacyConfirmCancel
        }

        test("EN aiPrivacyBadge is non-empty") { Strings.EN.aiPrivacyBadge.isNotEmpty() shouldBe true }
        test("DE aiPrivacyBadge is non-empty") { Strings.DE.aiPrivacyBadge.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiPrivacyBadge") {
            Strings.EN.aiPrivacyBadge shouldNotBe Strings.DE.aiPrivacyBadge
        }

        test("EN aiProviderLocal is non-empty") { Strings.EN.aiProviderLocal.isNotEmpty() shouldBe true }
        test("DE aiProviderLocal is non-empty") { Strings.DE.aiProviderLocal.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiProviderLocal") {
            Strings.EN.aiProviderLocal shouldNotBe Strings.DE.aiProviderLocal
        }

        // aiProviderCloud is deliberately identical in both languages ("Cloud") — no
        // shouldNotBe parity test for this key, per the V3.7.1 plan (F6/§D).
        test("EN aiProviderCloud is non-empty") { Strings.EN.aiProviderCloud.isNotEmpty() shouldBe true }
        test("DE aiProviderCloud is non-empty") { Strings.DE.aiProviderCloud.isNotEmpty() shouldBe true }

        test("EN aiProviderNoModels is non-empty") { Strings.EN.aiProviderNoModels.isNotEmpty() shouldBe true }
        test("DE aiProviderNoModels is non-empty") { Strings.DE.aiProviderNoModels.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiProviderNoModels") {
            Strings.EN.aiProviderNoModels shouldNotBe Strings.DE.aiProviderNoModels
        }

        test("EN aiProviderNeedsKey is non-empty") { Strings.EN.aiProviderNeedsKey.isNotEmpty() shouldBe true }
        test("DE aiProviderNeedsKey is non-empty") { Strings.DE.aiProviderNeedsKey.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiProviderNeedsKey") {
            Strings.EN.aiProviderNeedsKey shouldNotBe Strings.DE.aiProviderNeedsKey
        }

        test("EN aiProviderBlockedByPrivacy is non-empty") { Strings.EN.aiProviderBlockedByPrivacy.isNotEmpty() shouldBe true }
        test("DE aiProviderBlockedByPrivacy is non-empty") { Strings.DE.aiProviderBlockedByPrivacy.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiProviderBlockedByPrivacy") {
            Strings.EN.aiProviderBlockedByPrivacy shouldNotBe Strings.DE.aiProviderBlockedByPrivacy
        }

        test("EN aiKeySave is non-empty") { Strings.EN.aiKeySave.isNotEmpty() shouldBe true }
        test("DE aiKeySave is non-empty") { Strings.DE.aiKeySave.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiKeySave") { Strings.EN.aiKeySave shouldNotBe Strings.DE.aiKeySave }

        test("EN aiKeyChange is non-empty") { Strings.EN.aiKeyChange.isNotEmpty() shouldBe true }
        test("DE aiKeyChange is non-empty") { Strings.DE.aiKeyChange.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiKeyChange") { Strings.EN.aiKeyChange shouldNotBe Strings.DE.aiKeyChange }

        test("EN aiKeyDelete is non-empty") { Strings.EN.aiKeyDelete.isNotEmpty() shouldBe true }
        test("DE aiKeyDelete is non-empty") { Strings.DE.aiKeyDelete.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiKeyDelete") { Strings.EN.aiKeyDelete shouldNotBe Strings.DE.aiKeyDelete }

        test("EN aiKeyPlaceholder is non-empty") { Strings.EN.aiKeyPlaceholder.isNotEmpty() shouldBe true }
        test("DE aiKeyPlaceholder is non-empty") { Strings.DE.aiKeyPlaceholder.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiKeyPlaceholder") {
            Strings.EN.aiKeyPlaceholder shouldNotBe Strings.DE.aiKeyPlaceholder
        }

        test("EN aiVaultPlainWarning is non-empty") { Strings.EN.aiVaultPlainWarning.isNotEmpty() shouldBe true }
        test("DE aiVaultPlainWarning is non-empty") { Strings.DE.aiVaultPlainWarning.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiVaultPlainWarning") {
            Strings.EN.aiVaultPlainWarning shouldNotBe Strings.DE.aiVaultPlainWarning
        }

        test("EN aiDefaultProvider is non-empty") { Strings.EN.aiDefaultProvider.isNotEmpty() shouldBe true }
        test("DE aiDefaultProvider is non-empty") { Strings.DE.aiDefaultProvider.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiDefaultProvider") {
            Strings.EN.aiDefaultProvider shouldNotBe Strings.DE.aiDefaultProvider
        }

        test("EN aiDefaultModel is non-empty") { Strings.EN.aiDefaultModel.isNotEmpty() shouldBe true }
        test("DE aiDefaultModel is non-empty") { Strings.DE.aiDefaultModel.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiDefaultModel") {
            Strings.EN.aiDefaultModel shouldNotBe Strings.DE.aiDefaultModel
        }

        // --- V3.7.4 new keys (both languages non-empty, EN ≠ DE) ---
        test("EN aiInputHint is non-empty") { Strings.EN.aiInputHint.isNotEmpty() shouldBe true }
        test("DE aiInputHint is non-empty") { Strings.DE.aiInputHint.isNotEmpty() shouldBe true }
        test("EN and DE differ on aiInputHint") { Strings.EN.aiInputHint shouldNotBe Strings.DE.aiInputHint }

        test("EN aiVaultLegacyKeychainNotice is non-empty") {
            Strings.EN.aiVaultLegacyKeychainNotice.isNotEmpty() shouldBe true
        }
        test("DE aiVaultLegacyKeychainNotice is non-empty") {
            Strings.DE.aiVaultLegacyKeychainNotice.isNotEmpty() shouldBe true
        }
        test("EN and DE differ on aiVaultLegacyKeychainNotice") {
            Strings.EN.aiVaultLegacyKeychainNotice shouldNotBe Strings.DE.aiVaultLegacyKeychainNotice
        }

        test("EN menuViewWatermark is non-empty") { Strings.EN.menuViewWatermark.isNotEmpty() shouldBe true }
        test("DE menuViewWatermark is non-empty") { Strings.DE.menuViewWatermark.isNotEmpty() shouldBe true }
        test("EN and DE differ on menuViewWatermark") {
            Strings.EN.menuViewWatermark shouldNotBe Strings.DE.menuViewWatermark
        }

        test("EN findPlaceholder is non-empty") { Strings.EN.findPlaceholder.isNotEmpty() shouldBe true }
        test("DE findPlaceholder is non-empty") { Strings.DE.findPlaceholder.isNotEmpty() shouldBe true }

        test("EN findNext is non-empty") { Strings.EN.findNext.isNotEmpty() shouldBe true }
        test("DE findNext is non-empty") { Strings.DE.findNext.isNotEmpty() shouldBe true }
        test("EN and DE differ on findNext") { Strings.EN.findNext shouldNotBe Strings.DE.findNext }

        test("EN findPrevious is non-empty") { Strings.EN.findPrevious.isNotEmpty() shouldBe true }
        test("DE findPrevious is non-empty") { Strings.DE.findPrevious.isNotEmpty() shouldBe true }
        test("EN and DE differ on findPrevious") { Strings.EN.findPrevious shouldNotBe Strings.DE.findPrevious }

        test("EN findClose is non-empty") { Strings.EN.findClose.isNotEmpty() shouldBe true }
        test("DE findClose is non-empty") { Strings.DE.findClose.isNotEmpty() shouldBe true }

        test("EN findMatchCase is non-empty") { Strings.EN.findMatchCase.isNotEmpty() shouldBe true }
        test("DE findMatchCase is non-empty") { Strings.DE.findMatchCase.isNotEmpty() shouldBe true }
        test("EN and DE differ on findMatchCase") { Strings.EN.findMatchCase shouldNotBe Strings.DE.findMatchCase }

        test("EN findNoMatch is non-empty") { Strings.EN.findNoMatch.isNotEmpty() shouldBe true }
        test("DE findNoMatch is non-empty") { Strings.DE.findNoMatch.isNotEmpty() shouldBe true }
        test("EN and DE differ on findNoMatch") { Strings.EN.findNoMatch shouldNotBe Strings.DE.findNoMatch }

        // --- V3.x — Live-Simulation von Zustandsautomaten im Editor ---
        test("EN menuToolsSimulate is non-empty") { Strings.EN.menuToolsSimulate.isNotEmpty() shouldBe true }
        test("DE menuToolsSimulate is non-empty") { Strings.DE.menuToolsSimulate.isNotEmpty() shouldBe true }
        test("EN and DE differ on menuToolsSimulate") { Strings.EN.menuToolsSimulate shouldNotBe Strings.DE.menuToolsSimulate }

        test("EN menuToolsSimulateStop is non-empty") { Strings.EN.menuToolsSimulateStop.isNotEmpty() shouldBe true }
        test("DE menuToolsSimulateStop is non-empty") { Strings.DE.menuToolsSimulateStop.isNotEmpty() shouldBe true }

        test("EN simUnsupportedDiagram is non-empty") { Strings.EN.simUnsupportedDiagram.isNotEmpty() shouldBe true }
        test("DE simUnsupportedDiagram is non-empty") { Strings.DE.simUnsupportedDiagram.isNotEmpty() shouldBe true }

        test("EN simScrubbing contains positional %1\$d and %2\$d placeholders") {
            Strings.EN.simScrubbing shouldContain "%1\$d"
            Strings.EN.simScrubbing shouldContain "%2\$d"
        }
        test("DE simScrubbing contains positional %1\$d and %2\$d placeholders") {
            Strings.DE.simScrubbing shouldContain "%1\$d"
            Strings.DE.simScrubbing shouldContain "%2\$d"
        }

        test("EN simDiscardedSteps contains a %d placeholder") { Strings.EN.simDiscardedSteps shouldContain "%d" }
        test("DE simDiscardedSteps contains a %d placeholder") { Strings.DE.simDiscardedSteps shouldContain "%d" }

        test("EN simGuardFailed contains positional %1\$s and %2\$s placeholders") {
            Strings.EN.simGuardFailed shouldContain "%1\$s"
            Strings.EN.simGuardFailed shouldContain "%2\$s"
        }
        test("DE simGuardFailed contains positional %1\$s and %2\$s placeholders") {
            Strings.DE.simGuardFailed shouldContain "%1\$s"
            Strings.DE.simGuardFailed shouldContain "%2\$s"
        }

        test("EN and DE differ on simTerminated") { Strings.EN.simTerminated shouldNotBe Strings.DE.simTerminated }
        test("EN and DE differ on simTraceTitle") { Strings.EN.simTraceTitle shouldNotBe Strings.DE.simTraceTitle }

        // --- V-next — editable OKF Knowledge Workspace documents ---
        test("EN docEditRead is non-empty") { Strings.EN.docEditRead.isNotEmpty() shouldBe true }
        test("DE docEditRead is non-empty") { Strings.DE.docEditRead.isNotEmpty() shouldBe true }
        test("EN docEditEdit is non-empty") { Strings.EN.docEditEdit.isNotEmpty() shouldBe true }
        test("DE docEditEdit is non-empty") { Strings.DE.docEditEdit.isNotEmpty() shouldBe true }
        test("EN docEditType is non-empty") { Strings.EN.docEditType.isNotEmpty() shouldBe true }
        test("DE docEditType is non-empty") { Strings.DE.docEditType.isNotEmpty() shouldBe true }
        test("EN docEditTitle is non-empty") { Strings.EN.docEditTitle.isNotEmpty() shouldBe true }
        test("DE docEditTitle is non-empty") { Strings.DE.docEditTitle.isNotEmpty() shouldBe true }
        test("EN docEditCustomType is non-empty") { Strings.EN.docEditCustomType.isNotEmpty() shouldBe true }
        test("DE docEditCustomType is non-empty") { Strings.DE.docEditCustomType.isNotEmpty() shouldBe true }
        test("EN docEditDirty is non-empty") { Strings.EN.docEditDirty.isNotEmpty() shouldBe true }
        test("DE docEditDirty is non-empty") { Strings.DE.docEditDirty.isNotEmpty() shouldBe true }
        test("EN docSaveIoError contains a %s placeholder") { Strings.EN.docSaveIoError shouldContain "%s" }
        test("DE docSaveIoError contains a %s placeholder") { Strings.DE.docSaveIoError shouldContain "%s" }
        test("EN docSaveOutsideRoot is non-empty") { Strings.EN.docSaveOutsideRoot.isNotEmpty() shouldBe true }
        test("DE docSaveOutsideRoot is non-empty") { Strings.DE.docSaveOutsideRoot.isNotEmpty() shouldBe true }
        test("EN and DE differ on docEditEdit") { Strings.EN.docEditEdit shouldNotBe Strings.DE.docEditEdit }

        // --- bugfix, review finding — one message per WorkspaceWriteGuard.Rejection reason ---
        test("EN docSaveRejectedSymlink is non-empty and distinct from docSaveOutsideRoot") {
            Strings.EN.docSaveRejectedSymlink.isNotEmpty() shouldBe true
            Strings.EN.docSaveRejectedSymlink shouldNotBe Strings.EN.docSaveOutsideRoot
        }
        test("DE docSaveRejectedSymlink is non-empty and distinct from docSaveOutsideRoot") {
            Strings.DE.docSaveRejectedSymlink.isNotEmpty() shouldBe true
            Strings.DE.docSaveRejectedSymlink shouldNotBe Strings.DE.docSaveOutsideRoot
        }
        test("EN docSaveRejectedNotRegularFile is non-empty and distinct from docSaveOutsideRoot") {
            Strings.EN.docSaveRejectedNotRegularFile.isNotEmpty() shouldBe true
            Strings.EN.docSaveRejectedNotRegularFile shouldNotBe Strings.EN.docSaveOutsideRoot
        }
        test("DE docSaveRejectedNotRegularFile is non-empty and distinct from docSaveOutsideRoot") {
            Strings.DE.docSaveRejectedNotRegularFile.isNotEmpty() shouldBe true
            Strings.DE.docSaveRejectedNotRegularFile shouldNotBe Strings.DE.docSaveOutsideRoot
        }
        test("EN docSaveRejectedUnknownDocument is non-empty and distinct from docSaveOutsideRoot") {
            Strings.EN.docSaveRejectedUnknownDocument.isNotEmpty() shouldBe true
            Strings.EN.docSaveRejectedUnknownDocument shouldNotBe Strings.EN.docSaveOutsideRoot
        }
        test("DE docSaveRejectedUnknownDocument is non-empty and distinct from docSaveOutsideRoot") {
            Strings.DE.docSaveRejectedUnknownDocument.isNotEmpty() shouldBe true
            Strings.DE.docSaveRejectedUnknownDocument shouldNotBe Strings.DE.docSaveOutsideRoot
        }
        test("EN docSaveRejectedIoError is non-empty and distinct from docSaveOutsideRoot") {
            Strings.EN.docSaveRejectedIoError.isNotEmpty() shouldBe true
            Strings.EN.docSaveRejectedIoError shouldNotBe Strings.EN.docSaveOutsideRoot
        }
        test("DE docSaveRejectedIoError is non-empty and distinct from docSaveOutsideRoot") {
            Strings.DE.docSaveRejectedIoError.isNotEmpty() shouldBe true
            Strings.DE.docSaveRejectedIoError shouldNotBe Strings.DE.docSaveOutsideRoot
        }

        // --- V3.x — "New Workspace…" dialog (FT-Desktop-New-Workspace) ---
        test("EN menuFileNewWorkspace is non-empty") { Strings.EN.menuFileNewWorkspace.isNotEmpty() shouldBe true }
        test("DE menuFileNewWorkspace is non-empty") { Strings.DE.menuFileNewWorkspace.isNotEmpty() shouldBe true }
        test("EN and DE differ on menuFileNewWorkspace") { Strings.EN.menuFileNewWorkspace shouldNotBe Strings.DE.menuFileNewWorkspace }

        test("EN newWorkspaceTitle is non-empty") { Strings.EN.newWorkspaceTitle.isNotEmpty() shouldBe true }
        test("DE newWorkspaceTitle is non-empty") { Strings.DE.newWorkspaceTitle.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceTitle") { Strings.EN.newWorkspaceTitle shouldNotBe Strings.DE.newWorkspaceTitle }

        // newWorkspaceNameLabel is deliberately identical in both languages ("Name") — no
        // shouldNotBe parity test for this key.
        test("EN newWorkspaceNameLabel is non-empty") { Strings.EN.newWorkspaceNameLabel.isNotEmpty() shouldBe true }
        test("DE newWorkspaceNameLabel is non-empty") { Strings.DE.newWorkspaceNameLabel.isNotEmpty() shouldBe true }

        test("EN newWorkspaceNameHint is non-empty") { Strings.EN.newWorkspaceNameHint.isNotEmpty() shouldBe true }
        test("DE newWorkspaceNameHint is non-empty") { Strings.DE.newWorkspaceNameHint.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceNameHint") { Strings.EN.newWorkspaceNameHint shouldNotBe Strings.DE.newWorkspaceNameHint }

        test("EN newWorkspaceNameEmpty is non-empty") { Strings.EN.newWorkspaceNameEmpty.isNotEmpty() shouldBe true }
        test("DE newWorkspaceNameEmpty is non-empty") { Strings.DE.newWorkspaceNameEmpty.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceNameEmpty") { Strings.EN.newWorkspaceNameEmpty shouldNotBe Strings.DE.newWorkspaceNameEmpty }

        test("EN newWorkspaceModeLabel is non-empty") { Strings.EN.newWorkspaceModeLabel.isNotEmpty() shouldBe true }
        test("DE newWorkspaceModeLabel is non-empty") { Strings.DE.newWorkspaceModeLabel.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceModeLabel") { Strings.EN.newWorkspaceModeLabel shouldNotBe Strings.DE.newWorkspaceModeLabel }

        // newWorkspaceModeKnowledge/newWorkspaceModeEngineering are deliberately identical in
        // both languages ("Knowledge"/"Engineering", established OKF terms) — no shouldNotBe
        // parity test for these two keys.
        test("EN newWorkspaceModeKnowledge is non-empty") { Strings.EN.newWorkspaceModeKnowledge.isNotEmpty() shouldBe true }
        test("DE newWorkspaceModeKnowledge is non-empty") { Strings.DE.newWorkspaceModeKnowledge.isNotEmpty() shouldBe true }
        test("EN newWorkspaceModeEngineering is non-empty") { Strings.EN.newWorkspaceModeEngineering.isNotEmpty() shouldBe true }
        test("DE newWorkspaceModeEngineering is non-empty") { Strings.DE.newWorkspaceModeEngineering.isNotEmpty() shouldBe true }

        test("EN newWorkspaceModeKnowledgeHint is non-empty") { Strings.EN.newWorkspaceModeKnowledgeHint.isNotEmpty() shouldBe true }
        test("DE newWorkspaceModeKnowledgeHint is non-empty") { Strings.DE.newWorkspaceModeKnowledgeHint.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceModeKnowledgeHint") {
            Strings.EN.newWorkspaceModeKnowledgeHint shouldNotBe Strings.DE.newWorkspaceModeKnowledgeHint
        }

        test("EN newWorkspaceModeEngineeringHint is non-empty") { Strings.EN.newWorkspaceModeEngineeringHint.isNotEmpty() shouldBe true }
        test("DE newWorkspaceModeEngineeringHint is non-empty") { Strings.DE.newWorkspaceModeEngineeringHint.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceModeEngineeringHint") {
            Strings.EN.newWorkspaceModeEngineeringHint shouldNotBe Strings.DE.newWorkspaceModeEngineeringHint
        }

        test("EN newWorkspaceTargetLabel is non-empty") { Strings.EN.newWorkspaceTargetLabel.isNotEmpty() shouldBe true }
        test("DE newWorkspaceTargetLabel is non-empty") { Strings.DE.newWorkspaceTargetLabel.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceTargetLabel") {
            Strings.EN.newWorkspaceTargetLabel shouldNotBe Strings.DE.newWorkspaceTargetLabel
        }

        test("EN newWorkspaceBrowse is non-empty") { Strings.EN.newWorkspaceBrowse.isNotEmpty() shouldBe true }
        test("DE newWorkspaceBrowse is non-empty") { Strings.DE.newWorkspaceBrowse.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceBrowse") { Strings.EN.newWorkspaceBrowse shouldNotBe Strings.DE.newWorkspaceBrowse }

        test("EN newWorkspaceChooseParentTitle is non-empty") { Strings.EN.newWorkspaceChooseParentTitle.isNotEmpty() shouldBe true }
        test("DE newWorkspaceChooseParentTitle is non-empty") { Strings.DE.newWorkspaceChooseParentTitle.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceChooseParentTitle") {
            Strings.EN.newWorkspaceChooseParentTitle shouldNotBe Strings.DE.newWorkspaceChooseParentTitle
        }

        test("EN newWorkspaceTargetNotEmpty is non-empty") { Strings.EN.newWorkspaceTargetNotEmpty.isNotEmpty() shouldBe true }
        test("DE newWorkspaceTargetNotEmpty is non-empty") { Strings.DE.newWorkspaceTargetNotEmpty.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceTargetNotEmpty") {
            Strings.EN.newWorkspaceTargetNotEmpty shouldNotBe Strings.DE.newWorkspaceTargetNotEmpty
        }

        test("EN newWorkspaceCreate is non-empty") { Strings.EN.newWorkspaceCreate.isNotEmpty() shouldBe true }
        test("DE newWorkspaceCreate is non-empty") { Strings.DE.newWorkspaceCreate.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceCreate") { Strings.EN.newWorkspaceCreate shouldNotBe Strings.DE.newWorkspaceCreate }

        test("EN newWorkspaceCancel is non-empty") { Strings.EN.newWorkspaceCancel.isNotEmpty() shouldBe true }
        test("DE newWorkspaceCancel is non-empty") { Strings.DE.newWorkspaceCancel.isNotEmpty() shouldBe true }
        test("EN and DE differ on newWorkspaceCancel") { Strings.EN.newWorkspaceCancel shouldNotBe Strings.DE.newWorkspaceCancel }

        test("EN newWorkspaceFailed contains a %s placeholder") { Strings.EN.newWorkspaceFailed shouldContain "%s" }
        test("DE newWorkspaceFailed contains a %s placeholder") { Strings.DE.newWorkspaceFailed shouldContain "%s" }
        test("EN and DE differ on newWorkspaceFailed") { Strings.EN.newWorkspaceFailed shouldNotBe Strings.DE.newWorkspaceFailed }

        test("splitDividerDescription is set in both languages") {
            Strings.EN.splitDividerDescription.shouldNotBeBlank()
            Strings.DE.splitDividerDescription.shouldNotBeBlank()
        }

        // --- Simulator inspector / variables / payload (every new field non-empty in both languages) ---
        val simulatorFields: List<Pair<String, (Strings) -> String>> =
            listOf(
                "simInspectorTitle" to { it.simInspectorTitle },
                "simVariablesTitle" to { it.simVariablesTitle },
                "simInspectorToggle" to { it.simInspectorToggle },
                "menuToolsSimInspector" to { it.menuToolsSimInspector },
                "simSectionCollapsed" to { it.simSectionCollapsed },
                "simSectionExpanded" to { it.simSectionExpanded },
                "simSidePanelResize" to { it.simSidePanelResize },
                "simInheritedFrom" to { it.simInheritedFrom },
                "simCompletionTrigger" to { it.simCompletionTrigger },
                "simNoGuard" to { it.simNoGuard },
                "simGuardTrue" to { it.simGuardTrue },
                "simGuardFalse" to { it.simGuardFalse },
                "simGuardError" to { it.simGuardError },
                "simEvaluating" to { it.simEvaluating },
                "simNoTransitionsHere" to { it.simNoTransitionsHere },
                "simDraftPayloadFootnote" to { it.simDraftPayloadFootnote },
                "simScrubbingFootnote" to { it.simScrubbingFootnote },
                "simNotEnabledTitle" to { it.simNotEnabledTitle },
                "simWhyNoTransition" to { it.simWhyNoTransition },
                "simWhyGuardFalse" to { it.simWhyGuardFalse },
                "simWhyGuardError" to { it.simWhyGuardError },
                "simNotSet" to { it.simNotSet },
                "simEditGuard" to { it.simEditGuard },
                "simEditGuardReturnLive" to { it.simEditGuardReturnLive },
                "simGuardEdited" to { it.simGuardEdited },
                "simRevertGuard" to { it.simRevertGuard },
                "simOriginalGuard" to { it.simOriginalGuard },
                "simTemporaryBand" to { it.simTemporaryBand },
                "simProtectedConfirmTitle" to { it.simProtectedConfirmTitle },
                "simProtectedConfirmBody" to { it.simProtectedConfirmBody },
                "simConfirm" to { it.simConfirm },
                "simCancel" to { it.simCancel },
                "simGuardField" to { it.simGuardField },
                "simApply" to { it.simApply },
                "simGuardTooLong" to { it.simGuardTooLong },
                "simVarSet" to { it.simVarSet },
                "simVarUnset" to { it.simVarUnset },
                "simVarAdd" to { it.simVarAdd },
                "simVarName" to { it.simVarName },
                "simVarValue" to { it.simVarValue },
                "simVarTypeBool" to { it.simVarTypeBool },
                "simVarTypeNumber" to { it.simVarTypeNumber },
                "simVarTypeText" to { it.simVarTypeText },
                "simVarReadOnly" to { it.simVarReadOnly },
                "simViewingHistory" to { it.simViewingHistory },
                "simVarNone" to { it.simVarNone },
                "simVarReferenced" to { it.simVarReferenced },
                "simVarSwitchA11y" to { it.simVarSwitchA11y },
                "simVarErrEmpty" to { it.simVarErrEmpty },
                "simVarErrNotNumber" to { it.simVarErrNotNumber },
                "simVarErrRange" to { it.simVarErrRange },
                "simVarErrNotFinite" to { it.simVarErrNotFinite },
                "simVarErrTooLong" to { it.simVarErrTooLong },
                "simVarErrName" to { it.simVarErrName },
                "simVarErrTooMany" to { it.simVarErrTooMany },
                "simVarErrExists" to { it.simVarErrExists },
                "simVarErrReadOnly" to { it.simVarErrReadOnly },
                "simPayloadLabel" to { it.simPayloadLabel },
                "simPayloadErrTooLarge" to { it.simPayloadErrTooLarge },
                "simPayloadErrTooDeep" to { it.simPayloadErrTooDeep },
                "simPayloadErrSyntax" to { it.simPayloadErrSyntax },
                "simPayloadErrNotObject" to { it.simPayloadErrNotObject },
                "simPayloadErrReserved" to { it.simPayloadErrReserved },
                "simPayloadAtPosition" to { it.simPayloadAtPosition },
                "simInvalidPayload" to { it.simInvalidPayload },
            )
        for ((fieldName, read) in simulatorFields) {
            test("EN $fieldName is non-empty") { read(Strings.EN).isNotBlank() shouldBe true }
            test("DE $fieldName is non-empty") { read(Strings.DE).isNotBlank() shouldBe true }
        }

        test("format placeholders of the simulator texts are present in both languages") {
            val withPlaceholder =
                listOf<(Strings) -> String>(
                    { it.simInheritedFrom },
                    { it.simGuardError },
                    { it.simWhyNoTransition },
                    { it.simWhyGuardError },
                    { it.simOriginalGuard },
                    { it.simTemporaryBand },
                    { it.simProtectedConfirmBody },
                    { it.simGuardTooLong },
                    { it.simVarSwitchA11y },
                    { it.simVarErrTooLong },
                    { it.simVarErrTooMany },
                    { it.simPayloadErrTooLarge },
                    { it.simPayloadErrTooDeep },
                    { it.simPayloadErrReserved },
                    { it.simPayloadAtPosition },
                    { it.simInvalidPayload },
                )
            for (read in withPlaceholder) {
                read(Strings.EN) shouldContain "%"
                read(Strings.DE) shouldContain "%"
            }
        }

        test("the German trace section is called Verlauf") { Strings.DE.simTraceTitle shouldBe "Verlauf" }
    })

class PdfExportStringsTest :
    io.kotest.core.spec.style.FunSpec({
        // The page-layout texts live in PdfExportStrings (Strings itself is at the JVM's 255-argument limit).
        fun values(
            owner: Class<*>,
            en: Any,
            de: Any,
            filter: (String) -> Boolean,
        ) = owner.declaredFields
            .filter { it.type == String::class.java && filter(it.name) }
            .map {
                it.isAccessible = true
                Triple(it.name, it.get(en) as String, it.get(de) as String)
            }
        val all =
            values(Strings::class.java, Strings.EN, Strings.DE) { it.startsWith("pdf") || it.startsWith("menuFileExportWorkspace") } +
                values(PdfExportStrings::class.java, Strings.EN.pdfExport, Strings.DE.pdfExport) { true }
        test("all PDF export strings exist and are non-empty in German and English") {
            (all.size >= 30) shouldBe true
            all.forEach {
                it.second.isNotBlank() shouldBe true
                it.third.isNotBlank() shouldBe true
            }
        }
        test("the page-layout strings are reachable through Strings and differ between languages") {
            Strings.EN.pdfPageStrategyAuto shouldBe "Automatic (recommended)"
            Strings.DE.pdfPageStrategyAuto shouldBe "Automatisch (empfohlen)"
            Strings.DE.pdfLayoutSummary.format(1, 2, 3) shouldBe "1 auf A3 gesetzt, 2 aufgeteilt (3 Seiten)"
            Strings.EN.pdfLayoutSummary.format(1, 2, 3) shouldBe "1 set on A3, 2 split (3 pages)"
            Strings.DE.pdfDisabledOrientationAuto shouldNotBe Strings.EN.pdfDisabledOrientationAuto
        }
        test("placeholders are consistent between languages") {
            all.forEach {
                Regex("%\\d\\$[ds]").findAll(it.second).map { m -> m.value }.toSet() shouldBe
                    Regex("%\\d\\$[ds]").findAll(it.third).map { m -> m.value }.toSet()
            }
        }

        test("preview export strings are non-blank in DE and EN, placeholders appear exactly once") {
            listOf(Strings.DE, Strings.EN).forEach {
                val p = it.previewExport
                listOf(
                    p.saveSvg,
                    p.savePng,
                    p.nothingToSave,
                    p.pdfThisDocument,
                    p.scopeDocument,
                    p.noDocumentOpen,
                    p.saveFailed,
                    p.unsavedHint,
                ).forEach { v -> v.shouldNotBeBlank() }
                p.scopeDocument.split("%s").size shouldBe 2
                p.saveFailed.split("%s").size shouldBe 2
            }
            Strings.DE.previewExport.saveSvg shouldNotBe Strings.EN.previewExport.saveSvg
            Strings.DE.previewExport.scopeDocument
                .format("a/b.md") shouldBe "Aktuelles Dokument (a/b.md)"
        }

        // --- Preview toolbar (1:1, center, fit shortcuts) ---
        test("preview view strings are non-blank in DE and EN and differ between languages") {
            listOf(Strings.DE, Strings.EN).forEach {
                listOf(it.previewView.actualSize, it.previewView.center, it.previewView.homeKey, it.previewView.ctrlKey).forEach { v ->
                    v.shouldNotBeBlank()
                }
                it.previewView.fitWithShortcuts.contains("%1\$s0") shouldBe true
                it.previewView.fitWithShortcuts.contains("%2\$s") shouldBe true
            }
            Strings.DE.previewView.actualSize shouldNotBe Strings.EN.previewView.actualSize
            Strings.DE.previewView.center shouldNotBe Strings.EN.previewView.center
            Strings.DE.previewView.homeKey shouldNotBe Strings.EN.previewView.homeKey
        }

        // --- About dialog ---
        val aboutKeys: (Strings) -> List<String> = {
            listOf(
                it.about.productName,
                it.about.body,
                it.about.version,
                it.about.copyright,
                it.about.buildDate,
                it.about.java,
                it.about.unknown,
                it.about.copyInfo,
                it.about.copied,
                it.about.openLicenses,
                it.about.linkWebsiteA11y,
                it.about.linkLicenseA11y,
                it.about.browserFailed,
                it.about.licensesTitle,
                it.about.licensesUnavailable,
            )
        }
        test("all About keys are non-blank in DE and EN") {
            (aboutKeys(Strings.DE) + aboutKeys(Strings.EN)).forEach { it.shouldNotBeBlank() }
        }
        val mcpHintKeys: (Strings) -> List<String> = { listOf(it.mcpHint.appMustRun, it.mcpHint.portStable) }
        test("all MCP hint keys are non-blank in DE and EN") {
            (mcpHintKeys(Strings.DE) + mcpHintKeys(Strings.EN)).forEach { it.shouldNotBeBlank() }
        }
        test("MCP hint texts differ between DE and EN") {
            Strings.DE.mcpHint.appMustRun shouldNotBe Strings.EN.mcpHint.appMustRun
            Strings.DE.mcpHint.portStable shouldNotBe Strings.EN.mcpHint.portStable
        }
        test("MCP hint appMustRun names the literal client error in DE and EN") {
            Strings.DE.mcpHint.appMustRun shouldContain "connection refused"
            Strings.EN.mcpHint.appMustRun shouldContain "connection refused"
        }
        test("aboutCopyright is identical in DE and EN and names the author") {
            Strings.DE.about.copyright shouldBe Strings.EN.about.copyright
            Strings.DE.about.copyright shouldContain "Irakli Betchvaia"
        }
        test("aboutBody carries no URL") {
            listOf(Strings.DE, Strings.EN).forEach { it.about.body.contains("http") shouldBe false }
        }
        test("no string in the English catalog uses the US spelling modeling") {
            Strings::class.java.declaredFields
                .filter { it.type == String::class.java }
                .forEach {
                    it.isAccessible = true
                    (it.get(Strings.EN) as String).contains("modeling", ignoreCase = true) shouldBe false
                }
            AboutStrings::class.java.declaredFields
                .filter { it.type == String::class.java }
                .forEach {
                    it.isAccessible = true
                    (it.get(Strings.EN.about) as String).contains("modeling", ignoreCase = true) shouldBe false
                }
        }

        test("plugin warning texts are non-blank, differ between DE and EN and do not gender") {
            fun texts(strings: Strings): List<String> =
                PluginWarningStrings::class.java.declaredFields
                    .filter { it.type == String::class.java }
                    .map {
                        it.isAccessible = true
                        it.get(strings.pluginWarnings) as String
                    }
            val german = texts(Strings.DE)
            val english = texts(Strings.EN)
            (german + english).forEach { it.shouldNotBeBlank() }
            german.zip(english).forEach { (de, en) -> de shouldNotBe en }
            german.forEach { text -> listOf("*in", ":in", "_in", "/in").forEach { text.contains(it) shouldBe false } }
        }

        // --- Knowledge Workspace column dividers ---
        val layoutKeys: (Strings) -> List<String> = {
            listOf(it.workspaceLayout.navDividerDescription, it.workspaceLayout.editorDividerDescription)
        }
        test("workspace divider descriptions are non-blank in DE and EN") {
            (layoutKeys(Strings.DE) + layoutKeys(Strings.EN)).forEach { it.shouldNotBeBlank() }
        }
        test("workspace divider descriptions differ between DE and EN and between the two dividers") {
            Strings.DE.workspaceLayout.navDividerDescription shouldNotBe Strings.EN.workspaceLayout.navDividerDescription
            Strings.DE.workspaceLayout.editorDividerDescription shouldNotBe Strings.EN.workspaceLayout.editorDividerDescription
            listOf(Strings.DE, Strings.EN).forEach {
                it.workspaceLayout.navDividerDescription shouldNotBe it.workspaceLayout.editorDividerDescription
            }
        }
        test("workspace divider descriptions contain no gender markers") {
            (layoutKeys(Strings.DE) + layoutKeys(Strings.EN)).forEach { text ->
                listOf("*", ":in", "_in", "/in").forEach { text.contains(it) shouldBe false }
            }
        }
        test("the simulation preview fallback texts exist in both languages and differ") {
            listOf(
                Strings.EN.simPreviewFallbackHint,
                Strings.DE.simPreviewFallbackHint,
                Strings.EN.simPreviewUnavailable,
                Strings.DE.simPreviewUnavailable,
            ).forEach { it.isNotBlank() shouldBe true }
            Strings.EN.simPreviewFallbackHint shouldNotBe Strings.DE.simPreviewFallbackHint
            Strings.EN.simPreviewUnavailable shouldNotBe Strings.DE.simPreviewUnavailable
        }

        // --- LaTeX export texts: complete in both languages, placeholders match ---
        test("LaTeX export texts are non-blank in EN and DE") {
            for (l in listOf(Strings.EN.latexExport, Strings.DE.latexExport)) {
                listOf(
                    l.menuItem,
                    l.toolbarTooltip,
                    l.unsupportedDiagram,
                    l.needsScript,
                    l.dialogTitle,
                    l.standaloneLabel,
                    l.standaloneHint,
                    l.snippetLabel,
                    l.snippetHint,
                    l.multiDiagramHint,
                    l.cancel,
                    l.export,
                    l.fileDescription,
                    l.rendering,
                ).forEach { it.shouldNotBeBlank() }
            }
        }

        test("LaTeX multi-diagram hint has the same positional placeholders in EN and DE") {
            fun placeholders(text: String) =
                Regex("""%\d\$[sd]""")
                    .findAll(text)
                    .map { it.value }
                    .toList()
                    .sorted()
            placeholders(Strings.EN.latexExport.multiDiagramHint) shouldBe listOf("%1\$d", "%2\$s")
            placeholders(Strings.DE.latexExport.multiDiagramHint) shouldBe listOf("%1\$d", "%2\$s")
            Strings.EN.latexExport.multiDiagramHint
                .format(2, "X") shouldContain "X"
            Strings.DE.latexExport.multiDiagramHint
                .format(2, "X") shouldContain "X"
        }

        test("LaTeX export menu item and tooltip differ between EN and DE, German text does not gender") {
            Strings.EN.latexExport.menuItem shouldNotBe Strings.DE.latexExport.menuItem
            Strings.EN.latexExport.toolbarTooltip shouldNotBe Strings.DE.latexExport.toolbarTooltip
            val de = Strings.DE.latexExport
            listOf(de.unsupportedDiagram, de.needsScript, de.standaloneHint, de.snippetHint, de.multiDiagramHint).forEach {
                (it.contains("*") || it.contains(":innen") || it.contains("_innen")) shouldBe false
            }
        }
    })
