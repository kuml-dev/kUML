package dev.kuml.io.xmi.reader

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.xmi.canonicalFacts
import dev.kuml.io.xmi.roundTrip
import dev.kuml.io.xmi.umlModel
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTransition
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class OmgXmiMixedRoundTripTest :
    FunSpec({
        // Instances are not imported; what the export writes for the static part must come back unchanged.
        val model =
            umlModel(
                diagram =
                    KumlDiagram(
                        name = "mixed",
                        elements =
                            listOf(
                                UmlClass(
                                    id = "Person",
                                    name = "Person",
                                    attributes =
                                        listOf(
                                            UmlProperty(id = "Person::name", name = "name", type = UmlTypeRef(name = "String")),
                                        ),
                                ),
                                UmlAssociation(
                                    id = "knows",
                                    name = "knows",
                                    ends =
                                        listOf(
                                            UmlAssociationEnd(typeId = "Person", role = "a"),
                                            UmlAssociationEnd(typeId = "Person", role = "b"),
                                        ),
                                ),
                                UmlInstanceSpecification(
                                    id = "p1",
                                    name = "p1",
                                    classifierIds = listOf("Person"),
                                    classifierNames = listOf("Person"),
                                    slots =
                                        listOf(
                                            UmlSlot(
                                                definingFeatureId = "Person::name",
                                                featureName = "name",
                                                values = listOf(UmlInstanceValue.Literal("\"Ann\"")),
                                                featureType = "String",
                                            ),
                                        ),
                                ),
                                UmlInstanceSpecification(
                                    id = "p2",
                                    name = "p2",
                                    classifierIds = listOf("Person"),
                                    classifierNames = listOf("Person"),
                                ),
                                UmlLink(id = "l1", associationId = "knows", sourceInstanceId = "p1", targetInstanceId = "p2"),
                                UmlStateMachine(
                                    id = "life",
                                    name = "life",
                                    vertices = listOf(UmlState(id = "s1", name = "S1"), UmlState(id = "s2", name = "S2")),
                                    transitions = listOf(UmlTransition(id = "t1", sourceId = "s1", targetId = "s2", trigger = "go()")),
                                ),
                            ),
                    ),
                name = "mixed",
            )

        test("the static facts of a mixed model survive; the instances are named as left out") {
            val trip = roundTrip(model)
            trip.first.xml shouldContain "uml:InstanceSpecification"
            canonicalFacts(xml = trip.second.xml) shouldBe canonicalFacts(xml = trip.first.xml)
            val summary = trip.imported.warnings.single { it.startsWith("OMG XMI import (") }
            summary shouldContain "uml:InstanceSpecification"
            summary shouldNotContain "uml:StateMachine"
            (trip.imported.model.root as KumlDiagram)
                .elements
                .filterIsInstance<UmlStateMachine>()
                .single()
                .transitions
                .single()
                .trigger shouldBe
                "go()"
        }
    })
