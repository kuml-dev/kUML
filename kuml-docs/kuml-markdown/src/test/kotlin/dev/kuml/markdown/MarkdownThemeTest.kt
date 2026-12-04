package dev.kuml.markdown

import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

class MarkdownThemeTest :
    FunSpec({

        val input = "```kuml\nclassDiagram(name = \"m\") { classOf(name = \"A\") }\n```"

        fun render(themeName: String?): String =
            MarkdownProcessor().process(input = input, mode = MarkdownOutputMode.InlineSvg, themeName = themeName).output

        test("the default theme is kuml") {
            render(null) shouldContain "theme: kUML"
        }

        test("plain can still be chosen") {
            render("plain") shouldContain "theme: Plain"
        }

        test("an unknown theme fails with its name") {
            shouldThrow<ScriptEvaluationException> { render("nope") }.message!! shouldContain "nope"
        }
    })
