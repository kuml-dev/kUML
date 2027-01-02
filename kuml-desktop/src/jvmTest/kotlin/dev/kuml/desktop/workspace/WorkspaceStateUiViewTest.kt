package dev.kuml.desktop.workspace

import dev.kuml.desktop.i18n.Strings
import dev.kuml.workspace.WorkspaceScanner
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

private fun uiDocument(vararg screens: String): String =
    "---\ntype: Article\n---\n# UI\n\n```kuml\nui(name = \"Shop\", lang = \"en\") {\n" +
        screens.joinToString("\n") {
            "screen(title = \"$it\") { region(kind = RegionKind.Content) { action(label = \"Go$it\", intent = ActionIntent.Primary) } }"
        } + "\n}\n```\n"

class WorkspaceStateUiViewTest :
    FunSpec({
        val strings = Strings.forLanguage("en")

        test("choice, image and list survive a reload of the document and an error; another document drops them")
            .config(timeout = 240.seconds) {
                val root = Files.createTempDirectory("kuml-workspace-ui-view").toFile()
                File(root, "index.md").writeText("---\ntype: KumlWorkspace\n---\n# Index\n")
                File(root, "prose.md").writeText("---\ntype: Article\n---\n# Prose\n")
                val ui = File(root, "ui.md")
                ui.writeText(uiDocument("Home", "Orders"))
                val state = WorkspaceState(initialWorkspace = WorkspaceScanner.scan(root = root))

                fun doc(name: String) = state.documents.first { it.relativePath == name }
                state.select(doc = doc("ui.md"), themeName = "kuml", strings = strings)
                val entries =
                    state.docUi
                        .shouldNotBeNull()
                        .info.catalog.entries
                state.uiWantedKey = entries.last().key
                state.renderCurrentBlock(themeName = "kuml", strings = strings)
                state.docSvg.shouldNotBeNull() shouldContain "GoOrders"

                // External change of the same file.
                ui.writeText(uiDocument("Home", "Orders", "Extra"))
                state.refreshFromDisk(themeName = "kuml", strings = strings)
                state.uiWantedKey shouldBe entries.last().key
                state.docSvg.shouldNotBeNull() shouldContain "GoOrders"
                state.docUi
                    .shouldNotBeNull()
                    .info.catalog.total shouldBe 3

                // Re-selecting the same document keeps the choice.
                state.select(doc = doc("ui.md"), themeName = "kuml", strings = strings)
                state.uiWantedKey shouldBe entries.last().key

                val svg = state.docSvg
                state.updateBuffer("```kuml\nui(name = \n```\n")
                state.renderCurrentBlock(themeName = "kuml", strings = strings)
                state.docError.shouldNotBeNull()
                state.docSvg shouldBe svg
                state.docUi.shouldNotBeNull()
                state.discardChanges()

                state.select(doc = doc("prose.md"), themeName = "kuml", strings = strings)
                state.docSvg.shouldBeNull()
                state.docUi.shouldBeNull()
                state.docError.shouldBeNull()
                state.uiWantedKey.shouldBeNull()
            }
    })
