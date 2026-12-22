package dev.kuml.ui.layout

import java.io.File
import kotlin.test.Test

class LoginDumpTest {
    @Test
    fun writesLoginDump() {
        val text = UiLayoutDump.toText(UiLayout.layout(model = loginModel()))
        val dir = File("build/sample-output")
        dir.mkdirs()
        File(dir, "ui-layout-login.txt").writeText(text)
        println(text)
    }
}
