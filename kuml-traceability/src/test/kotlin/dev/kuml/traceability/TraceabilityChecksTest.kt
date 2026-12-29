package dev.kuml.traceability

import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.dsl.sysml2Model
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private fun check(model: Sysml2Model): List<TraceabilityFinding> = TraceabilityChecks.check(model = model)

private fun List<TraceabilityFinding>.codes(): List<String> = map { it.rule.id }

private fun List<TraceabilityFinding>.of(id: String): List<String> = filter { it.rule.id == id }.map { it.elementId }

/** One requirement with every link and one without any. */
private fun linkedAndBare(source: String = ""): Sysml2Model =
    sysml2Model(name = "M") {
        val a = requirementDef(name = "A", source = "Law")
        val b = requirementDef(name = "B", source = source)
        val car = partDef(name = "Car")
        val t = testCaseDef(name = "T")
        reqDiagram(name = "d") {
            include(b)
            satisfy(source = car, requirement = a)
            verify(source = t, requirement = a)
        }
    }

class TraceabilityChecksTest :
    FunSpec({
        test("601, 602 and 603 are reported for the bare requirement only") {
            val findings = check(linkedAndBare())
            findings.codes() shouldBe listOf("TRACE601", "TRACE602", "TRACE603")
            findings.map { it.elementId } shouldBe listOf("B", "B", "B")
        }

        test("603 is not reported when a source is set") {
            check(linkedAndBare(source = "Customer")).codes() shouldBe listOf("TRACE601", "TRACE602")
        }

        test("requirements without any relation give one 600 instead of one warning each") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        requirementDef(name = "A")
                        requirementDef(name = "B")
                    },
                )
            findings.codes() shouldBe listOf("TRACE600")
            findings.single().elementId shouldBe "M"
            findings.single().message shouldContain "2 requirement(s)"
        }

        test("an external stub is exempt from 601, 602 and 603, a missing endpoint of it is still reported") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val ext = externalRequirement(reqId = "R-1", source = "Doc")
                        reqDiagram(name = "d") {
                            include(ext)
                            satisfyById(sourceId = "Nope", requirementId = ext.id)
                        }
                    },
                )
            findings.codes() shouldBe listOf("TRACE604")
        }

        test("an assumption is exempt from 601 and 602 but not from 603") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A", source = "x")
                        requirementDef(name = "Assumed", isAssumption = true)
                        val car = partDef(name = "Car")
                        reqDiagram(name = "d") { satisfy(source = car, requirement = a) }
                    },
                )
            findings.of("TRACE601").shouldBeEmpty()
            findings.of("TRACE602") shouldBe listOf("A")
            findings.of("TRACE603") shouldBe listOf("Assumed")
        }

        test("a container with an existing child requirement is exempt from 601 and 602 but not from 603") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val parent = requirementDef(name = "Parent")
                        val child = requirementDef(name = "Child", source = "x")
                        reqDiagram(name = "d") { contains(parent = parent, child = child) }
                    },
                )
            findings.of("TRACE601") shouldBe listOf("Child")
            findings.of("TRACE602") shouldBe listOf("Child")
            findings.of("TRACE603") shouldBe listOf("Parent")
        }

        test("a contains edge to nothing or to itself does not make a container") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A", source = "x")
                        val b = requirementDef(name = "B", source = "x")
                        reqDiagram(name = "d") {
                            containsById(parentRequirementId = a.id, childRequirementId = "Nope")
                            containsById(parentRequirementId = b.id, childRequirementId = b.id)
                        }
                    },
                )
            findings.of("TRACE601") shouldBe listOf("A", "B")
            findings.of("TRACE604") shouldHaveSize 1
        }

        test("both members of a contains cycle count as containers") {
            check(
                sysml2Model(name = "M") {
                    val a = requirementDef(name = "A", source = "x")
                    val b = requirementDef(name = "B", source = "x")
                    reqDiagram(name = "d") {
                        contains(parent = a, child = b)
                        contains(parent = b, child = a)
                    }
                },
            ).shouldBeEmpty()
        }

        test("only stubs and assumptions without relations give no 600") {
            check(
                sysml2Model(name = "M") {
                    externalRequirement(reqId = "R-1", source = "Doc")
                    requirementDef(name = "A", isAssumption = true, source = "x")
                },
            ).shouldBeEmpty()
        }

        test("links are not inherited over derive, copy or specialisation") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val base = requirementDef(name = "Base", source = "x", text = "t")
                        val derived = requirementDef(name = "Derived", source = "x")
                        val copy = requirementDef(name = "Copy", source = "x", text = "t")
                        requirementDef(name = "Special", source = "x", specializesId = "Base")
                        val car = partDef(name = "Car")
                        reqDiagram(name = "d") {
                            satisfy(source = car, requirement = base)
                            derive(source = derived, target = base)
                            copy(source = copy, target = base)
                        }
                    },
                )
            findings.of("TRACE601") shouldContainAll listOf("Derived", "Copy", "Special")
        }

        test("unresolved links give 604 and no 601 or 602") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A", source = "x")
                        reqDiagram(name = "d") {
                            satisfyById(sourceId = "NoPart", requirementId = a.id)
                            verifyById(sourceId = "NoTest", requirementId = a.id)
                        }
                    },
                )
            findings.codes() shouldBe listOf("TRACE604", "TRACE604")
            findings.map { it.relation } shouldBe listOf("satisfy", "verify")
            findings.first().endpoints shouldBe listOf("NoPart", "A")
        }

        test("604 covers subjectRef and specialisation") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A", source = "x", subjectRef = "NoSubject", specializesId = "NoBase")
                        val car = partDef(name = "Car")
                        reqDiagram(name = "d") { satisfy(source = car, requirement = a) }
                    },
                )
            findings.filter { it.rule == TraceabilityRule.MISSING_ENDPOINT }.map { it.relation }.toSet() shouldBe
                setOf("subjectRef", "specializes")
        }

        test("relations spread over two requirement diagrams are all read") {
            check(
                sysml2Model(name = "M") {
                    val a = requirementDef(name = "A", source = "x")
                    val car = partDef(name = "Car")
                    val t = testCaseDef(name = "T")
                    bdd(name = "first") { include(car) }
                    reqDiagram(name = "one") { satisfy(source = car, requirement = a) }
                    reqDiagram(name = "two") { verify(source = t, requirement = a) }
                },
            ).shouldBeEmpty()
        }

        fun conflicting(copy: Boolean): Sysml2Model =
            sysml2Model(name = "M") {
                val a = requirementDef(name = "A", reqId = "R-1", text = "start", source = "x")
                val b = requirementDef(name = "B", reqId = "R-1", text = "stop", source = "x")
                val car = partDef(name = "Car")
                val t = testCaseDef(name = "T")
                reqDiagram(name = "one") {
                    satisfy(source = car, requirement = a)
                    satisfy(source = car, requirement = b)
                    verify(source = t, requirement = a)
                    verify(source = t, requirement = b)
                }
                reqDiagram(name = "two") { if (copy) copy(source = a, target = b) }
            }

        test("218 is evaluated over all diagrams") {
            val findings = check(conflicting(copy = false))
            findings.codes() shouldBe listOf("REQUC218")
            findings.single().elementId shouldBe "B"
        }

        test("a copy pair is skipped only if the caller reports 202 for its diagram") {
            val model = conflicting(copy = true)
            val (one, two) = model.diagrams.filterIsInstance<ReqDiagram>()
            TraceabilityChecks.check(model = model).codes() shouldBe listOf("REQUC218")
            TraceabilityChecks.check(model = model, copyCheckedDiagram = one).codes() shouldBe listOf("REQUC218")
            TraceabilityChecks.check(model = model, copyCheckedDiagram = two).shouldBeEmpty()
        }

        test("218 is reported without any requirement diagram") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        requirementDef(name = "A", reqId = "R-1", text = "start")
                        requirementDef(name = "B", reqId = "R-1", text = "stop")
                    },
                )
            findings.codes() shouldBe listOf("TRACE600", "REQUC218")
        }

        test("a model without requirements gives nothing") {
            check(
                sysml2Model(name = "M") {
                    val car = partDef(name = "Car")
                    bdd(name = "d") { include(car) }
                },
            ).shouldBeEmpty()
        }

        test("a relation to nothing is reported in a model without requirements") {
            check(
                sysml2Model(name = "M") {
                    reqDiagram(name = "d") { satisfyById(sourceId = "X", requirementId = "Y") }
                },
            ).codes() shouldBe listOf("TRACE604")
        }

        test("more than 5000 requirements give exactly one 605 instead of an exception") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        repeat(5_001) { requirementDef(name = "R$it") }
                    },
                )
            findings.codes() shouldBe listOf("TRACE605")
            findings.single().message shouldContain "5000"
        }

        test("more than 1000 findings are cut to 1000 with a final 606 that counts the rest") {
            val findings =
                check(
                    sysml2Model(name = "M") {
                        val first = requirementDef(name = "R0")
                        repeat(399) { requirementDef(name = "R${it + 1}") }
                        val car = partDef(name = "Car")
                        reqDiagram(name = "d") { satisfy(source = car, requirement = first) }
                    },
                )
            findings shouldHaveSize 1_000
            findings.last().rule shouldBe TraceabilityRule.TRUNCATED
            // 400 requirements with three findings each, minus the one satisfy link.
            findings.last().message shouldContain "${400 * 3 - 1 - 999} further"
        }

        test("over-long names and control or bidi characters are cleaned") {
            val name = "a\u202Eb\u0007c" + "x".repeat(194) + "\uD83D\uDE00" + "y".repeat(500)
            val findings =
                check(
                    sysml2Model(name = "M\u202E") {
                        val a = requirementDef(name = name, reqId = "r".repeat(1_000), text = "one")
                        requirementDef(name = "B", reqId = "r".repeat(1_000), text = "two")
                        requirementDef(name = "C", reqId = "r".repeat(1_000) + "z", text = "three")
                        reqDiagram(name = "d") { satisfyById(sourceId = "n".repeat(5_000), requirementId = a.id) }
                    },
                )
            findings.of("REQUC218") shouldHaveSize 1
            for (f in findings) {
                for (text in listOf(f.elementId, f.message, f.hint)) {
                    text.none { it == '\u202E' || it == '\u0007' } shouldBe true
                    text.indices.none {
                        text[it].isHighSurrogate() && (it + 1 == text.length || !text[it + 1].isLowSurrogate())
                    } shouldBe true
                }
                (f.elementId.length <= 200) shouldBe true
                (f.message.length <= 1_000) shouldBe true
            }
            findings.size shouldBeGreaterThan 3
        }

        test("the result does not depend on the declaration order") {
            fun model(reversed: Boolean): Sysml2Model =
                sysml2Model(name = "M") {
                    val names = listOf("A", "B", "C").let { if (reversed) it.reversed() else it }
                    names.forEach { requirementDef(name = it, reqId = "R-1", text = "text $it") }
                    val car = partDef(name = "Car")
                    reqDiagram(name = "d") { names.forEach { satisfyById(sourceId = car.id, requirementId = it) } }
                }
            check(model(reversed = true)) shouldBe check(model(reversed = false))
        }

        test("no finding and no title claims a test result") {
            val forbidden = Regex("verified|passed|tested", RegexOption.IGNORE_CASE)
            val findings =
                check(linkedAndBare()) +
                    check(sysml2Model(name = "M") { requirementDef(name = "A") }) +
                    check(sysml2Model(name = "M") { repeat(5_001) { requirementDef(name = "R$it") } })
            val texts = findings.flatMap { listOf(it.message, it.hint) } + TraceabilityRule.entries.map { it.title }
            texts.filter { forbidden.containsMatchIn(it) }.shouldBeEmpty()
        }

        test("601 and 602 agree with the link states of the matrix") {
            val model = linkedAndBare()
            val rows = TraceabilityMatrixBuilder.build(model = model, sha256 = "0", fileName = null).requirements
            val findings = check(model)
            rows.filter { it.satisfaction == LinkState.NONE }.map { it.elementId } shouldContainAll findings.of("TRACE601")
            rows.filter { it.verification == LinkState.NONE }.map { it.elementId } shouldContainAll findings.of("TRACE602")
        }
    })
