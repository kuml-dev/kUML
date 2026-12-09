package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** UML-0055: describe and list_elements name node and artifact instances, also nested ones. */
class DescribeToolInstanceDeploymentTest :
    FunSpec(body = {
        val script =
            """
            deploymentDiagram(name = "d") {
                val server = nodeType(name = "Server")
                val jar = artifactType(name = "App.jar")
                nodeInstance(instanceOf = server, name = "server", id = "srv") {
                    artifactInstance(instanceOf = jar, name = "app", id = "app")
                }
            }
            """.trimIndent()

        test("describe shows kind, type and nested instances") {
            val text =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "srv")
                        },
                    ).single()
                    .text
                    .orEmpty()
            text shouldContain "Instance: server : Server (id: srv)"
            text shouldContain "kind: node"
            text shouldContain "app : App.jar (id: app, artifact)"
        }

        test("describe finds a nested instance by id") {
            val text =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "app")
                        },
                    ).single()
                    .text
                    .orEmpty()
            text shouldContain "kind: artifact"
        }

        test("list_elements summarises the instance with its kind and nested ids") {
            val text =
                ListElementsTool
                    .call(buildJsonObject { put("script", script) })
                    .single()
                    .text
                    .orEmpty()
            text shouldContain "kind=node type=Server deployed=[app (artifact)]"
        }
    })
