package dev.kuml.core.ocl

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.ProfileRegistry
import dev.kuml.profile.UmlMetaclass
import dev.kuml.profile.builder.profile
import dev.kuml.profile.toTagValue
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlRegion
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTransition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class StereotypeValidatorTest :
    FunSpec({

        // ── Test helpers ──────────────────────────────────────────────────────────

        val testNamespace = "dev.kuml.test.profiles.stereotype-validator-test"

        val entityProfile =
            profile(name = "TestJavaEE") {
                namespace = testNamespace
                description = "Test profile"
                version = "1.0.0"

                stereotype(name = "Entity") {
                    extends(UmlMetaclass.Class)
                    property<String>(name = "tableName") // required — no default
                    property<String>(name = "schema") { default = "public" }
                }

                stereotype(name = "Service") {
                    extends(UmlMetaclass.Class)
                    property<Boolean>(name = "transactional") { default = true }
                    constraint(name = "has-ops") {
                        ocl("self.operations->notEmpty()")
                    }
                }
            }

        beforeEach {
            ProfileRegistry.clear()
            ProfileRegistry.register(entityProfile)
        }

        afterEach {
            ProfileRegistry.clear()
        }

        // ── Test 1: missing required property ─────────────────────────────────────

        test("missing required property reports clear violation") {
            val cls =
                UmlClass(
                    id = "User",
                    name = "User",
                    appliedStereotypes =
                        listOf(
                            KumlStereotypeApplication(
                                profileNamespace = testNamespace,
                                stereotypeName = "Entity",
                                tags = emptyMap(), // missing tableName
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(cls))
            val result = StereotypeValidator.validate(diagram)

            result.valid shouldBe false
            result.violations shouldHaveSize 1
            result.violations[0].message shouldContain "tableName"
            result.violations[0].message shouldContain "Entity"
            result.violations[0].message shouldContain "User"
        }

        // ── Test 2: required property with default does not violate ───────────────

        test("required property with default does not violate") {
            val cls =
                UmlClass(
                    id = "UserService",
                    name = "UserService",
                    appliedStereotypes =
                        listOf(
                            KumlStereotypeApplication(
                                profileNamespace = testNamespace,
                                stereotypeName = "Service",
                                tags = emptyMap(), // transactional has default = true
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(cls))
            // Service has no required properties without defaults — should not fail on prop check
            // (It may fail on OCL constraint "has-ops" but that's separate)
            val result = StereotypeValidator.validate(diagram)
            // The OCL constraint "has-ops" will fire since operations is empty
            // but the required-property check should not add violations
            val propViolations =
                result.violations.filter { it.constraintName.contains("required-property") }
            propViolations shouldHaveSize 0
        }

        // ── Test 3: extra/unknown tag is ignored in V1.1 ──────────────────────────

        test("extra or unknown tag is ignored in V1.1 (no violation at runtime)") {
            val cls =
                UmlClass(
                    id = "Order",
                    name = "Order",
                    appliedStereotypes =
                        listOf(
                            KumlStereotypeApplication(
                                profileNamespace = testNamespace,
                                stereotypeName = "Entity",
                                tags =
                                    mapOf(
                                        "tableName" to "orders".toTagValue(),
                                        "unknownTag" to "ignored".toTagValue(), // extra tag
                                    ),
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(cls))
            val result = StereotypeValidator.validate(diagram)
            // Extra tags are not a violation in V1.1 runtime validation
            result.valid shouldBe true
            result.violations shouldHaveSize 0
        }

        // ── Test 4: targetMetaclass mismatch is reported defensively ──────────────

        test("targetMetaclass mismatch is reported defensively") {
            // Apply Entity (targets Class) to an Interface element
            val iface =
                UmlInterface(
                    id = "IOrder",
                    name = "IOrder",
                    appliedStereotypes =
                        listOf(
                            KumlStereotypeApplication(
                                profileNamespace = testNamespace,
                                stereotypeName = "Entity", // targets Class, not Interface
                                tags = mapOf("tableName" to "orders".toTagValue()),
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(iface))
            val result = StereotypeValidator.validate(diagram)

            result.valid shouldBe false
            result.violations shouldHaveSize 1
            result.violations[0].constraintName shouldContain "metaclass"
            result.violations[0].message shouldContain "Interface"
            result.violations[0].message shouldContain "Entity"
        }

        // ── Test 5: stereotype OCL constraint violation propagates ─────────────────

        test("stereotype OCL constraint violation propagates from OclValidator") {
            val cls =
                UmlClass(
                    id = "UserService",
                    name = "UserService",
                    operations = emptyList(), // violates "has-ops": operations->notEmpty()
                    appliedStereotypes =
                        listOf(
                            KumlStereotypeApplication(
                                profileNamespace = testNamespace,
                                stereotypeName = "Service",
                                tags = emptyMap(),
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(cls))
            val result = StereotypeValidator.validate(diagram)

            result.valid shouldBe false
            val oclViolations = result.violations.filter { "has-ops" in it.constraintName }
            oclViolations shouldHaveSize 1
            oclViolations[0].message shouldContain "Service"
        }

        // ── Test 6: clean diagram with all required tags passes ───────────────────

        test("clean diagram with all required tags passes") {
            val cls =
                UmlClass(
                    id = "Product",
                    name = "Product",
                    appliedStereotypes =
                        listOf(
                            KumlStereotypeApplication(
                                profileNamespace = testNamespace,
                                stereotypeName = "Entity",
                                tags = mapOf("tableName" to "products".toTagValue()),
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "Test", type = DiagramType.CLASS, elements = listOf(cls))
            val result = StereotypeValidator.validate(diagram)

            result.valid shouldBe true
            result.violations shouldHaveSize 0
        }

        // ── Unresolved applications and nested elements ───────────────────────────

        fun classWith(
            id: String,
            ns: String,
            stereotype: String,
        ): UmlClass =
            UmlClass(
                id = id,
                name = id,
                appliedStereotypes =
                    listOf(KumlStereotypeApplication(profileNamespace = ns, stereotypeName = stereotype, tags = emptyMap())),
            )

        fun validate(vararg elements: KumlElement): KumlValidationResult =
            StereotypeValidator.validate(KumlDiagram(name = "T", type = DiagramType.CLASS, elements = elements.toList()))

        test("an unregistered profile is KUML-PROFILE-E001") {
            val result = validate(classWith(id = "A", ns = "com.x.unknown", stereotype = "Foo"))
            result.valid shouldBe false
            val violation = result.violations.single()
            violation.constraintName shouldBe "KUML-PROFILE-E001"
            violation.constraintId shouldBe "A::stereotype::Foo::KUML-PROFILE-E001"
            violation.message shouldContain "com.x.unknown"
            violation.message shouldContain "was not checked"
        }

        test("an undefined stereotype of a registered profile is KUML-PROFILE-E002") {
            val violation = validate(classWith(id = "A", ns = testNamespace, stereotype = "Nope")).violations.single()
            violation.constraintName shouldBe "KUML-PROFILE-E002"
            violation.message shouldContain "Nope"
        }

        test("classes nested in packages and components in components are checked") {
            val inner = classWith(id = "Inner", ns = testNamespace, stereotype = "Service")
            val component =
                UmlComponent(
                    id = "Outer",
                    name = "Outer",
                    nestedComponents =
                        listOf(
                            UmlComponent(
                                id = "Nested",
                                name = "Nested",
                                appliedStereotypes =
                                    listOf(
                                        KumlStereotypeApplication(
                                            profileNamespace = "com.x.unknown",
                                            stereotypeName = "Foo",
                                            tags = emptyMap(),
                                        ),
                                    ),
                            ),
                        ),
                )
            val pkg = UmlPackage(id = "p", name = "p", members = listOf(UmlPackage(id = "q", name = "q", members = listOf(inner))))
            val names = validate(pkg, component).violations.map { it.constraintName }
            names shouldBe listOf("stereotype:Service:has-ops", "KUML-PROFILE-E001")
        }

        test("constraints of a class in a package can navigate associations") {
            ProfileRegistry.register(
                profile(name = "Nav") {
                    namespace = "$testNamespace.nav"
                    stereotype(name = "S") {
                        extends(UmlMetaclass.Class)
                        constraint(name = "nav") { ocl("self.items->notEmpty()") }
                    }
                },
            )
            val a = classWith(id = "A", ns = "$testNamespace.nav", stereotype = "S")
            val b = UmlClass(id = "B", name = "B")
            val association =
                UmlAssociation(
                    id = "ab",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A"),
                            UmlAssociationEnd(typeId = "B", role = "items", multiplicity = Multiplicity(lower = 0, upper = null)),
                        ),
                )
            val pkg = UmlPackage(id = "q", name = "q", members = listOf(a, b))

            validate(pkg, association).violations shouldHaveSize 0
        }

        test("nested deployment instances, states and transitions are checked") {
            val applied =
                listOf(KumlStereotypeApplication(profileNamespace = "com.x.unknown", stereotypeName = "Foo", tags = emptyMap()))
            val instance =
                UmlInstanceSpecification(
                    id = "node",
                    name = "node",
                    deployedInstances = listOf(UmlInstanceSpecification(id = "art", name = "art", appliedStereotypes = applied)),
                )
            val machine =
                UmlStateMachine(
                    id = "sm",
                    name = "sm",
                    vertices =
                        listOf(
                            UmlState(
                                id = "outer",
                                name = "outer",
                                substates = listOf(UmlState(id = "sub", name = "sub", appliedStereotypes = applied)),
                                regions =
                                    listOf(
                                        UmlRegion(
                                            id = "r",
                                            vertices = listOf(UmlState(id = "inRegion", name = "inRegion", appliedStereotypes = applied)),
                                        ),
                                    ),
                            ),
                        ),
                    transitions = listOf(UmlTransition(id = "t", sourceId = "outer", targetId = "outer", appliedStereotypes = applied)),
                )

            val violations = validate(instance, machine).violations

            violations.map { it.classifierId } shouldBe listOf("art", "sub", "inRegion", "t")
            violations.map { it.constraintName }.toSet() shouldBe setOf("KUML-PROFILE-E001")
        }
    })
