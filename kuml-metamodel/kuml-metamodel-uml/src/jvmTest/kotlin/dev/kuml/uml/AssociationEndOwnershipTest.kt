package dev.kuml.uml

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

class AssociationEndOwnershipTest :
    FunSpec(body = {
        test("ends are association-owned by default") {
            UmlAssociationEnd(typeId = "A").ownedByClassifier shouldBe false
        }

        test("JSON without the field loads, the flag survives a round trip, false is omitted") {
            Json.decodeFromString<UmlAssociationEnd>("""{"typeId":"A"}""").ownedByClassifier shouldBe false

            val owned = UmlAssociationEnd(typeId = "A", ownedByClassifier = true)
            Json.decodeFromString<UmlAssociationEnd>(Json.encodeToString(UmlAssociationEnd.serializer(), owned)) shouldBe owned

            Json.encodeToString(UmlAssociationEnd.serializer(), UmlAssociationEnd(typeId = "A")) shouldNotContain "ownedByClassifier"
        }
    })
