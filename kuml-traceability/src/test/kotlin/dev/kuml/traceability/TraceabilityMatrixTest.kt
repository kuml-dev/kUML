package dev.kuml.traceability

import dev.kuml.sysml2.RequirementStatus
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.dsl.sysml2Model
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

private fun report(model: Sysml2Model): TraceabilityReport =
    TraceabilityMatrixBuilder.build(model = model, sha256 = "0".repeat(64), fileName = "m.kuml.kts")

private fun TraceabilityReport.row(id: String): RequirementRow = requirements.single { it.elementId == id }

private fun List<Link>.ids(): List<String> = map { it.target.id }

private fun TraceabilityReport.problemsOf(kind: ProblemKind): List<Problem> = problems.filter { it.kind == kind }

private fun markdown(model: Sysml2Model): String = MarkdownMatrixRenderer.render(report(model))

private fun unescapedPipes(line: String): Int {
    var count = 0
    var backslashes = 0
    for (c in line) {
        if (c == '|' && backslashes % 2 == 0) count++
        backslashes = if (c == '\\') backslashes + 1 else 0
    }
    return count
}

private fun allRelations(): Sysml2Model =
    sysml2Model(name = "All") {
        val parent = requirementDef(name = "Parent", reqId = "R-1", text = "p")
        val child = requirementDef(name = "Child", reqId = "R-2", text = "c", specializesId = "Parent", subjectRef = "Car")
        val master = requirementDef(name = "Master", reqId = "R-3", text = "m")
        val slave = requirementDef(name = "Slave", reqId = "R-4", text = "m")
        val car = partDef(name = "Car")
        val test = testCaseDef(name = "Test")
        bdd(name = "first") { include(car) }
        reqDiagram(name = "one") {
            satisfy(source = car, requirement = child)
            verify(source = test, requirement = child)
            derive(source = child, target = parent)
            contains(parent = parent, child = child)
            refine(source = car, requirement = parent)
            trace(source = test, target = master)
            copy(source = slave, target = master)
        }
        reqDiagram(name = "two") {
            satisfy(source = car, requirement = child)
        }
    }

class TraceabilityMatrixTest :
    FunSpec({
        test("all relations appear with the right direction in both rows") {
            val r = report(allRelations())
            r.row("Child").satisfiedBy.ids() shouldBe listOf("Car")
            r.row("Child").verifiedBy.ids() shouldBe listOf("Test")
            r.row("Child").derivedFrom.ids() shouldBe listOf("Parent")
            r.row("Parent").derives.ids() shouldBe listOf("Child")
            r.row("Parent").contains.ids() shouldBe listOf("Child")
            r.row("Child").containedIn.ids() shouldBe listOf("Parent")
            r.row("Parent").refinedBy.ids() shouldBe listOf("Car")
            r.row("Master").tracedBy.ids() shouldBe listOf("Test")
            r.row("Slave").copies.ids() shouldBe listOf("Master")
            r.row("Master").copiedBy.ids() shouldBe listOf("Slave")
            r.row("Child").specializes.map { it.id } shouldBe listOf("Parent")
            r.row("Parent").specializedBy.map { it.id } shouldBe listOf("Child")
            r.row("Child").subjectRef?.name shouldBe "Car"
            r.problems.shouldBeEmpty()
            r.summary shouldBe Summary(requirements = 4, withSatisfyLink = 1, withVerificationLink = 1, problems = 0)
        }

        test("links are deduplicated over diagrams; a BDD first diagram does not hide requirements") {
            val link = report(allRelations()).row("Child").satisfiedBy.single()
            link.diagrams shouldBe listOf("one", "two")
        }

        test("requirements without any diagram are rows with state NONE") {
            val r = report(sysml2Model(name = "M") { requirementDef(name = "A") })
            r.row("A").satisfaction shouldBe LinkState.NONE
            r.row("A").verification shouldBe LinkState.NONE
        }

        test("same reqId with different text is a conflict, also for copies and empty text") {
            val r =
                report(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A", reqId = "R-1", text = "start")
                        val b = requirementDef(name = "B", reqId = "R-1", text = "stop")
                        requirementDef(name = "C", reqId = "R-2", text = "x")
                        requirementDef(name = "D", reqId = "R-2")
                        reqDiagram(name = "d") {
                            include(a)
                            copy(source = a, target = b)
                        }
                    },
                )
            val conflicts = r.problemsOf(ProblemKind.CONFLICTING_REQUIREMENT_TEXT)
            conflicts.map { it.elementIds } shouldBe listOf(listOf("A", "B"), listOf("C", "D"))
            conflicts.first().diagrams shouldBe listOf("d")
        }

        test("whitespace-only differences and an external stub without text are no conflict") {
            val r =
                report(
                    sysml2Model(name = "M") {
                        requirementDef(name = "A", reqId = "R-1", text = "shall  start\n now")
                        requirementDef(name = "B", reqId = "R-1", text = " shall start now ")
                        requirementDef(name = "C", reqId = "R-2", text = "y")
                        externalRequirement(reqId = "R-2", source = "doc")
                    },
                )
            r.problemsOf(ProblemKind.CONFLICTING_REQUIREMENT_TEXT).shouldBeEmpty()
            r.row("ext:R-2").external shouldBe true
        }

        test("duplicate element ids stay two rows and are reported as ambiguous") {
            val r =
                report(
                    sysml2Model(name = "M") {
                        requirementDef(name = "A", id = "X", text = "one")
                        requirementDef(name = "B", id = "X", text = "two")
                    },
                )
            r.requirements.size shouldBe 2
            r.problemsOf(ProblemKind.DUPLICATE_ELEMENT_ID).single().message shouldContain "ambiguous"
            r.problemsOf(ProblemKind.CONFLICTING_REQUIREMENT_TEXT).size shouldBe 1
        }

        test("a nested part usage resolves as satisfy source and is no duplicate") {
            val r =
                report(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A")
                        partDef(name = "Engine")
                        partDef(name = "Car") { part(name = "engine", typeId = "Engine") }
                        reqDiagram(name = "d") { satisfyById(sourceId = "Car::engine", requirementId = a.id) }
                    },
                )
            r.row("A").satisfaction shouldBe LinkState.LINKED
            r
                .row("A")
                .satisfiedBy
                .single()
                .target.kind shouldBe "PartUsage"
            r.problems.shouldBeEmpty()
        }

        test("dangling endpoints of every relation are visible in JSON and Markdown") {
            val model =
                sysml2Model(name = "M") {
                    val a = requirementDef(name = "A", subjectRef = "noSubject", specializesId = "noGeneral")
                    requirementUsageById(name = "u", definitionId = "noDefinition")
                    reqDiagram(name = "d") {
                        satisfyById(sourceId = "noSat", requirementId = a.id)
                        verifyById(sourceId = a.id, requirementId = "noVer")
                        deriveById(sourceRequirementId = "noDer1", targetRequirementId = "noDer2")
                        containsById(parentRequirementId = "noCon", childRequirementId = a.id)
                        refineById(sourceId = "noRef", requirementId = a.id)
                        traceById(sourceId = a.id, targetId = "noTra")
                        copyById(sourceRequirementId = a.id, targetRequirementId = "noCop")
                    }
                }
            val r = report(model)
            val json = JsonMatrixRenderer.render(r)
            val md = MarkdownMatrixRenderer.render(r)
            val missing =
                listOf(
                    "noSubject",
                    "noGeneral",
                    "noDefinition",
                    "noSat",
                    "noVer",
                    "noDer1",
                    "noDer2",
                    "noCon",
                    "noRef",
                    "noTra",
                    "noCop",
                )
            missing.forEach { id ->
                json shouldContain id
                md.substringAfter("## Problems") shouldContain id
            }
            r.problemsOf(ProblemKind.DANGLING_REFERENCE).size shouldBe 10
            r
                .row("A")
                .satisfiedBy
                .single()
                .target.resolved shouldBe false
            md shouldContain "unresolved: ⚠ missing noSat"
        }

        test("an unresolved source alone is UNRESOLVED and not counted") {
            val r =
                report(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A")
                        reqDiagram(name = "d") {
                            satisfyById(sourceId = "gone", requirementId = a.id)
                            verifyById(sourceId = "gone", requirementId = a.id)
                        }
                    },
                )
            r.row("A").satisfaction shouldBe LinkState.UNRESOLVED
            r.row("A").verification shouldBe LinkState.UNRESOLVED
            r.summary.withSatisfyLink shouldBe 0
            r.summary.withVerificationLink shouldBe 0
        }

        test("endpoints that must be requirements but are not are reported") {
            val r =
                report(
                    sysml2Model(name = "M") {
                        val a = requirementDef(name = "A")
                        val p = partDef(name = "P")
                        val q = partDef(name = "Q")
                        reqDiagram(name = "d") {
                            satisfy(source = a, requirement = a)
                            satisfyById(sourceId = a.id, requirementId = p.id)
                            deriveById(sourceRequirementId = p.id, targetRequirementId = q.id)
                            trace(source = p, target = q)
                            trace(source = a, target = p)
                        }
                    },
                )
            r.problemsOf(ProblemKind.UNEXPECTED_ENDPOINT_KIND).map { it.relation } shouldBe listOf("satisfy", "derive", "trace")
        }

        test("output is deterministic and independent of declaration order") {
            fun model(reversed: Boolean) =
                sysml2Model(name = "M") {
                    val ids = listOf("R-10", "R-2", "")
                    (if (reversed) ids.reversed() else ids).forEach { requirementDef(name = "n$it", reqId = it) }
                    reqDiagram(name = "d") {
                        val sources = listOf("g1", "g2")
                        (if (reversed) sources.reversed() else sources).forEach { satisfyById(sourceId = it, requirementId = "nR-2") }
                    }
                }
            val first = report(model(false))
            first.requirements.map { it.reqId } shouldBe listOf("R-2", "R-10", "")
            report(model(true)) shouldBe first
            markdown(model(false)) shouldBe markdown(model(false))
        }

        test("user strings cannot inject Markdown or break table rows") {
            val hostile = "a|b\n<img src=x> ![x](http://evil.test) %%hidden%% `code` \u202Ebidi\u2028 www.evil.test \\| \u001B[31m"
            val md =
                markdown(
                    sysml2Model(name = "M $hostile") {
                        val a = requirementDef(name = hostile, id = hostile, reqId = hostile, text = hostile, source = hostile)
                        reqDiagram(name = hostile) { satisfyById(sourceId = hostile + "x", requirementId = a.id) }
                    },
                )
            // Without the backslash-escaped pairs no active syntax may be left.
            val active = md.replace(Regex("""\\."""), "")
            active shouldNotContain "<"
            active shouldNotContain "!["
            active shouldNotContain "%%"
            active shouldNotContain "`"
            md shouldNotContain "http://"
            md shouldNotContain "www.evil"
            md shouldNotContain "\u202E"
            md shouldNotContain "\u2028"
            md shouldNotContain "\u001B"
            val tables = md.lines().filter { it.startsWith("|") }
            tables.size shouldBe 6
            tables.take(3).map { unescapedPipes(it) }.distinct() shouldBe listOf(7)
            tables.drop(3).map { unescapedPipes(it) }.distinct() shouldBe listOf(10)
        }

        test("a long cell is visibly truncated in Markdown, never in JSON") {
            val long = "|".repeat(5_000)
            val model = sysml2Model(name = "M") { requirementDef(name = "A", text = long) }
            markdown(model) shouldContain "… (truncated, see JSON)"
            unescapedPipes(markdown(model).lines().first { it.startsWith("| A ") }) shouldBe 7
            JsonMatrixRenderer.render(report(model)) shouldContain long
        }

        test("the wording never claims that a requirement is met") {
            val model =
                sysml2Model(name = "M") {
                    val a = requirementDef(name = "A", status = RequirementStatus.VERIFIED)
                    val t = testCaseDef(name = "T")
                    reqDiagram(name = "d") { verify(source = t, requirement = a) }
                }
            val md = markdown(model)
            md shouldContain "evidence linked: TestCaseDefinition T"
            val outsideStatus = md.replace("| VERIFIED |", "| |")
            listOf("verified", "passed", "fulfilled", "covered").forEach { outsideStatus.lowercase() shouldNotContain it }
        }

        test("empty model and empty problem list are stated") {
            val md = markdown(sysml2Model(name = "M"))
            md shouldContain "The model declares no requirements."
            md shouldContain "None found in the model."
        }

        test("the requirement limit is inclusive") {
            fun model(n: Int) = sysml2Model(name = "M") { repeat(n) { requirementDef(name = "r$it") } }
            report(model(MAX_REQUIREMENTS)).requirements.size shouldBe MAX_REQUIREMENTS
            shouldThrow<TraceabilityLimitException> { report(model(MAX_REQUIREMENTS + 1)) }
        }

        test("the relation limit counts before deduplication") {
            fun model(n: Int) =
                sysml2Model(name = "M") {
                    val a = requirementDef(name = "A")
                    reqDiagram(name = "d") { repeat(n) { satisfyById(sourceId = "s", requirementId = a.id) } }
                }
            report(model(MAX_RELATIONS)).row("A").satisfiedBy.size shouldBe 1
            shouldThrow<TraceabilityLimitException> { report(model(MAX_RELATIONS + 1)) }
        }

        test("duplicate element ids cannot multiply the links without bound") {
            fun model(
                rows: Int,
                links: Int,
            ) = sysml2Model(name = "M") {
                repeat(rows) { requirementDef(name = "R", id = "x") }
                reqDiagram(name = "d") { repeat(links) { satisfyById(sourceId = "s$it", requirementId = "x") } }
            }
            report(model(rows = 2, links = MAX_LINK_ENTRIES / 2)).requirements.size shouldBe 2
            shouldThrow<TraceabilityLimitException> { report(model(rows = 2, links = MAX_LINK_ENTRIES / 2 + 1)) }
            shouldThrow<TraceabilityLimitException> { report(model(rows = MAX_REQUIREMENTS, links = 19_000)) }
        }

        test("duplicate element ids cannot multiply specialisations without bound") {
            val model =
                sysml2Model(name = "M") {
                    repeat(MAX_REQUIREMENTS) { requirementDef(name = "R", id = "x") }
                    repeat(20) { partDef(name = "P$it", specializesId = "x") }
                }
            shouldThrow<TraceabilityLimitException> { report(model) }
        }

        test("repeated diagram names in problems are bounded while the report is built") {
            val model =
                sysml2Model(name = "M") {
                    val all =
                        (0 until 300).flatMap {
                            listOf(
                                requirementDef(name = "A$it", reqId = "R-$it", text = "start"),
                                requirementDef(name = "B$it", reqId = "R-$it", text = "stop"),
                            )
                        }
                    repeat(10) { n -> reqDiagram(name = "$n" + "d".repeat(1_000)) { all.forEach { include(it) } } }
                }
            shouldThrow<TraceabilityLimitException> { report(model) }
        }

        test("an oversized report throws instead of being cut") {
            val model = sysml2Model(name = "M") { requirementDef(name = "A", text = "x".repeat(MAX_REPORT_CHARS + 1)) }
            shouldThrow<TraceabilityLimitException> { JsonMatrixRenderer.render(report(model)) }
            val many = sysml2Model(name = "M") { repeat(1_200) { requirementDef(name = "r$it", text = "y".repeat(1_900)) } }
            shouldThrow<TraceabilityLimitException> { MarkdownMatrixRenderer.render(report(many)) }
        }

        test("tool version is known, JSON keeps nulls, SHA-256 matches a known vector") {
            val r = report(sysml2Model(name = "M"))
            r.tool.version shouldNotBe "unknown"
            val json = Json.parseToJsonElement(JsonMatrixRenderer.render(r))
            json.toString() shouldContain "\"schemaVersion\":1"
            JsonMatrixRenderer.render(report(sysml2Model(name = "M") { requirementDef(name = "A") })) shouldContain
                "\"declaredStatus\": null"
            TraceabilityMatrixBuilder.sha256Hex("abc".toByteArray()) shouldBe
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        }
    })
