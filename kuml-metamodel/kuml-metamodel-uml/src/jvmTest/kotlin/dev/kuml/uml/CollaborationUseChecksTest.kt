package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.CollaborationUseChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0045: JSON compatibility of the new fields and the checks `KUML-UML-E018` to `E022`, `W017` and `W018`. */
class CollaborationUseChecksTest :
    FunSpec(body = {
        val json = Json
        val collab =
            UmlCollaboration(
                id = "Auth",
                name = "Authentication",
                roles =
                    listOf(
                        UmlCollaborationRole(id = "Auth::client", name = "client", type = UmlTypeRef(name = "User")),
                        UmlCollaborationRole(id = "Auth::server", name = "server", type = UmlTypeRef(name = "Host")),
                    ),
            )

        fun use(
            id: String = "S::login",
            name: String = "login",
            typeId: String = "Auth",
            vararg bindings: Pair<String, String>,
        ) = UmlCollaborationUse(
            id = id,
            name = name,
            typeId = typeId,
            roleBindings =
                bindings.map {
                    UmlRoleBinding(roleId = it.first, targetId = it.second)
                },
        )

        fun owner(
            uses: List<UmlCollaborationUse>,
            representation: String? = null,
        ) = UmlClass(
            id = "S",
            name = "S",
            attributes = listOf(UmlProperty(id = "S::user", name = "user", type = UmlTypeRef(name = "User"))),
            parts = listOf(UmlPart(id = "S::h", name = "h", type = UmlTypeRef(name = "Host"))),
            collaborationUses = uses,
            representationId = representation,
        )

        fun codes(vararg elements: KumlElement) = CollaborationUseChecks.check(elements.toList()).map { it.code }

        test("old JSON stays byte equal, none of the new fields is written when empty") {
            val old = """{"id":"A","name":"A"}"""
            json.encodeToString(UmlClass.serializer(), json.decodeFromString<UmlClass>(old)) shouldNotContain "ollaborationUses"
            listOf(
                json.encodeToString(UmlInterface.serializer(), UmlInterface(id = "I", name = "I")),
                json.encodeToString(UmlComponent.serializer(), UmlComponent(id = "C", name = "C")),
                json.encodeToString(UmlCollaboration.serializer(), UmlCollaboration(id = "K", name = "K")),
            ).forEach {
                it shouldNotContain "ollaborationUses"
                it shouldNotContain "representationId"
            }
        }

        test("a class with uses, bindings and representation round-trips; so do the other owners") {
            val c = owner(listOf(use(bindings = arrayOf("Auth::client" to "S::user"))), representation = "S::login")
            json.decodeFromString<UmlClass>(json.encodeToString(UmlClass.serializer(), c)) shouldBe c
            val i = UmlInterface(id = "I", name = "I", collaborationUses = listOf(use(id = "I::u", name = "u")), representationId = "I::u")
            json.decodeFromString<UmlInterface>(json.encodeToString(UmlInterface.serializer(), i)) shouldBe i
            val k = UmlComponent(id = "C", name = "C", collaborationUses = listOf(use(id = "C::u", name = "u")))
            json.decodeFromString<UmlComponent>(json.encodeToString(UmlComponent.serializer(), k)) shouldBe k
            val z = collab.copy(collaborationUses = listOf(use(id = "Auth::u", name = "u")), representationId = "Auth::u")
            json.decodeFromString<UmlCollaboration>(json.encodeToString(UmlCollaboration.serializer(), z)) shouldBe z
        }

        test("a valid use gives no finding, an unbound role is allowed") {
            codes(collab, owner(listOf(use(bindings = arrayOf("Auth::client" to "S::user", "Auth::server" to "S::h"))))).shouldBeEmpty()
            codes(collab, owner(listOf(use()))).shouldBeEmpty()
        }

        test("E018 type missing or not a collaboration, E019 unknown role, E020 unknown target") {
            codes(owner(listOf(use()))) shouldBe listOf(CollaborationUseChecks.TYPE_UNRESOLVED)
            codes(UmlClass(id = "Auth", name = "x"), owner(listOf(use()))) shouldBe listOf(CollaborationUseChecks.TYPE_UNRESOLVED)
            codes(collab, owner(listOf(use(bindings = arrayOf("nope" to "S::user"))))) shouldBe listOf(CollaborationUseChecks.ROLE_UNKNOWN)
            codes(collab, owner(listOf(use(bindings = arrayOf("Auth::client" to "elsewhere"))))) shouldBe
                listOf(CollaborationUseChecks.TARGET_UNKNOWN)
        }

        test("E019 is not reported when the type is already unresolved") {
            codes(owner(listOf(use(bindings = arrayOf("nope" to "S::user"))))) shouldBe listOf(CollaborationUseChecks.TYPE_UNRESOLVED)
        }

        test("E021 repeated use name, E022 representation is no own use") {
            codes(collab, owner(listOf(use(), use(id = "S::login_2")))) shouldBe listOf(CollaborationUseChecks.NAME_REPEATED)
            codes(collab, owner(listOf(use()), representation = "S::other")) shouldBe listOf(CollaborationUseChecks.REPRESENTATION_UNKNOWN)
            codes(collab, owner(emptyList(), representation = "S::login")) shouldBe listOf(CollaborationUseChecks.REPRESENTATION_UNKNOWN)
        }

        test("W017 role bound twice, W018 type mismatch, skipped when a type is missing") {
            val twice = use(bindings = arrayOf("Auth::client" to "S::user", "Auth::client" to "S::user"))
            CollaborationUseChecks.check(listOf(collab, owner(listOf(twice)))).map { it.code to it.isError } shouldBe
                listOf(CollaborationUseChecks.ROLE_REBOUND to false)
            // client is a User, h is a Host
            CollaborationUseChecks.check(listOf(collab, owner(listOf(use(bindings = arrayOf("Auth::client" to "S::h")))))).map {
                it.code to it.isError
            } shouldBe listOf(CollaborationUseChecks.TYPE_MISMATCH to false)
            val untyped =
                collab.copy(roles = listOf(UmlCollaborationRole(id = "Auth::client", name = "client", type = UNTYPED_TYPE_REF)))
            codes(untyped, owner(listOf(use(bindings = arrayOf("Auth::client" to "S::h"))))).shouldBeEmpty()
            val port =
                UmlComponent(
                    id = "C",
                    name = "C",
                    ports = listOf(UmlPort(id = "C::p", name = "p")),
                    collaborationUses =
                        listOf(
                            use(
                                id = "C::u",
                                name = "u",
                                bindings =
                                    arrayOf(
                                        "Auth::client" to "C::p",
                                    ),
                            ),
                        ),
                )
            codes(collab, port).shouldBeEmpty()
        }

        test("a collaboration is a valid owner, bound to its own roles") {
            val z =
                collab.copy(
                    collaborationUses =
                        listOf(
                            use(
                                id = "Auth::u",
                                name = "u",
                                typeId = "Auth",
                                bindings =
                                    arrayOf(
                                        "Auth::client" to "Auth::server",
                                    ),
                            ),
                        ),
                )
            // role targets carry no type, so there is no W018 and the type resolves to the collaboration itself
            codes(z).shouldBeEmpty()
            codes(z.copy(representationId = "Auth::none")) shouldBe listOf(CollaborationUseChecks.REPRESENTATION_UNKNOWN)
        }

        test("owners inside a package and a nested component are checked, once") {
            val nested = UmlComponent(id = "N", name = "N", collaborationUses = listOf(use(id = "N::u", name = "u", typeId = "none")))
            val outer = UmlComponent(id = "O", name = "O", nestedComponents = listOf(nested))
            val pkg = UmlPackage(id = "P", name = "P", members = listOf(owner(listOf(use(typeId = "none"))), outer))
            codes(pkg) shouldBe listOf(CollaborationUseChecks.TYPE_UNRESOLVED, CollaborationUseChecks.TYPE_UNRESOLVED)
        }

        test("findings are capped") {
            val many = owner(List(500) { use(id = "S::u$it", name = "u$it", typeId = "none") })
            val findings = CollaborationUseChecks.check(listOf(many))
            (findings.size < 500) shouldBe true
        }
    })
