package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiModel
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.contentModel

/** The print of a one-screen model without the `ui(...)` and `screen(...)` frame, dedented. */
internal fun bodyOf(model: UiModel): String {
    val lines = UiDslPrinter.print(model = model).trimEnd('\n').split('\n')
    require(lines.size >= 4 && lines[1].trim().startsWith("screen(") && lines[1].trimEnd().endsWith("{")) {
        "Not a one-screen print:\n${lines.joinToString("\n")}"
    }
    return lines.drop(n = 2).dropLast(n = 2).joinToString(separator = "") { it.removePrefix("        ") + "\n" }
}

/** Prints [block] as the content of a one-screen model (the short form) and returns just the content lines. */
internal fun printedContent(block: ContentScope.() -> Unit): String = bodyOf(model = contentModel(block = block))

/** A fixture for one building block: the script that builds it and the exact text the printer must give. */
internal class BlockFixture(
    val name: String,
    val expected: String,
    val build: ContentScope.() -> Unit,
)
