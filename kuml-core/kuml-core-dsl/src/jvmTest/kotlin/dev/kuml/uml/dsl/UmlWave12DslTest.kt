package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.compositeStructureDiagram
import dev.kuml.uml.MAX_MULTIPLICITY_SYMBOL_LENGTH
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.Visibility
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.uml.multiplicityLabel
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0026 (symbolic multiplicity) and UML-0032 (unspecified visibility) in the DSL and its printers. */
class UmlWave12DslTest :
    FunSpec(body = {
        test("parser table: symbolic bounds") {
            parseMultiplicity("0..k") shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k")
            parseMultiplicity("n+1") shouldBe Multiplicity(lower = 0, upper = null, lowerSymbol = "n+1", upperSymbol = "n+1")
            parseMultiplicity("k..*") shouldBe Multiplicity(lower = 0, upper = null, lowerSymbol = "k")
            parseMultiplicity("k..m") shouldBe Multiplicity(lower = 0, upper = null, lowerSymbol = "k", upperSymbol = "m")
            parseMultiplicity("k") shouldBe Multiplicity(lower = 0, upper = null, lowerSymbol = "k", upperSymbol = "k")
            parseMultiplicity("2..k") shouldBe Multiplicity(lower = 2, upper = null, upperSymbol = "k")
            parseMultiplicity("k..5") shouldBe Multiplicity(lower = 0, upper = 5, lowerSymbol = "k")
            parseMultiplicity(" 0 .. k ") shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k")
        }

        test("parser table: numeric forms are unchanged") {
            parseMultiplicity("1") shouldBe Multiplicity(lower = 1, upper = 1)
            parseMultiplicity("0..1") shouldBe Multiplicity(lower = 0, upper = 1)
            parseMultiplicity("0..*") shouldBe Multiplicity(lower = 0, upper = null)
            parseMultiplicity("1..*") shouldBe Multiplicity(lower = 1, upper = null)
            parseMultiplicity("3") shouldBe Multiplicity(lower = 3, upper = 3)
            parseMultiplicity("2..5") shouldBe Multiplicity(lower = 2, upper = 5)
            parseMultiplicity("*").starShorthand shouldBe true
            parseMultiplicity("0..*").starShorthand shouldBe false
            parseMultiplicity("k..*").starShorthand shouldBe false
            parseMultiplicity("0..k").lowerSymbol shouldBe null
        }

        test("parser table: errors") {
            listOf(
                "",
                "  ",
                "..k",
                "k..",
                "a..b..c",
                "a[",
                "{a}",
                "a\nb",
                "a\u0001b",
                "x".repeat(MAX_MULTIPLICITY_SYMBOL_LENGTH + 1),
                "*..k",
                "0..k[",
                "0..*..3",
            ).forEach { spec -> shouldThrow<IllegalArgumentException> { parseMultiplicity(spec) } }
        }

        test("a pure number is never a symbol, also over the constructor") {
            shouldThrow<IllegalArgumentException> { Multiplicity(lowerSymbol = "3") }
        }

        test("label of a parsed symbol parses back to the same multiplicity") {
            listOf("0..k", "n+1", "k..*", "k..m", "k", "k..k", "2..k", "k..5", "*", "0..*", "1..*", "1", "0..1", "2..5").forEach { spec ->
                val parsed = parseMultiplicity(spec)
                val label = multiplicityLabel(multiplicity = parsed, explicit = true)!!
                val reparsed = parseMultiplicity(label)
                reparsed shouldBe parsed
                reparsed.starShorthand shouldBe parsed.starShorthand
            }
        }

        test("the finding's minimal example: part with a symbolic multiplicity and an unspecified visibility") {
            val diagram =
                compositeStructureDiagram(name = "d") {
                    classOf(name = "Bag") {
                        templateParameter(name = "k")
                        part(name = "items", type = "Item", multiplicity = "0..k")
                        attribute(name = "a", type = "Int", visibility = Visibility.PUBLIC)
                        attribute(name = "b", type = "Int", visibility = Visibility.UNSPECIFIED)
                        attribute(name = "c", type = "Int", multiplicity = "n+1")
                        attribute(name = "d", type = "Int")
                    }
                }
            val bag = diagram.elements.filterIsInstance<UmlClass>().single()
            bag.parts.single().multiplicity shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k")
            bag.attributes.map { it.visibility } shouldBe
                listOf(Visibility.PUBLIC, Visibility.UNSPECIFIED, Visibility.PRIVATE, Visibility.PRIVATE)
            bag.attributes[2].multiplicity.lowerSymbol shouldBe "n+1"
            bag.attributes[3].multiplicity shouldBe Multiplicity()
        }

        test("overloads without a multiplicity stay unambiguous") {
            val diagram =
                classDiagram(name = "d") {
                    val other = classOf(name = "Other")
                    classOf(name = "A") {
                        attribute(name = "x", type = "Int")
                        attribute(name = "y", type = other)
                        attribute(name = "z", type = other, multiplicity = "0..k")
                        attribute(name = "w", type = "Int", visibility = Visibility.PROTECTED, multiplicity = "k..*")
                    }
                }
            val a = diagram.elements.filterIsInstance<UmlClass>().first { it.name == "A" }
            a.attributes.map { it.multiplicity.upperSymbol } shouldBe listOf(null, null, "k", null)
            a.attributes[3].multiplicity.lowerSymbol shouldBe "k"
            a.attributes[3].visibility shouldBe Visibility.PROTECTED
        }

        test("association ends accept symbols") {
            val diagram =
                classDiagram(name = "d") {
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    association(source = a, target = b) {
                        source { multiplicity("1") }
                        target { multiplicity("0..k") }
                    }
                }
            diagram.elements
                .filterIsInstance<UmlAssociation>()
                .single()
                .ends[1]
                .multiplicity shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k")
        }

        test("both printers emit symbols and the unspecified visibility") {
            val diagram =
                classDiagram(name = "d") {
                    classOf(name = "A") {
                        attribute(name = "a", type = "Int", visibility = Visibility.UNSPECIFIED, multiplicity = "0..k")
                        operation(name = "op") { visibility = Visibility.UNSPECIFIED }
                    }
                }
            listOf(UmlModelDslPrinter.print(diagram), InterpreterUmlModelDslPrinter.print(diagram)).forEach { printed ->
                printed shouldContain "parseMultiplicity(\"0..k\")"
                printed shouldContain "visibility = Visibility.UNSPECIFIED"
            }
        }
    })
