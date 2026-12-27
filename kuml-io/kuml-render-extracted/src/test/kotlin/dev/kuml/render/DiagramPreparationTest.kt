package dev.kuml.render

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.erm.dsl.ermModel
import dev.kuml.sysml2.ConstraintParameter
import dev.kuml.sysml2.ConstraintParameterDirection
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.dsl.sysml2Model
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf

/** Wave A1d: the parts of the preparation stage that only `kuml render` uses or prints. */
class DiagramPreparationTest :
    FunSpec({
        test("PAR442 is a warning line in the diagnostics, not a layout finding") {
            val model =
                sysml2Model(name = "Par442") {
                    val real = attributeDef(name = "Real")
                    val law =
                        constraintDef(
                            name = "Law",
                            expression = "x > 0",
                            parameters =
                                listOf(ConstraintParameter(name = "x", typeId = "Real", direction = ConstraintParameterDirection.In)),
                        )
                    parDiagram(name = "Law diagram") {
                        include(definition = law)
                        include(definition = real)
                    }
                }
            val diagram = model.diagrams.filterIsInstance<ParDiagram>().single()
            val prepared = DiagramPreparation.prepare(extracted = ExtractedDiagram.Sysml2(model = model, diagram = diagram))
            val warning =
                prepared.diagnostics
                    .filterIsInstance<PreparedDiagnostic.Warning>()
                    .also { it.shouldNotBeEmpty() }
                    .single()
            warning.line shouldStartWith "[kuml] WARNING [PAR442] "
            warning.line shouldContain " Hint: "
            prepared.layoutFindings.none { it.code.startsWith("PAR") } shouldBe true
            prepared.diagnostics.first().shouldBeInstanceOf<PreparedDiagnostic.Warning>()
        }

        val erm =
            ermModel(name = "S") {
                entity(name = "A") { id() }
                diagram(name = "D")
            }
        val extractedErm = ExtractedDiagram.Erm(model = erm, diagram = erm.diagrams.first())

        test("an unknown ERM layout engine override is refused with the CLI text") {
            shouldThrow<IllegalStateException> {
                DiagramPreparation.prepare(extracted = extractedErm, ermLayoutOverride = "nope")
            }.message!! shouldStartWith "Layout engine 'nope' not found. Available: "
        }

        test("without ermLayoutOverride the general layout override does not reach ERM") {
            val prepared = DiagramPreparation.prepare(extracted = extractedErm, layoutOverride = "nope")
            prepared.layoutResult shouldBe DiagramPreparation.prepare(extracted = extractedErm).layoutResult
        }
    })
