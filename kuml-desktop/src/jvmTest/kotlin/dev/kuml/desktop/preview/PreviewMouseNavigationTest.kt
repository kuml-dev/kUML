package dev.kuml.desktop.preview

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.apache.batik.swing.JSVGCanvas
import org.apache.batik.swing.gvt.GVTTreeRendererAdapter
import org.apache.batik.swing.gvt.GVTTreeRendererEvent
import org.apache.batik.swing.svg.GVTTreeBuilderAdapter
import org.apache.batik.swing.svg.GVTTreeBuilderEvent
import java.awt.Cursor
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.JPanel
import javax.swing.SwingUtilities

private const val RENDER_TIMEOUT_SECONDS = 60L

/** Runs [block] on the Swing event thread, where the Batik canvas must be used, and returns its result. */
private fun <T> onEdt(block: () -> T): T {
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    return checkNotNull(result).getOrThrow()
}

/** The real preview canvas at 400 x 300, created on the event thread with the queue drained. */
private fun newCanvas(): JSVGCanvas {
    val canvas = onEdt { createPreviewCanvas().also { it.setSize(400, 300) } }
    onEdt { }
    return canvas
}

class PreviewMouseNavigationTest :
    FunSpec({
        class Fixture {
            val panel = JPanel()
            var transform = AffineTransform()
            var fitCalls = 0
            var actualSizeCalls = 0
            var centerCalls = 0

            init {
                installMouseNavigation(
                    component = panel,
                    navigation =
                        PreviewNavigation(
                            transform = { transform },
                            setTransform = { transform = it },
                            fit = { fitCalls++ },
                            actualSize = { actualSizeCalls++ },
                            center = { centerCalls++ },
                        ),
                )
            }

            fun mouse(
                id: Int,
                x: Int,
                y: Int,
                modifiers: Int = InputEvent.BUTTON1_DOWN_MASK,
                button: Int = MouseEvent.BUTTON1,
                clicks: Int = 1,
            ) = panel.dispatchEvent(MouseEvent(panel, id, 0L, modifiers, x, y, clicks, false, button))

            fun wheel(
                rotation: Int,
                x: Int = 100,
                y: Int = 100,
                modifiers: Int = 0,
            ) = panel.dispatchEvent(
                MouseWheelEvent(
                    panel,
                    MouseEvent.MOUSE_WHEEL,
                    0L,
                    modifiers,
                    x,
                    y,
                    0,
                    false,
                    MouseWheelEvent.WHEEL_UNIT_SCROLL,
                    1,
                    rotation,
                ),
            )

            fun drag(
                fromX: Int,
                fromY: Int,
                toX: Int,
                toY: Int,
                modifiers: Int = InputEvent.BUTTON1_DOWN_MASK,
                button: Int = MouseEvent.BUTTON1,
            ) {
                mouse(MouseEvent.MOUSE_PRESSED, fromX, fromY, modifiers, button)
                mouse(MouseEvent.MOUSE_DRAGGED, toX, toY, modifiers, button)
                mouse(MouseEvent.MOUSE_RELEASED, toX, toY, modifiers, button)
            }
        }

        test("pannedTransform moves by the given pixels") {
            val result = pannedTransform(current = AffineTransform.getScaleInstance(2.0, 2.0), dx = 10.0, dy = -4.0)
            result.translateX shouldBe 10.0
            result.translateY shouldBe -4.0
            result.scaleX shouldBe 2.0
        }

        test("dragging with the left button pans the diagram by the mouse distance") {
            val f = Fixture()
            f.drag(fromX = 50, fromY = 60, toX = 80, toY = 40)
            f.transform.translateX shouldBe 30.0
            f.transform.translateY shouldBe -20.0
        }

        test("a drag is applied incrementally, so several drag events add up") {
            val f = Fixture()
            f.mouse(MouseEvent.MOUSE_PRESSED, 10, 10)
            f.mouse(MouseEvent.MOUSE_DRAGGED, 20, 10)
            f.mouse(MouseEvent.MOUSE_DRAGGED, 35, 25)
            f.mouse(MouseEvent.MOUSE_RELEASED, 35, 25)
            f.transform.translateX shouldBe 25.0
            f.transform.translateY shouldBe 15.0
        }

        test("the cursor switches to move while dragging and back afterwards") {
            val f = Fixture()
            f.mouse(MouseEvent.MOUSE_PRESSED, 1, 1)
            f.panel.cursor.type shouldBe Cursor.MOVE_CURSOR
            f.mouse(MouseEvent.MOUSE_RELEASED, 1, 1)
            f.panel.cursor.type shouldBe Cursor.DEFAULT_CURSOR
        }

        test("a Shift-drag is left to Batik's own pan interactor") {
            val f = Fixture()
            f.drag(fromX = 0, fromY = 0, toX = 40, toY = 40, modifiers = InputEvent.BUTTON1_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK)
            f.transform shouldBe AffineTransform()
        }

        test("a right-button drag does not pan") {
            val f = Fixture()
            f.drag(fromX = 0, fromY = 0, toX = 40, toY = 40, modifiers = InputEvent.BUTTON3_DOWN_MASK, button = MouseEvent.BUTTON3)
            f.transform shouldBe AffineTransform()
        }

        test("a drag event without a preceding press is ignored") {
            val f = Fixture()
            f.mouse(MouseEvent.MOUSE_DRAGGED, 40, 40)
            f.transform shouldBe AffineTransform()
        }

        test("a double-click fits the diagram to the window") {
            val f = Fixture()
            f.mouse(MouseEvent.MOUSE_CLICKED, 5, 5, clicks = 2)
            f.fitCalls shouldBe 1
        }

        test("a single click does not fit") {
            val f = Fixture()
            f.mouse(MouseEvent.MOUSE_CLICKED, 5, 5, clicks = 1)
            f.fitCalls shouldBe 0
        }

        test("a plain wheel scrolls vertically: up moves the content down") {
            val f = Fixture()
            f.wheel(rotation = -1)
            f.transform.translateY shouldBe PREVIEW_WHEEL_PAN_PX
            f.transform.translateX shouldBe 0.0
            f.wheel(rotation = 2)
            f.transform.translateY shouldBe (PREVIEW_WHEEL_PAN_PX - 2 * PREVIEW_WHEEL_PAN_PX)
        }

        test("Shift + wheel scrolls horizontally") {
            val f = Fixture()
            f.wheel(rotation = -1, modifiers = InputEvent.SHIFT_DOWN_MASK)
            f.transform.translateX shouldBe PREVIEW_WHEEL_PAN_PX
            f.transform.translateY shouldBe 0.0
        }

        test("Ctrl + wheel up zooms in and keeps the point under the pointer fixed") {
            val f = Fixture()
            val before = Point2D.Double(120.0, 80.0)
            f.wheel(rotation = -1, x = 120, y = 80, modifiers = InputEvent.CTRL_DOWN_MASK)
            f.transform.scaleX shouldBe (PREVIEW_ZOOM_STEP plusOrMinus 1e-9)
            val after = f.transform.transform(before, null)
            after.x shouldBe (120.0 plusOrMinus 1e-9)
            after.y shouldBe (80.0 plusOrMinus 1e-9)
        }

        test("Cmd + wheel down zooms out") {
            val f = Fixture()
            f.wheel(rotation = 1, modifiers = InputEvent.META_DOWN_MASK)
            f.transform.scaleX shouldBe (1.0 / PREVIEW_ZOOM_STEP plusOrMinus 1e-9)
        }
        test("the real preview canvas pans on a left-drag and zooms on Ctrl + wheel") {
            System.setProperty("java.awt.headless", "true")
            val rendered = CountDownLatch(1)
            val canvas = newCanvas()
            onEdt {
                canvas.addGVTTreeRendererListener(
                    object : GVTTreeRendererAdapter() {
                        override fun gvtRenderingCompleted(e: GVTTreeRendererEvent) = rendered.countDown()
                    },
                )
            }
            val svg =
                """<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100">""" +
                    """<rect x="10" y="10" width="180" height="80" fill="#1d2b4f"/></svg>"""
            try {
                onEdt { canvas.setSVGDocument(parseSvg(svg)) }
                rendered.await(RENDER_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true

                fun send(event: java.awt.event.MouseEvent) = onEdt { canvas.dispatchEvent(event) }
                val left = InputEvent.BUTTON1_DOWN_MASK
                send(MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, 0L, left, 100, 100, 1, false, MouseEvent.BUTTON1))
                send(MouseEvent(canvas, MouseEvent.MOUSE_DRAGGED, 0L, left, 130, 90, 1, false, MouseEvent.BUTTON1))
                send(MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, 0L, left, 130, 90, 1, false, MouseEvent.BUTTON1))
                val panned = onEdt { canvas.renderingTransform }
                panned shouldNotBe null
                panned.translateX shouldBe (30.0 plusOrMinus 1e-6)
                panned.translateY shouldBe (-10.0 plusOrMinus 1e-6)

                val scaleBefore = onEdt { canvas.renderingTransform.scaleX }
                onEdt {
                    canvas.dispatchEvent(
                        MouseWheelEvent(
                            canvas,
                            MouseEvent.MOUSE_WHEEL,
                            0L,
                            InputEvent.CTRL_DOWN_MASK,
                            200,
                            150,
                            0,
                            false,
                            MouseWheelEvent.WHEEL_UNIT_SCROLL,
                            1,
                            -1,
                        ),
                    )
                }
                onEdt { canvas.renderingTransform.scaleX } shouldBe (scaleBefore * PREVIEW_ZOOM_STEP plusOrMinus 1e-6)
            } finally {
                // The zoom above starts an asynchronous re-render; dispose must not race it from the test thread.
                onEdt { canvas.dispose() }
            }
        }

        test("double-click calls fit") {
            val f = Fixture()
            f.mouse(MouseEvent.MOUSE_CLICKED, 10, 10, clicks = 2)
            f.fitCalls shouldBe 1
        }

        test("Home and Ctrl/Cmd+0 are bound to fit while the component is focused") {
            val panel = javax.swing.JPanel()
            var fits = 0
            installViewKeys(component = panel) { fits++ }
            val inputMap = panel.getInputMap(javax.swing.JComponent.WHEN_FOCUSED)
            val keys =
                listOf(
                    javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_HOME, 0),
                    javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_0, previewMenuMask()),
                )
            keys.forEach { key ->
                val id = inputMap.get(key)
                id shouldNotBe null
                panel.actionMap.get(id).actionPerformed(null)
            }
            fits shouldBe 2
        }

        test("reapplyAfterResize re-applies 1:1 only for ActualSize and otherwise clamps") {
            var actual = 0
            var clamp = 0
            PreviewLastView.entries.forEach { view ->
                reapplyAfterResize(lastView = view, actualSize = { actual++ }, clamp = { clamp++ })
            }
            actual shouldBe 1
            clamp shouldBe 2
        }

        test("the real canvas clamps a far drag, and 1:1 and center work through the shared path") {
            System.setProperty("java.awt.headless", "true")
            val rendered = CountDownLatch(1)
            val canvas = newCanvas()
            onEdt {
                canvas.addGVTTreeRendererListener(
                    object : GVTTreeRendererAdapter() {
                        override fun gvtRenderingCompleted(e: GVTTreeRendererEvent) = rendered.countDown()
                    },
                )
            }
            val svg =
                """<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100">""" +
                    """<rect x="10" y="10" width="180" height="80" fill="#1d2b4f"/></svg>"""
            try {
                onEdt { canvas.setSVGDocument(parseSvg(svg)) }
                rendered.await(RENDER_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                val nav = canvas.getClientProperty(PREVIEW_NAV_KEY) as PreviewNavigation

                onEdt { nav.setTransform(AffineTransform.getTranslateInstance(1e6, -1e6)) }
                val total = onEdt { canvas.viewBoxTransform }
                val shown =
                    total
                        .createTransformedShape(
                            java.awt.geom.Rectangle2D
                                .Double(0.0, 0.0, 200.0, 100.0),
                        ).bounds2D
                shown.minX shouldBe (400.0 - 100.0 plusOrMinus 1e-6)
                shown.maxY shouldBe (96.0 plusOrMinus 1e-6)

                onEdt { nav.actualSize() }
                val actual = onEdt { canvas.viewBoxTransform }
                actual.scaleX shouldBe (1.0 plusOrMinus 1e-9)
                val c = actual.transform(Point2D.Double(100.0, 50.0), null)
                c.x shouldBe (200.0 plusOrMinus 1e-6)
                c.y shouldBe (150.0 plusOrMinus 1e-6)

                onEdt { nav.setTransform(pannedTransform(current = nav.transform(), dx = 20.0, dy = 10.0)) }
                onEdt { nav.center() }
                val centered = onEdt { canvas.viewBoxTransform }
                centered.scaleX shouldBe (1.0 plusOrMinus 1e-9)
                val cc = centered.transform(Point2D.Double(100.0, 50.0), null)
                cc.x shouldBe (200.0 plusOrMinus 1e-6)
                cc.y shouldBe (150.0 plusOrMinus 1e-6)
            } finally {
                onEdt { canvas.dispose() }
            }
        }

        test("a panned view survives swapping in a new document through setSVGDocument") {
            System.setProperty("java.awt.headless", "true")
            val canvas = newCanvas()

            fun svg(color: String) =
                """<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100">""" +
                    """<rect x="10" y="10" width="180" height="80" fill="$color"/></svg>"""

            fun load(color: String) {
                val rendered = CountDownLatch(1)
                // A rendering of the previous document may still be in flight (setTransform starts one), so a
                // completed rendering only counts once the tree of the new document has been built.
                var built = false
                val buildListener =
                    object : GVTTreeBuilderAdapter() {
                        override fun gvtBuildCompleted(e: GVTTreeBuilderEvent) {
                            built = true
                        }
                    }
                val renderListener =
                    object : GVTTreeRendererAdapter() {
                        override fun gvtRenderingCompleted(e: GVTTreeRendererEvent) {
                            if (built) rendered.countDown()
                        }
                    }
                onEdt {
                    canvas.addGVTTreeBuilderListener(buildListener)
                    canvas.addGVTTreeRendererListener(renderListener)
                    canvas.setSVGDocument(parseSvg(svg(color)))
                }
                rendered.await(RENDER_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                onEdt {
                    canvas.removeGVTTreeBuilderListener(buildListener)
                    canvas.removeGVTTreeRendererListener(renderListener)
                }
                // the settle step is posted via invokeLater after the render
                onEdt { }
                onEdt { }
            }
            try {
                load("#1d2b4f")
                val nav = canvas.getClientProperty(PREVIEW_NAV_KEY) as PreviewNavigation
                onEdt { nav.setTransform(AffineTransform.getTranslateInstance(30.0, -10.0)) }
                load("#aa0000")
                onEdt { canvas.renderingTransform.translateX } shouldBe (30.0 plusOrMinus 1e-6)
                onEdt { canvas.renderingTransform.translateY } shouldBe (-10.0 plusOrMinus 1e-6)
                // after "fit" the next document is fitted again
                onEdt { nav.fit() }
                load("#00aa00")
                onEdt { canvas.renderingTransform.translateX } shouldBe (0.0 plusOrMinus 1e-6)
            } finally {
                onEdt { canvas.dispose() }
            }
        }

        test("another view starts fitted although the same view keeps the zoom") {
            System.setProperty("java.awt.headless", "true")
            val canvas = newCanvas()

            fun svg(color: String) =
                """<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100">""" +
                    """<rect x="10" y="10" width="180" height="80" fill="$color"/></svg>"""

            fun load(
                color: String,
                otherView: Boolean,
            ) {
                val rendered = CountDownLatch(1)
                var built = false
                val buildListener =
                    object : GVTTreeBuilderAdapter() {
                        override fun gvtBuildCompleted(e: GVTTreeBuilderEvent) {
                            built = true
                        }
                    }
                val renderListener =
                    object : GVTTreeRendererAdapter() {
                        override fun gvtRenderingCompleted(e: GVTTreeRendererEvent) {
                            if (built) rendered.countDown()
                        }
                    }
                onEdt {
                    canvas.addGVTTreeBuilderListener(buildListener)
                    canvas.addGVTTreeRendererListener(renderListener)
                    if (otherView) (canvas.getClientProperty(PREVIEW_NAV_KEY) as PreviewNavigation).fitNextDocument()
                    canvas.setSVGDocument(parseSvg(svg(color)))
                }
                rendered.await(RENDER_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                onEdt {
                    canvas.removeGVTTreeBuilderListener(buildListener)
                    canvas.removeGVTTreeRendererListener(renderListener)
                }
                onEdt { }
                onEdt { }
            }
            try {
                load(color = "#1d2b4f", otherView = false)
                val nav = canvas.getClientProperty(PREVIEW_NAV_KEY) as PreviewNavigation
                onEdt { nav.setTransform(AffineTransform.getTranslateInstance(30.0, -10.0)) }
                load(color = "#aa0000", otherView = false)
                onEdt { canvas.renderingTransform.translateX } shouldBe (30.0 plusOrMinus 1e-6)
                load(color = "#00aa00", otherView = true)
                onEdt { canvas.renderingTransform.translateX } shouldBe (0.0 plusOrMinus 1e-6)
                onEdt { canvas.renderingTransform.translateY } shouldBe (0.0 plusOrMinus 1e-6)
                // The one-shot flag is used up: a zoom made now survives the next document of this view.
                onEdt { nav.setTransform(AffineTransform.getTranslateInstance(20.0, 5.0)) }
                load(color = "#123456", otherView = false)
                onEdt { canvas.renderingTransform.translateX } shouldBe (20.0 plusOrMinus 1e-6)
            } finally {
                onEdt { canvas.dispose() }
            }
        }
    })
