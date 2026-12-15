package dev.kuml.io.xmi

import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class OmgXmiEscapingTest :
    FunSpec({
        val nasty = "a<b>&c\"d'e\nf\tg\rh]]>i 😀 ü"

        test("names and bodies survive a parse unchanged") {
            val result = export(UmlClass(id = "A", name = nasty), UmlComment(id = "c", body = nasty), name = nasty)
            val doc = parse(result.xml)
            doc.ofType("uml:Class").single().getAttribute("name") shouldBe nasty
            doc.ofType("uml:Model").single().getAttribute("name") shouldBe nasty
            doc
                .ofType("uml:Comment")
                .single()
                .child("body")
                .textContent shouldBe nasty
            result.xml shouldContain "&#10;"
        }

        test("characters XML cannot hold become U+FFFD with a warning") {
            val bad = "x\u0000\u0001￾\uD800y"
            val result = export(UmlClass(id = "A", name = bad), UmlComment(id = "c", body = bad))
            val doc = parse(result.xml)
            val expected = "x����y"
            doc.ofType("uml:Class").single().getAttribute("name") shouldBe expected
            doc
                .ofType("uml:Comment")
                .single()
                .child("body")
                .textContent shouldBe expected
            result.warnings shouldContain "4 invalid XML character(s) in comment 'c' replaced by U+FFFD"
            result.warnings.size shouldBe 2
        }

        test("injection attempts stay text") {
            val attack = "\"/><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><a b=\"&e;"
            val result = export(UmlClass(id = attack, name = attack), UmlComment(id = "c", body = "</body><evil/>"))
            val doc = parse(result.xml)
            doc.ofType("uml:Class").single().getAttribute("name") shouldBe attack
            doc.getElementsByTagName("evil").length shouldBe 0
        }
    })
