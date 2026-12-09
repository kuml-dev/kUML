package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationRole
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlRoleBinding
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** UML-0045: collaborations, collaboration uses, role bindings and representation in XMI (top level classifiers). */
class UmlCollaborationUseXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.COMPOSITE_STRUCTURE, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Pair<String, KumlDiagram> {
            val file = File.createTempFile("kuml-wave28-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to XmiImporter().import(file).root as KumlDiagram
        }

        val auth =
            UmlCollaboration(
                id = "Auth",
                name = "Auth",
                roles =
                    listOf(
                        UmlCollaborationRole(id = "Auth::client", name = "client", type = UmlTypeRef(name = "User")),
                        UmlCollaborationRole(id = "Auth::server", name = "server", type = UmlTypeRef(name = "Host")),
                    ),
            )

        fun system(vararg uses: UmlCollaborationUse) =
            UmlClass(
                id = "System",
                name = "System",
                attributes = listOf(UmlProperty(id = "System.user", name = "user", type = UmlTypeRef(name = "User"))),
                parts =
                    listOf(
                        UmlPart(id = "System::a", name = "a", type = UmlTypeRef(name = "Host")),
                        UmlPart(id = "System::b", name = "b", type = UmlTypeRef(name = "Host")),
                    ),
                collaborationUses = uses.toList(),
                representationId = uses.firstOrNull()?.id,
            )

        val connector = UmlConnector(id = "conn", end1Id = "System::a", end2Id = "System::b")
        val user = UmlClass(id = "User", name = "User")
        val host = UmlClass(id = "Host", name = "Host")

        test("a class with a use, bindings to an attribute and a part, and representation round-trips") {
            val use =
                UmlCollaborationUse(
                    id = "System::login",
                    name = "login",
                    typeId = "Auth",
                    roleBindings =
                        listOf(
                            UmlRoleBinding(roleId = "Auth::client", targetId = "System.user"),
                            UmlRoleBinding(roleId = "Auth::server", targetId = "System::b"),
                        ),
                )
            val (xml, back) = roundTrip(modelOf(auth, user, host, system(use), connector))
            xml shouldContain "collaborationUse"
            xml shouldContain "roleBinding"
            val collaboration = back.elements.filterIsInstance<UmlCollaboration>().single()
            collaboration.roles.map { it.id to it.name } shouldBe listOf("Auth::client" to "client", "Auth::server" to "server")
            collaboration.roles.map { it.type.name } shouldBe listOf("User", "Host")
            val imported = back.elements.filterIsInstance<UmlClass>().first { it.name == "System" }
            imported.collaborationUses shouldBe listOf(use)
            imported.representationId shouldBe "System::login"
            back.elements.filterIsInstance<UmlDependency>().shouldBeEmpty()
        }

        test("an interface and a collaboration as owner round-trip") {
            val iface =
                UmlInterface(
                    id = "Api",
                    name = "Api",
                    collaborationUses = listOf(UmlCollaborationUse(id = "Api::u", name = "u", typeId = "Auth")),
                    representationId = "Api::u",
                )
            val outer =
                auth.copy(collaborationUses = listOf(UmlCollaborationUse(id = "Auth::in", name = "in", typeId = "Auth")))
            val (_, back) = roundTrip(modelOf(outer, iface))
            back.elements.filterIsInstance<UmlInterface>().single().let {
                it.collaborationUses.map { u -> u.id to u.typeId } shouldBe listOf("Api::u" to "Auth")
                it.representationId shouldBe "Api::u"
            }
            back.elements
                .filterIsInstance<UmlCollaboration>()
                .single()
                .collaborationUses
                .map { it.id } shouldBe listOf("Auth::in")
        }

        test("an unresolvable binding target warns and does not fail; the use stays") {
            val use =
                UmlCollaborationUse(
                    id = "System::login",
                    name = "login",
                    typeId = "Auth",
                    roleBindings = listOf(UmlRoleBinding(roleId = "Auth::client", targetId = "nowhere")),
                )
            val converter = UmlToEmfConverter()
            converter.convert(modelOf(auth, user, host, system(use), connector))
            converter.warnings.any { it.contains("was left out") } shouldBe true
            val (_, back) = roundTrip(modelOf(auth, user, host, system(use), connector))
            back.elements
                .filterIsInstance<UmlClass>()
                .first { it.name == "System" }
                .collaborationUses
                .single()
                .roleBindings
                .shouldBeEmpty()
        }

        test("a component owner stays outside the export and is named in the warning") {
            val converter = UmlToEmfConverter()
            converter.convert(
                modelOf(
                    auth,
                    UmlComponent(
                        id = "C",
                        name = "C",
                        collaborationUses = listOf(UmlCollaborationUse(id = "C::u", name = "u", typeId = "Auth")),
                    ),
                ),
            )
            converter.warnings.shouldNotBeEmpty()
            converter.warnings.any { it.contains("UmlComponent") } shouldBe true
        }
    })
