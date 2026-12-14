package dev.kuml.uml

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0010/0011/0012: the shared single-line form of attributes, operations and parameters. */
class FeatureDisplayLineTest :
    FunSpec({
        val int = UmlTypeRef(name = "Int")
        val none = UmlTypeRef(name = "")

        fun property(
            name: String,
            type: UmlTypeRef = int,
            visibility: Visibility = Visibility.PRIVATE,
            multiplicity: Multiplicity = Multiplicity(),
            defaultValue: String? = null,
            isReadOnly: Boolean = false,
        ) = UmlProperty(
            id = name,
            name = name,
            type = type,
            visibility = visibility,
            multiplicity = multiplicity,
            defaultValue = defaultValue,
            isReadOnly = isReadOnly,
        )

        test("multiplicity, readOnly and a blank type") {
            property("optional", multiplicity = Multiplicity(lower = 0, upper = 1))
                .displayLine(showVisibility = false) shouldBe "optional: Int [0..1]"
            property("fixed", isReadOnly = true).displayLine(showVisibility = false) shouldBe "fixed: Int {readOnly}"
            property("untyped", type = none).displayLine(showVisibility = false) shouldBe "untyped"
            property("ids", type = UmlTypeRef(name = "Long"), multiplicity = Multiplicity(lower = 1, upper = null))
                .displayLine() shouldBe "- ids: Long [1..*]"
            property("count", type = none, multiplicity = Multiplicity(lower = 0, upper = 1), defaultValue = "3")
                .displayLine(showVisibility = false) shouldBe "count [0..1] = 3"
            property("x", defaultValue = "-5").displayLine() shouldBe "- x: Int = -5"
        }

        test("1..1 is invisible, other fixed bounds are written once") {
            property("a", multiplicity = Multiplicity(lower = 1, upper = 1)).displayLine() shouldBe "- a: Int"
            property("a", multiplicity = Multiplicity(lower = 0, upper = 0)).displayLine() shouldBe "- a: Int [0]"
            property("a", multiplicity = Multiplicity(lower = 2, upper = 2)).displayLine() shouldBe "- a: Int [2]"
        }

        test("a whitespace type is omitted, also with a default") {
            property("a", type = UmlTypeRef(name = "  "), defaultValue = "7").displayLine() shouldBe "- a = 7"
            property("a", type = none, defaultValue = "7").displayLine() shouldBe "- a = 7"
        }

        test("all four visibilities, shown and hidden") {
            val symbols = mapOf(Visibility.PUBLIC to "+", Visibility.PRIVATE to "-", Visibility.PROTECTED to "#", Visibility.PACKAGE to "~")
            symbols.forEach { (visibility, symbol) ->
                property("a", visibility = visibility).displayLine() shouldBe "$symbol a: Int"
                property("a", visibility = visibility).displayLine(showVisibility = false) shouldBe "a: Int"
                UmlOperation(id = "o", name = "o", visibility = visibility).displayLine() shouldBe "$symbol o()"
                UmlOperation(id = "o", name = "o", visibility = visibility).displayLine(showVisibility = false) shouldBe "o()"
            }
        }

        test("order of multiplicity, default and readOnly") {
            property("a", multiplicity = Multiplicity(lower = 0, upper = null), defaultValue = "d", isReadOnly = true)
                .displayLine() shouldBe "- a: Int [0..*] = d {readOnly}"
        }

        test("operations: return parameter filtered, blank return and parameter types omitted") {
            val operation =
                UmlOperation(
                    id = "o",
                    name = "run",
                    parameters =
                        listOf(
                            UmlParameter(id = "p1", name = "a", type = int),
                            UmlParameter(id = "p2", name = "b", type = none),
                            UmlParameter(id = "r", name = "result", type = int, direction = ParameterDirection.RETURN),
                        ),
                    returnType = int,
                )
            operation.displayLine() shouldBe "+ run(a: Int, b): Int"
            operation.displayLine(showVisibility = false) shouldBe "run(a: Int, b): Int"
            operation.copy(returnType = none).displayLine(showVisibility = false) shouldBe "run(a: Int, b)"
            operation.displayLine { it.name } shouldBe "+ run(a, b): Int"
        }

        test("the signature form writes out and inout before the name, in and return nothing") {
            fun parameter(direction: ParameterDirection) = UmlParameter(id = "p", name = "x", type = int, direction = direction)
            parameter(ParameterDirection.IN).signatureLine() shouldBe "x: Int"
            parameter(ParameterDirection.OUT).signatureLine() shouldBe "out x: Int"
            parameter(ParameterDirection.INOUT).signatureLine() shouldBe "inout x: Int"
            parameter(ParameterDirection.RETURN).signatureLine() shouldBe "x: Int"
            // The plain form (activity parameter nodes) stays without a direction.
            parameter(ParameterDirection.OUT).displayLine() shouldBe "x: Int"
        }

        test("an operation line shows the directions of its parameters") {
            val operation =
                UmlOperation(
                    id = "o",
                    name = "split",
                    parameters =
                        listOf(
                            UmlParameter(id = "p1", name = "a", type = int),
                            UmlParameter(id = "p2", name = "b", type = int, direction = ParameterDirection.OUT),
                            UmlParameter(id = "p3", name = "c", type = int, direction = ParameterDirection.INOUT),
                            UmlParameter(id = "r", name = "r", type = int, direction = ParameterDirection.RETURN),
                        ),
                    returnType = int,
                )
            operation.displayLine() shouldBe "+ split(a: Int, out b: Int, inout c: Int): Int"
        }
    })
