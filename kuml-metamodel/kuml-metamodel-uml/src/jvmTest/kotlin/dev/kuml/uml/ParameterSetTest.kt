package dev.kuml.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ParameterSetChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML conformance wave 31: parameter sets and methods of operations (UML-0050, UML-0048). */
class ParameterSetTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }
        val int = UmlTypeRef(name = "Int")

        fun param(name: String) = UmlParameter(id = "op.$name", name = name, type = int)

        fun op(
            sets: List<UmlParameterSet> = emptyList(),
            methods: List<String> = emptyList(),
        ) = UmlOperation(
            id = "op",
            name = "op",
            parameters = listOf(param("a"), param("b")),
            parameterSets = sets,
            methodIds = methods,
        )

        fun codes(vararg elements: KumlElement) = ParameterSetChecks.check(elements.toList()).map { it.code }

        fun owner(operation: UmlOperation) = UmlClass(id = "C", name = "C", operations = listOf(operation))

        test("JSON without the new fields decodes and the defaults are not written") {
            val old = """{"id":"op","name":"op"}"""
            val decoded = json.decodeFromString<UmlOperation>(old)
            decoded.parameterSets.shouldBeEmpty()
            decoded.methodIds.shouldBeEmpty()
            val text = json.encodeToString(decoded)
            text shouldNotContain "parameterSets"
            text shouldNotContain "methodIds"
        }

        test("a parameter set and methods survive a JSON round trip") {
            val set = UmlParameterSet(id = "op.set-s", name = "s", parameterIds = listOf("op.a"), conditions = listOf("a > 0"))
            val before = KumlDiagram(name = "D", type = DiagramType.CLASS, elements = listOf(owner(op(listOf(set), listOf("sm")))))
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
        }

        test("a valid set and methods on a state machine and an interaction give no finding") {
            val set = UmlParameterSet(id = "s", name = "s", parameterIds = listOf("op.a", "op.b"), conditions = listOf("a > 0"))
            val sm = UmlStateMachine(id = "sm", name = "sm")
            val ia = UmlInteraction(id = "ia", name = "ia")
            codes(owner(op(listOf(set), listOf("sm", "ia"))), sm, ia).shouldBeEmpty()
        }

        test("E025 names a parameter the operation does not own") {
            val set = UmlParameterSet(id = "s", name = "s", parameterIds = listOf("other"))
            codes(owner(op(listOf(set)))) shouldContainExactly listOf("KUML-UML-E025")
        }

        test("E026 a parameter twice in one set, E029 two sets of one name") {
            val dup = UmlParameterSet(id = "s", name = "s", parameterIds = listOf("op.a", "op.a"))
            codes(owner(op(listOf(dup)))) shouldContainExactly listOf("KUML-UML-E026")
            val one = UmlParameterSet(id = "s1", name = "same", parameterIds = listOf("op.a"))
            val two = UmlParameterSet(id = "s2", name = "same", parameterIds = listOf("op.b"))
            codes(owner(op(listOf(one, two)))) shouldContainExactly listOf("KUML-UML-E029")
        }

        test("W020 for an empty set and W021 for a blank condition") {
            val empty = UmlParameterSet(id = "s", name = "s")
            codes(owner(op(listOf(empty)))) shouldContainExactly listOf("KUML-UML-W020")
            val blank = UmlParameterSet(id = "s", name = "s", parameterIds = listOf("op.a"), conditions = listOf(" "))
            codes(owner(op(listOf(blank)))) shouldContainExactly listOf("KUML-UML-W021")
        }

        test("E027 a method that is no element, E028 a method that is no behavior") {
            codes(owner(op(methods = listOf("missing")))) shouldContainExactly listOf("KUML-UML-E027")
            val other = UmlClass(id = "K", name = "K")
            val findings = ParameterSetChecks.check(listOf(owner(op(methods = listOf("K"))), other))
            findings.map { it.code } shouldContainExactly listOf("KUML-UML-E028")
            findings.single().message shouldContain "neither a state machine nor an interaction"
        }

        test("operations inside packages and nested components are found") {
            val set = UmlParameterSet(id = "s", name = "s", parameterIds = listOf("nope"))
            val inner = UmlComponent(id = "In", name = "In", operations = listOf(op(listOf(set))))
            val outer = UmlComponent(id = "Out", name = "Out", nestedComponents = listOf(inner))
            codes(UmlPackage(id = "p", name = "p", members = listOf(outer))) shouldContainExactly listOf("KUML-UML-E025")
        }

        test("equal set names in different operations are allowed") {
            val a =
                UmlOperation(
                    id = "o1",
                    name = "o1",
                    parameterSets = listOf(UmlParameterSet(id = "s1", name = "s", parameterIds = listOf("p"))),
                    parameters = listOf(UmlParameter(id = "p", name = "p", type = int)),
                )
            val b =
                UmlOperation(
                    id = "o2",
                    name = "o2",
                    parameterSets = listOf(UmlParameterSet(id = "s2", name = "s", parameterIds = listOf("q"))),
                    parameters = listOf(UmlParameter(id = "q", name = "q", type = int)),
                )
            codes(UmlClass(id = "C", name = "C", operations = listOf(a, b))).shouldBeEmpty()
        }
    })
