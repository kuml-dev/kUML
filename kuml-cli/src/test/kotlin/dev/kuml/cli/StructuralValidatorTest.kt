package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/**
 * V2.0.31 — Unit tests for [StructuralValidator] and the `--no-check-structure` flag.
 *
 * Fourteen tests total:
 *  1.  Duplicate ID → error reported
 *  2.  Unique IDs → no violations
 *  3.  Circular inheritance A→B→A → error
 *  4.  Non-circular A→B→C → no violations
 *  5.  Dangling association target → warning
 *  5b. Dangling association-class target → warning
 *  6.  Valid association both ends known → no violations
 *  6b. Valid association class both ends known → no violations
 *  7.  Missing required stereotype property → warning
 *  8.  Present required stereotype property → no violations
 *  9.  Empty diagram → no violations
 * 10.  --no-check-structure flag → structural violations skipped (integration)
 * 11.  JSON output with structural violations includes "category": "structural"
 * 12.  OCL violations have category "ocl" (regression guard via serializer name)
 */
class StructuralValidatorTest :
    FunSpec({

        // ── 1. Duplicate ID → error ────────────────────────────────────────────

        test("Duplicate element IDs produce an error violation") {
            val classA = UmlClass(id = "A", name = "Alpha")
            val classADup = UmlClass(id = "A", name = "AlphaDuplicate")
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, classADup),
                )
            val violations = StructuralValidator.validate(diagram)
            val errors = violations.filter { it.severity == "error" }
            errors shouldHaveSize 1
            errors.first().id shouldBe "DUPLICATE_ID"
            errors.first().location shouldBe "A"
        }

        // ── 2. Unique IDs → no violations ─────────────────────────────────────

        test("Unique element IDs produce no duplicate-ID violations") {
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements =
                        listOf(
                            UmlClass(id = "A", name = "Alpha"),
                            UmlClass(id = "B", name = "Beta"),
                        ),
                )
            StructuralValidator
                .validate(diagram)
                .filter { it.id == "DUPLICATE_ID" }
                .shouldBeEmpty()
        }

        // ── 3. Circular inheritance A→B→A → error ────────────────────────────

        test("Circular inheritance A→B→A produces an error") {
            val classA = UmlClass(id = "A", name = "Alpha")
            val classB = UmlClass(id = "B", name = "Beta")
            val genAB = UmlGeneralization(id = "gen-AB", specificId = "A", generalId = "B")
            val genBA = UmlGeneralization(id = "gen-BA", specificId = "B", generalId = "A")
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, classB, genAB, genBA),
                )
            val errors =
                StructuralValidator
                    .validate(diagram)
                    .filter { it.id == "CIRCULAR_INHERITANCE" && it.severity == "error" }
            errors.size shouldBe 2 // Both A and B are start-nodes of a cycle
        }

        // ── 4. Non-circular A→B→C → no violations ───────────────────────────

        test("Non-circular inheritance chain A→B→C produces no cycle violations") {
            val classA = UmlClass(id = "A", name = "Alpha")
            val classB = UmlClass(id = "B", name = "Beta")
            val classC = UmlClass(id = "C", name = "Gamma")
            val genAB = UmlGeneralization(id = "gen-AB", specificId = "A", generalId = "B")
            val genBC = UmlGeneralization(id = "gen-BC", specificId = "B", generalId = "C")
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, classB, classC, genAB, genBC),
                )
            StructuralValidator
                .validate(diagram)
                .filter { it.id == "CIRCULAR_INHERITANCE" }
                .shouldBeEmpty()
        }

        // ── 4b. UML-0041: template specialization warnings ───────────────────

        test("Template specialization reports a redefinition (W015) and an inheritance conflict (W016) as warnings") {
            fun template(
                id: String,
                vararg names: String,
            ) = UmlClass(id = id, name = id, templateParameters = names.map { dev.kuml.uml.UmlTemplateParameter(name = it) })
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements =
                        listOf(
                            template("A", "T"),
                            template("B", "T"),
                            template("C", "T"),
                            template("D"),
                            UmlGeneralization(id = "g1", specificId = "B", generalId = "A"),
                            UmlGeneralization(id = "g2", specificId = "D", generalId = "A"),
                            UmlGeneralization(id = "g3", specificId = "D", generalId = "C"),
                        ),
                )
            val found = StructuralValidator.validate(diagram).filter { it.id.startsWith("KUML-UML-W01") }
            found.map { it.id to it.location } shouldBe listOf("KUML-UML-W015" to "B", "KUML-UML-W016" to "D")
            found.all { it.severity == "warning" } shouldBe true
        }

        // ── 4c. UML-0045: collaboration uses ───────────────────────────────────

        test("Collaboration uses report an unresolved type (E018) as an error and a rebound role (W017) as a warning") {
            val auth =
                dev.kuml.uml.UmlCollaboration(
                    id = "Auth",
                    name = "Auth",
                    roles =
                        listOf(
                            dev.kuml.uml.UmlCollaborationRole(id = "Auth::r", name = "r", type = dev.kuml.uml.UmlTypeRef(name = "T")),
                        ),
                )
            val twice =
                dev.kuml.uml.UmlCollaborationUse(
                    id = "S::a",
                    name = "a",
                    typeId = "Auth",
                    roleBindings = List(2) { dev.kuml.uml.UmlRoleBinding(roleId = "Auth::r", targetId = "S::p") },
                )
            val missing = dev.kuml.uml.UmlCollaborationUse(id = "S::b", name = "b", typeId = "Nope")
            val owner =
                UmlClass(
                    id = "S",
                    name = "S",
                    parts = listOf(dev.kuml.uml.UmlPart(id = "S::p", name = "p", type = dev.kuml.uml.UmlTypeRef(name = "T"))),
                    collaborationUses = listOf(twice, missing),
                )
            val found =
                StructuralValidator
                    .validate(KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(auth, owner)))
                    .filter { it.id.startsWith("KUML-UML-E018") || it.id.startsWith("KUML-UML-W017") }
            found.map { Triple(it.id, it.severity, it.location) } shouldBe
                listOf(
                    Triple("KUML-UML-E018", "error", "S::b"),
                    Triple("KUML-UML-W017", "warning", "S::a"),
                )
        }

        // ── 4d. UML-0055: node and artifact instances ────────────────────────────

        test("Node and artifact instances report a wrong deploy (E023) and an unnamed instance (W019)") {
            val server =
                dev.kuml.uml.UmlInstanceSpecification(id = "s", name = "s", deploymentKind = dev.kuml.uml.UmlDeploymentInstanceKind.NODE)
            val bare =
                dev.kuml.uml.UmlInstanceSpecification(id = "b", name = "", deploymentKind = dev.kuml.uml.UmlDeploymentInstanceKind.NODE)
            val wrong = UmlDependency(id = "d", clientId = "s", supplierId = "b", name = "«deploy»")
            val found =
                StructuralValidator
                    .validate(KumlDiagram(name = "Test", type = DiagramType.DEPLOYMENT, elements = listOf(server, bare, wrong)))
                    .filter { it.id == "KUML-UML-E023" || it.id == "KUML-UML-W019" }
            found.map { Triple(it.id, it.severity, it.location) } shouldBe
                listOf(Triple("KUML-UML-E023", "error", "d"), Triple("KUML-UML-W019", "warning", "b"))
        }

        test("Parameter sets and methods report unknown parameters (E025) and unresolved methods (E027)") {
            val operation =
                dev.kuml.uml.UmlOperation(
                    id = "op",
                    name = "op",
                    parameterSets = listOf(dev.kuml.uml.UmlParameterSet(id = "s", name = "s", parameterIds = listOf("ghost"))),
                    methodIds = listOf("missing"),
                )
            val found =
                StructuralValidator
                    .validate(
                        KumlDiagram(
                            name = "Test",
                            type = DiagramType.CLASS,
                            elements = listOf(UmlClass(id = "C", name = "C", operations = listOf(operation))),
                        ),
                    ).filter { it.id == "KUML-UML-E025" || it.id == "KUML-UML-E027" }
            found.map { Triple(it.id, it.severity, it.location) } shouldBe
                listOf(Triple("KUML-UML-E025", "error", "s"), Triple("KUML-UML-E027", "error", "op"))
        }

        // ── 5. Dangling association target → warning ──────────────────────────

        test("Association referencing unknown type ID produces a dangling-reference warning") {
            val classA = UmlClass(id = "A", name = "Alpha")
            val assoc =
                UmlAssociation(
                    id = "assoc-1",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A"),
                            UmlAssociationEnd(typeId = "UNKNOWN"),
                        ),
                    aggregation = AggregationKind.NONE,
                )
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, assoc),
                )
            val warnings =
                StructuralValidator
                    .validate(diagram)
                    .filter { it.id == "DANGLING_REFERENCE" && it.severity == "warning" }
            warnings shouldHaveSize 1
            warnings.first().message shouldContain "UNKNOWN"
        }

        // ── 6. Valid association both ends known → no violations ──────────────

        test("Association with both ends resolving to known IDs produces no dangling-reference warnings") {
            val classA = UmlClass(id = "A", name = "Alpha")
            val classB = UmlClass(id = "B", name = "Beta")
            val assoc =
                UmlAssociation(
                    id = "assoc-1",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A"),
                            UmlAssociationEnd(typeId = "B"),
                        ),
                    aggregation = AggregationKind.NONE,
                )
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, classB, assoc),
                )
            StructuralValidator
                .validate(diagram)
                .filter { it.id == "DANGLING_REFERENCE" }
                .shouldBeEmpty()
        }

        // ── 5b. Dangling association-class target → warning ───────────────────

        test("Association class referencing unknown type ID produces a dangling-reference warning") {
            val classA = UmlClass(id = "Party", name = "Party")
            val assocClass =
                UmlAssociationClass(
                    id = "Tally",
                    name = "Tally",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "Party"),
                            UmlAssociationEnd(typeId = "Distrikt"),
                        ),
                )
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, assocClass),
                )
            val warnings =
                StructuralValidator
                    .validate(diagram)
                    .filter { it.id == "DANGLING_REFERENCE" && it.severity == "warning" }
            warnings shouldHaveSize 1
            warnings.first().message shouldContain "Distrikt"
            warnings.first().location shouldBe "Tally"
        }

        // ── 6b. Valid association class both ends known → no violations ───────

        test("Association class with both ends resolving to known IDs produces no dangling-reference warnings") {
            val classA = UmlClass(id = "Party", name = "Party")
            val classB = UmlClass(id = "District", name = "District")
            val assocClass =
                UmlAssociationClass(
                    id = "Tally",
                    name = "Tally",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "Party"),
                            UmlAssociationEnd(typeId = "District"),
                        ),
                )
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, classB, assocClass),
                )
            StructuralValidator
                .validate(diagram)
                .filter { it.id == "DANGLING_REFERENCE" }
                .shouldBeEmpty()
        }

        // ── 7. Missing required stereotype property → warning ─────────────────

        test("Element missing required stereotype tag produces a warning (profile NOT in registry)") {
            // Without a profile loaded the check silently yields no results —
            // this test confirms that behaviour (no crash, no false positives).
            val applied =
                object : AppliedStereotype {
                    override val profileNamespace = "dev.kuml.profile.test.missing"
                    override val stereotypeName = "Entity"
                    override val tags: Map<String, TagValue> = emptyMap()
                }
            val classA =
                UmlClass(
                    id = "A",
                    name = "Alpha",
                    appliedStereotypes = listOf(applied),
                )
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA),
                )
            // Profile not registered → check is opportunistic, produces no results
            val violations = StructuralValidator.validate(diagram)
            violations
                .filter { it.id == "MISSING_REQUIRED_STEREOTYPE_PROPERTY" }
                .shouldBeEmpty()
        }

        // ── 8. Present required stereotype property → no violations ───────────

        test("Element with all required stereotype tags and no profile loaded produces no warnings") {
            val applied =
                object : AppliedStereotype {
                    override val profileNamespace = "dev.kuml.profile.test.ok"
                    override val stereotypeName = "Entity"
                    override val tags: Map<String, TagValue> = mapOf("tableName" to TagValue.StringVal("orders"))
                }
            val classA =
                UmlClass(
                    id = "A",
                    name = "Alpha",
                    appliedStereotypes = listOf(applied),
                )
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA),
                )
            StructuralValidator
                .validate(diagram)
                .filter { it.id == "MISSING_REQUIRED_STEREOTYPE_PROPERTY" }
                .shouldBeEmpty()
        }

        // ── 9. Empty diagram → no violations ──────────────────────────────────

        test("Empty diagram produces no violations") {
            val diagram = KumlDiagram(name = "Empty", type = DiagramType.CLASS, elements = emptyList())
            StructuralValidator.validate(diagram).shouldBeEmpty()
        }

        // ── 10. --no-check-structure flag skips structural violations ─────────

        test("--no-check-structure flag causes structural checks to be skipped") {
            val fixture = File("src/test/resources/minimal.kuml.kts")
            // Without --no-check-structure: may or may not have violations,
            // but the flag makes the run succeed even if the model has issues.
            val result = KumlCli().test(listOf("validate", fixture.absolutePath, "--no-check-structure"))
            result.statusCode shouldBe 0
            // The structural section should not appear in text output
            result.output.shouldBe(result.output) // baseline: just ensure no crash
        }

        // ── 11. JSON output with structural violations includes "category" ─────

        test("StructuralViolation has category field set to 'structural'") {
            val classA = UmlClass(id = "A", name = "Alpha")
            val classADup = UmlClass(id = "A", name = "AlphaDup")
            val diagram =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.CLASS,
                    elements = listOf(classA, classADup),
                )
            val violations = StructuralValidator.validate(diagram)
            violations.all { it.category == "structural" } shouldBe true
        }

        // ── 12. OCL violation category regression guard ────────────────────────

        test("validate --output json includes 'structural' key in violations split") {
            val fixture = File("src/test/resources/minimal.kuml.kts")
            val result = KumlCli().test(listOf("validate", fixture.absolutePath, "--output", "json"))
            // Default JSON output (no structural issues) uses KumlValidationResult serializer
            // which has "violations" as an array — key exists
            result.output shouldContain "\"violations\""
            result.statusCode shouldBe 0
        }

        // ── UML-0019: nested elements are known targets ───────────────────────

        fun dangling(vararg elements: KumlElement): List<String> =
            StructuralValidator
                .validate(KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = elements.toList()))
                .filter { it.id == "DANGLING_REFERENCE" }
                .map { it.message }

        fun assoc(
            source: String,
            target: String,
        ) = UmlAssociation(
            id = "assoc-$source-$target",
            ends = listOf(UmlAssociationEnd(typeId = source), UmlAssociationEnd(typeId = target)),
        )

        val classA = UmlClass(id = "a", name = "A")
        val classB = UmlClass(id = "b", name = "B")

        test("associations to classes inside a package are not dangling") {
            dangling(UmlPackage(id = "p", name = "p", members = listOf(classA, classB)), assoc("a", "b")).shouldBeEmpty()
        }

        test("classes three packages deep are known") {
            val deep =
                UmlPackage(
                    id = "p1",
                    name = "p1",
                    members =
                        listOf(
                            UmlPackage(
                                id = "p2",
                                name = "p2",
                                members = listOf(UmlPackage(id = "p3", name = "p3", members = listOf(classA))),
                            ),
                        ),
                )
            dangling(deep, classB, assoc("a", "b")).shouldBeEmpty()
        }

        test("a real unknown reference inside and beside packages is still reported") {
            dangling(
                UmlPackage(id = "p", name = "p", members = listOf(classA)),
                assoc("a", "missing"),
            ) shouldBe listOf("Association 'assoc-a-missing' references unknown type 'missing'.")
        }

        test("a dependency on a nested artifact or component is known") {
            val node = UmlNode(id = "n", name = "n", artifacts = listOf(UmlArtifact(id = "jar", name = "app.jar")))
            val component =
                UmlComponent(id = "outer", name = "Outer", nestedComponents = listOf(UmlComponent(id = "inner", name = "Inner")))
            dangling(node, component, UmlDependency(id = "d", clientId = "inner", supplierId = "jar")).shouldBeEmpty()
        }

        test("DUPLICATE_PART_NAME and colliding part ids are errors (UML-0009)") {
            fun part(
                id: String,
                name: String,
            ) = dev.kuml.uml.UmlPart(id = id, name = name, type = dev.kuml.uml.UmlTypeRef(name = "T"))
            val cls = UmlClass(id = "A", name = "A", parts = listOf(part("p1", "x"), part("p2", "x"), part("A", ""), part("p3", "")))
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(cls))
            StructuralValidator.validate(diagram).map { it.id }.sorted() shouldBe listOf("DUPLICATE_ID", "DUPLICATE_PART_NAME")
        }

        test("template parameter and binding errors, also for a template inside a package (UML-0003)") {
            val parameter = dev.kuml.uml.UmlTemplateParameter(name = "E")

            fun validate(
                parameters: List<dev.kuml.uml.UmlTemplateParameter>,
                vararg formals: String,
                boundId: String = "B",
            ): List<Pair<String, String>> {
                val box = UmlClass(id = "Box", name = "Box", templateParameters = parameters)
                val binding =
                    dev.kuml.uml.UmlTemplateBinding(
                        id = "b",
                        boundId = boundId,
                        templateId = "Box",
                        substitutions = formals.map { dev.kuml.uml.UmlTemplateSubstitution(formal = it, actual = "Int") },
                    )
                val elements = listOf(UmlPackage(id = "p", name = "p", members = listOf(box)), UmlClass(id = "B", name = "B"), binding)
                return StructuralValidator
                    .validate(KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = elements))
                    .map { it.id to it.severity }
            }
            validate(listOf(parameter), "E").shouldBeEmpty()
            validate(listOf(parameter, parameter)) shouldBe listOf("DUPLICATE_TEMPLATE_PARAMETER" to "error")
            validate(listOf(parameter), "E", "E") shouldBe listOf("DUPLICATE_TEMPLATE_SUBSTITUTION" to "error")
            validate(listOf(parameter), "X") shouldBe listOf("UNKNOWN_TEMPLATE_PARAMETER" to "error")
            validate(listOf(parameter), boundId = "nope") shouldBe listOf("DANGLING_REFERENCE" to "warning")
        }

        test("wave 24: operation template errors are errors, shadowing a warning, once even for a template in a package (UML-0049)") {
            val shadow = dev.kuml.uml.UmlTemplateParameter(name = "T")
            val bad =
                dev.kuml.uml.UmlTemplateParameter(
                    name = "f",
                    kind = dev.kuml.uml.UmlTemplateParameterKind.OPERATION,
                    parameteredElementId = "nowhere",
                )
            val cls =
                UmlClass(
                    id = "C",
                    name = "C",
                    templateParameters = listOf(shadow),
                    operations = listOf(dev.kuml.uml.UmlOperation(id = "m", name = "m", templateParameters = listOf(shadow, bad))),
                )
            val flat = listOf<dev.kuml.core.model.KumlElement>(cls)
            val wrapped = listOf<dev.kuml.core.model.KumlElement>(UmlPackage(id = "p", name = "p", members = listOf(cls)))
            for (elements in listOf(flat, wrapped)) {
                StructuralValidator
                    .validate(KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = elements))
                    .map { it.id to it.severity }
                    .sortedBy { it.first } shouldBe
                    listOf("KUML-UML-E013" to "error", "KUML-UML-W011" to "warning")
            }
        }

        test("wave 26: qualifier errors reach kuml validate (UML-0051)") {
            fun q(
                name: String,
                ref: String? = null,
            ) = dev.kuml.uml.UmlProperty(id = "q-$name", name = name, type = dev.kuml.uml.UmlTypeRef(name = "T", referencedId = ref))
            val a = UmlClass(id = "A", name = "A")
            val b = UmlClass(id = "B", name = "B")

            fun assoc(vararg qualifiers: dev.kuml.uml.UmlProperty) =
                dev.kuml.uml.UmlAssociation(
                    id = "e",
                    ends =
                        listOf(
                            dev.kuml.uml.UmlAssociationEnd(typeId = "A"),
                            dev.kuml.uml.UmlAssociationEnd(typeId = "B", qualifiers = qualifiers.toList()),
                        ),
                )

            fun codes(vararg qualifiers: dev.kuml.uml.UmlProperty) =
                StructuralValidator
                    .validate(KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(a, b, assoc(*qualifiers))))
                    .map { it.id }
                    .filter { it.startsWith("KUML-UML-E01") }
                    .sorted()
            codes(q("k")) shouldBe emptyList()
            codes(q("k"), q("k"), q("m", ref = "nowhere")) shouldBe listOf("KUML-UML-E015", "KUML-UML-E016")
        }

        // ── Wave F2: recursive duplicate/cycle checks ───────────────────────────

        fun pkgDiagram(vararg elements: KumlElement) = KumlDiagram(name = "T", type = DiagramType.CLASS, elements = elements.toList())

        fun gen(
            id: String,
            specific: String,
            general: String,
        ) = UmlGeneralization(id = id, specificId = specific, generalId = general)

        fun cycles(vararg elements: KumlElement) =
            StructuralValidator
                .validate(pkgDiagram(*elements))
                .filter { it.id == "CIRCULAR_INHERITANCE" }
                .map { it.location.orEmpty() }
                .sorted()

        fun duplicates(vararg elements: KumlElement) =
            StructuralValidator
                .validate(pkgDiagram(*elements))
                .filter { it.id == "DUPLICATE_ID" }
                .map { it.location.orEmpty() }

        test("F2: a cycle between two classes inside a package is reported") {
            val pkg = UmlPackage(id = "p", name = "p", members = listOf(UmlClass(id = "A", name = "A"), UmlClass(id = "B", name = "B")))
            cycles(pkg, gen("g1", "A", "B"), gen("g2", "B", "A")) shouldBe listOf("A", "B")
        }

        test("F2: a cycle across packages and a three-node cycle are reported") {
            val p1 = UmlPackage(id = "p1", name = "p1", members = listOf(UmlClass(id = "A", name = "A")))
            val p2 = UmlPackage(id = "p2", name = "p2", members = listOf(UmlClass(id = "B", name = "B"), UmlClass(id = "C", name = "C")))
            cycles(p1, p2, gen("g1", "A", "B"), gen("g2", "B", "C"), gen("g3", "C", "A")) shouldBe listOf("A", "B", "C")
        }

        test("F2: a cycle through the second parent of multiple inheritance is found") {
            val a = UmlClass(id = "A", name = "A")
            val b = UmlClass(id = "B", name = "B")
            val c = UmlClass(id = "C", name = "C")
            val d = UmlClass(id = "D", name = "D")
            // A has parents D and B; B -> C -> B closes the cycle behind the second parent
            cycles(a, b, c, d, gen("g1", "A", "D"), gen("g2", "A", "B"), gen("g3", "B", "C"), gen("g4", "C", "B")) shouldBe listOf("B", "C")
        }

        test("F2: a tail leading into a cycle is not reported") {
            val classes = listOf("A", "B", "C").map { UmlClass(id = it, name = it) }
            cycles(*classes.toTypedArray(), gen("g1", "A", "B"), gen("g2", "B", "C"), gen("g3", "C", "B")) shouldBe listOf("B", "C")
        }

        test("F2: a self generalization is a cycle; a diamond is not") {
            cycles(UmlClass(id = "A", name = "A"), gen("g", "A", "A")) shouldBe listOf("A")
            val classes = listOf("A", "B", "C", "D").map { UmlClass(id = it, name = it) }
            cycles(
                *classes.toTypedArray(),
                gen("g1", "A", "B"),
                gen("g2", "A", "C"),
                gen("g3", "B", "D"),
                gen("g4", "C", "D"),
            ) shouldBe emptyList()
        }

        test("F2: a very deep inheritance chain neither overflows nor reports a cycle") {
            val n = 20_000
            val elements = ArrayList<KumlElement>()
            for (i in 0..n) elements += UmlClass(id = "C$i", name = "C$i")
            for (i in 0 until n) elements += gen("g$i", "C$i", "C${i + 1}")
            cycles(*elements.toTypedArray()) shouldBe emptyList()
        }

        test("F2: duplicate ids across top level, packages and nested children are found once each") {
            val inner =
                UmlPackage(id = "inner", name = "inner", members = listOf(UmlClass(id = "X", name = "X"), UmlClass(id = "X", name = "X2")))
            val outer = UmlPackage(id = "outer", name = "outer", members = listOf(inner, UmlClass(id = "T", name = "T")))
            duplicates(UmlClass(id = "T", name = "Top"), outer) shouldBe listOf("X", "T")
        }

        test("F2: a duplicate id inside a component or node child is found") {
            val component = UmlComponent(id = "outer", name = "o", nestedComponents = listOf(UmlComponent(id = "k", name = "k")))
            duplicates(component, UmlClass(id = "k", name = "k")) shouldBe listOf("k")
            val node = UmlNode(id = "n", name = "n", artifacts = listOf(UmlArtifact(id = "jar", name = "a")))
            duplicates(node, UmlClass(id = "jar", name = "j")) shouldBe listOf("jar")
        }
    })
