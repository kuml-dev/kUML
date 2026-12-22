package dev.kuml.io.svg.ui

import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.ui.Device
import dev.kuml.ui.UiModel
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test

/** Writes the visual evidence (SVG + 1200 px PNG) of the reference screens and checks the SVG with a real DOM parser. */
class UiSvgSamplesTest {
    private val dir: Path = Paths.get(System.getProperty("user.dir")).resolve("build/sample-output/ui")

    private fun write(
        name: String,
        svg: String,
    ) {
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("$name.svg"), svg)
        val png = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = 1200))
        Files.write(dir.resolve("$name.png"), png)
        println("[sample-output] ${dir.resolve("$name.svg")} (+ .png)")
    }

    private fun dom(svg: String) {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        f.newDocumentBuilder().parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))
    }

    private fun sample(
        prefix: String,
        model: UiModel,
        pick: String? = null,
    ) {
        val res = render(model = model).second
        for (s in res.screens) {
            if (pick != null && s.screenId != pick) continue
            dom(s.svg)
            write(name = "$prefix-${s.screenId}", svg = s.svg)
            for (d in s.dialogs) dom(d.svg)
        }
    }

    @Test
    fun referenceScreensAreWrittenAndParse() {
        sample(prefix = "login", model = loginModel(), pick = "anmelden")
        sample(prefix = "list", model = listModel())
        sample(prefix = "detail", model = detailModel())
        sample(prefix = "form", model = formModel())
        sample(prefix = "dashboard", model = dashboardModel())
        sample(prefix = "states", model = statesModel())
        sample(prefix = "login-phone", model = loginModel(device = Device.Phone, emailError = "Ungültige Adresse"), pick = "anmelden")
        sample(prefix = "login-dialog-open", model = loginModel(openDialog = true), pick = "anmelden")
        Files.exists(dir.resolve("login-anmelden.png")) shouldBe true
    }

    @Test
    fun everyFixtureParsesWithTheJvmDom() {
        for (m in listOf(kitchenSink(), kitchenSink(Device.Phone), evilModel(), overflowModel())) {
            for (svg in render(model = m).second.allSvgs()) dom(svg)
        }
    }
}
