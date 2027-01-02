package dev.kuml.desktop.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import javax.swing.JComponent
import javax.swing.KeyStroke

class UiViewShortcutTest :
    FunSpec({
        System.setProperty("java.awt.headless", "true")

        test("macOS uses Cmd+Option and the arrows") {
            uiViewShortcut(action = UiViewShortcut.NEXT, os = "Mac OS X") shouldBe
                KeyShortcut(key = Key.DirectionDown, meta = true, alt = true)
            uiViewShortcut(action = UiViewShortcut.PREVIOUS, os = "Mac OS X") shouldBe
                KeyShortcut(key = Key.DirectionUp, meta = true, alt = true)
            uiViewShortcut(action = UiViewShortcut.FOCUS_LIST, os = "Mac OS X") shouldBe
                KeyShortcut(key = Key.DirectionRight, meta = true, alt = true)
        }

        test("Windows and Linux use Alt with PageDown, PageUp and Home") {
            listOf("Windows 11", "Linux").forEach { os ->
                uiViewShortcut(action = UiViewShortcut.NEXT, os = os) shouldBe KeyShortcut(key = Key.PageDown, alt = true)
                uiViewShortcut(action = UiViewShortcut.PREVIOUS, os = os) shouldBe KeyShortcut(key = Key.PageUp, alt = true)
                uiViewShortcut(action = UiViewShortcut.FOCUS_LIST, os = os) shouldBe KeyShortcut(key = Key.MoveHome, alt = true)
            }
        }

        test("the editor has no binding of its own for these keys") {
            val area = RSyntaxTextArea()
            val mac = InputEvent.META_DOWN_MASK or InputEvent.ALT_DOWN_MASK
            val strokes =
                listOf(KeyEvent.VK_DOWN, KeyEvent.VK_UP, KeyEvent.VK_RIGHT).map { KeyStroke.getKeyStroke(it, mac) } +
                    listOf(KeyEvent.VK_PAGE_DOWN, KeyEvent.VK_PAGE_UP, KeyEvent.VK_HOME)
                        .map { KeyStroke.getKeyStroke(it, InputEvent.ALT_DOWN_MASK) }
            strokes.forEach { area.getInputMap(JComponent.WHEN_FOCUSED).get(it).shouldBeNull() }
        }
    })
