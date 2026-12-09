package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.componentDiagram
import dev.kuml.core.dsl.compositeStructureDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlRoleBinding
import dev.kuml.uml.constraint.CollaborationUseChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0045: `collaborationUse(...)`, `bind(...)` and `representation(...)` and their resolution. */
class UmlCollaborationUseDslTest :
    FunSpec(body = {
        test("handle form resolves role and feature names, also features declared after the use") {
            val diagram =
                compositeStructureDiagram(name = "d") {
                    val auth =
                        collaboration(name = "Auth") {
                            role(name = "client", type = "User")
                            role(name = "server", type = "Host")
                        }
                    classOf(name = "System") {
                        collaborationUse(name = "login", type = auth) {
                            bind(role = "client", to = "user")
                            bind(role = "server", to = "host")
                        }
                        representation(name = "login")
                        attribute(name = "user", type = "User")
                        part(name = "host", type = "Host")
                    }
                }
            val system = diagram.elements.filterIsInstance<UmlClass>().single()
            val use = system.collaborationUses.single()
            use.id shouldBe "System::login"
            use.typeId shouldBe "Auth"
            use.roleBindings shouldBe
                listOf(
                    UmlRoleBinding(roleId = "Auth::client", targetId = "System::user"),
                    UmlRoleBinding(roleId = "Auth::server", targetId = "System::host"),
                )
            system.representationId shouldBe "System::login"
        }

        test("string form keeps role ids raw, an unresolvable type or target does not throw and validation reports it") {
            val diagram =
                classDiagram(name = "d") {
                    classOf(name = "A") {
                        collaborationUse(name = "u", type = "Missing") { bind(role = "r", to = "nowhere") }
                    }
                }
            val a = diagram.elements.filterIsInstance<UmlClass>().single()
            a.collaborationUses.single().roleBindings shouldBe listOf(UmlRoleBinding(roleId = "r", targetId = "nowhere"))
            CollaborationUseChecks.check(diagram.elements).map { it.code } shouldBe
                listOf(CollaborationUseChecks.TYPE_UNRESOLVED, CollaborationUseChecks.TARGET_UNKNOWN)
        }

        test("the last representation call wins, duplicate names get distinct ids and E021") {
            val diagram =
                classDiagram(name = "d") {
                    classOf(name = "A") {
                        collaborationUse(name = "u", type = "K")
                        collaborationUse(name = "u", type = "K")
                        collaborationUse(name = "v", type = "K")
                        representation(name = "u")
                        representation(name = "v")
                    }
                }
            val a = diagram.elements.filterIsInstance<UmlClass>().single()
            a.collaborationUses
                .map { it.id }
                .toSet()
                .size shouldBe 3
            a.representationId shouldBe "A::v"
            CollaborationUseChecks.check(diagram.elements).map { it.code }.contains(CollaborationUseChecks.NAME_REPEATED) shouldBe true
        }

        test("interface, component and collaboration owners") {
            val ifaceDiagram =
                classDiagram(name = "d") {
                    interfaceOf(name = "I") {
                        attribute(name = "x", type = "Int")
                        collaborationUse(name = "u", type = "K") { bind(role = "r", to = "x") }
                    }
                }
            ifaceDiagram.elements
                .filterIsInstance<UmlInterface>()
                .single()
                .collaborationUses
                .single()
                .roleBindings
                .single()
                .targetId shouldBe
                "I::x"
            val comp =
                componentDiagram(name = "c") {
                    component(name = "C") {
                        port(name = "p")
                        collaborationUse(name = "u", type = "K") { bind(role = "r", to = "p") }
                    }
                }
            comp.elements
                .filterIsInstance<UmlComponent>()
                .single()
                .collaborationUses
                .single()
                .roleBindings
                .single()
                .targetId shouldBe
                "C::p"
            val coll =
                compositeStructureDiagram(name = "k") {
                    collaboration(name = "K") {
                        role(name = "a", type = "T")
                        collaborationUse(name = "inner", type = "K") { bind(role = "a", to = "a") }
                    }
                }
            val k = coll.elements.filterIsInstance<UmlCollaboration>().single()
            k.collaborationUses
                .single()
                .roleBindings
                .single()
                .targetId shouldBe "K::a"
        }
    })
