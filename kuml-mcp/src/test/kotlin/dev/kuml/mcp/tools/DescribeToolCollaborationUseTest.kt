package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** UML-0045: describe and list_elements name the collaboration uses and the representation. */
class DescribeToolCollaborationUseTest :
    FunSpec(body = {
        val script =
            """
            compositeStructureDiagram(name = "d") {
                val auth = collaboration(name = "Auth", id = "Auth") { role(name = "client", type = "User") }
                classOf(name = "S", id = "S") {
                    attribute(name = "user", type = "User")
                    collaborationUse(name = "login", type = auth) { bind(role = "client", to = "user") }
                    representation(name = "login")
                }
            }
            """.trimIndent()

        test("describe lists uses with bindings and the representation") {
            val text =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "S")
                        },
                    ).single()
                    .text
                    .orEmpty()
            text shouldContain "collaboration uses: login : Auth {client->user}"
            text shouldContain "representation: login"
        }

        test("list_elements shows the uses next to the classifier") {
            val text =
                ListElementsTool
                    .call(buildJsonObject { put("script", script) })
                    .single()
                    .text
                    .orEmpty()
            text shouldContain "collaborationUses=[login : Auth {client->user}]"
            text shouldContain "[UmlCollaboration] Auth"
        }
    })
