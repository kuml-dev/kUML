package dev.kuml.mcp.tools

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.mcp.McpContent
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.McpToolDescriptor
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateable
import dev.kuml.uml.UmlUseCase
import dev.kuml.uml.inheritedTemplateParameters
import dev.kuml.uml.templateDisplayName
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

public object ListElementsTool : McpTool {
    public override val descriptor: McpToolDescriptor =
        McpToolDescriptor(
            name = "kuml.list_elements",
            description =
                "List all model elements (classifiers, relationships) in a kUML script, or the screens, regions, dialogs, " +
                    "variants and building blocks with their ids of a ui(...) wireframe script. Returns a human-readable summary.",
            inputSchema =
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script") {
                            put("type", "string")
                            put("description", "kUML DSL script content to inspect.")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("script")) }
                },
        )

    public override fun call(arguments: JsonObject): List<McpContent> {
        val script =
            arguments["script"]?.jsonPrimitive?.content
                ?: throw IllegalArgumentException("Missing required argument: script")

        val extracted = McpScriptEvaluator.extract(script = script, fileName = "list.kuml.kts")
        if (extracted is ExtractedDiagram.Ui) {
            return listOf(McpContent(type = "text", text = UiElementListing.render(model = extracted.model)))
        }
        val diagram = umlDiagram(extracted)
        val sb = StringBuilder()
        sb.appendLine("Diagram: ${diagram.name} (${diagram.elements.size} elements)")
        sb.appendLine()

        val classifiers =
            diagram.elements.filter {
                it is UmlClass ||
                    it is UmlInterface ||
                    it is UmlDataType ||
                    it is UmlEnumeration ||
                    it is UmlComponent ||
                    it is UmlUseCase ||
                    it is UmlCollaboration
            }
        val relationships =
            diagram.elements.filter {
                it is UmlAssociation ||
                    it is UmlGeneralization ||
                    it is UmlTemplateBinding ||
                    it is UmlSubstitution ||
                    it is UmlManifestation ||
                    it is dev.kuml.uml.UmlDeploymentSpecLink
            }
        val other = diagram.elements.filter { it !in classifiers && it !in relationships }

        if (classifiers.isNotEmpty()) {
            sb.appendLine("Classifiers (${classifiers.size}):")
            classifiers.forEach { el ->
                val type = el::class.simpleName ?: "Unknown"
                val name =
                    when (el) {
                        is UmlClass -> el.templateDisplayName()
                        is UmlInterface -> el.templateDisplayName()
                        is UmlDataType -> el.templateDisplayName()
                        is UmlEnumeration -> el.templateDisplayName()
                        is UmlComponent -> el.templateDisplayName()
                        is UmlUseCase -> el.name
                        is UmlCollaboration -> el.name
                        else -> el.id
                    }
                val inherited =
                    if (el is UmlTemplateable) {
                        inheritedTemplateParameters(classifierId = el.id, elements = diagram.elements).inherited
                    } else {
                        emptyList()
                    }
                val inheritedText =
                    if (inherited.isEmpty()) "" else " inheritedParameters=[${inherited.joinToString(", ") { it.parameter.name }}]"
                val uses =
                    if (el is UmlCollaborationUseOwner && el.collaborationUses.isNotEmpty()) {
                        " collaborationUses=[${collaborationUseSummaries(owner = el, elements = diagram.elements).joinToString("; ")}]"
                    } else {
                        ""
                    }
                sb.appendLine("  [$type] $name (id: ${el.id})$inheritedText$uses")
            }
            sb.appendLine()
        }

        if (relationships.isNotEmpty()) {
            sb.appendLine("Relationships (${relationships.size}):")
            relationships.forEach { el ->
                val type = el::class.simpleName ?: "Unknown"
                val detail =
                    when (el) {
                        is UmlTemplateBinding -> " ${el.boundId} -> ${el.templateId} «bind»"
                        is UmlSubstitution -> " ${el.clientId} -> ${el.supplierId} «substitute»"
                        is UmlManifestation -> " ${el.artifactId} -> ${el.utilizedElementId} «manifest»"
                        is dev.kuml.uml.UmlDeploymentSpecLink ->
                            " ${el.specId} -> ${el.clientId} ${dev.kuml.uml.UmlDeploymentSpecification.KEYWORD}"
                        else -> ""
                    }
                sb.appendLine("  [$type] id: ${el.id}$detail")
            }
            sb.appendLine()
        }

        if (other.isNotEmpty()) {
            sb.appendLine("Other elements (${other.size}):")
            other.forEach { el ->
                val summary = (el as? dev.kuml.uml.UmlInstanceSpecification)?.let { deploymentInstanceSummary(instance = it) }.orEmpty()
                val spec =
                    (el as? dev.kuml.uml.UmlDeploymentSpecification)
                        ?.let { " ${dev.kuml.uml.UmlDeploymentSpecification.KEYWORD} @ ${it.deploymentId ?: "(no deployment)"}" }
                        .orEmpty()
                sb.appendLine("  [${el::class.simpleName}] id: ${el.id}${if (summary.isEmpty()) "" else " $summary"}$spec")
            }
        }

        return listOf(McpContent(type = "text", text = sb.toString().trimEnd()))
    }

    private fun umlDiagram(extracted: ExtractedDiagram): KumlDiagram =
        (extracted as? ExtractedDiagram.Uml)?.diagram
            ?: throw ScriptEvaluationException(
                message =
                    "kuml.list_elements currently supports UML diagrams and UI wireframes. " +
                        "End the script with a `classDiagram { … }` / `diagram { … }` or `ui(...) { … }` expression.",
            )
}
