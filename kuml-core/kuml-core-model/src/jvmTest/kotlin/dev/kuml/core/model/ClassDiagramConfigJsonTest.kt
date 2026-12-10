package dev.kuml.core.model

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0016: `showInheritedMembers` is a backward compatible JSON field. */
class ClassDiagramConfigJsonTest :
    FunSpec({
        val serializer = ClassDiagramConfig.serializer()

        test("old JSON without the field reads as false") {
            val old = """{"showAttributes":true,"showOperations":true,"showVisibility":true}"""
            Json.decodeFromString(serializer, old).showInheritedMembers shouldBe false
        }

        test("false serializes byte-identical to the old format, even with encodeDefaults") {
            val json = Json { encodeDefaults = true }
            val text = json.encodeToString(serializer, ClassDiagramConfig())
            text shouldNotContain "showInheritedMembers"
            Json.encodeToString(serializer, ClassDiagramConfig()) shouldNotContain "showInheritedMembers"
        }

        test("true is written and round-trips") {
            val config = ClassDiagramConfig(showInheritedMembers = true)
            val text = Json.encodeToString(serializer, config)
            text shouldContain "\"showInheritedMembers\":true"
            Json.decodeFromString(serializer, text) shouldBe config
        }
    })
