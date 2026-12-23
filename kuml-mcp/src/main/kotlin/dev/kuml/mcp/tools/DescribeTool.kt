package dev.kuml.mcp.tools

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.mcp.McpContent
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.McpToolDescriptor
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateable
import dev.kuml.uml.compartmentLines
import dev.kuml.uml.displayText
import dev.kuml.uml.inheritedTemplateParameters
import dev.kuml.uml.isBoundName
import dev.kuml.uml.isUntyped
import dev.kuml.uml.labelLines
import dev.kuml.uml.partLabel
import dev.kuml.uml.templateDisplayName
import dev.kuml.uml.templateSuffix
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

public object DescribeTool : McpTool {
    public override val descriptor: McpToolDescriptor =
        McpToolDescriptor(
            name = "kuml.describe",
            description =
                "Describe a specific model element by its ID: attributes, operations, relationships, and constraints " +
                    "(for a ui(...) wireframe: element type, properties, children and variant patches).",
            inputSchema =
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script") {
                            put("type", "string")
                            put("description", "kUML DSL script content.")
                        }
                        putJsonObject("elementId") {
                            put("type", "string")
                            put("description", "The ID of the element to describe. Use kuml.list_elements to discover IDs.")
                        }
                    }
                    putJsonArray("required") {
                        add(JsonPrimitive("script"))
                        add(JsonPrimitive("elementId"))
                    }
                },
        )

    public override fun call(arguments: JsonObject): List<McpContent> {
        val script =
            arguments["script"]?.jsonPrimitive?.content
                ?: throw IllegalArgumentException("Missing required argument: script")
        val elementId =
            arguments["elementId"]?.jsonPrimitive?.content
                ?: throw IllegalArgumentException("Missing required argument: elementId")

        val extracted = McpScriptEvaluator.extract(script = script, fileName = "describe.kuml.kts")
        if (extracted is ExtractedDiagram.Ui) {
            val text =
                UiElementDescription.describe(model = extracted.model, elementId = elementId)
                    ?: "Element '$elementId' not found. Use kuml.list_elements to list available IDs."
            return listOf(McpContent(type = "text", text = text))
        }
        val diagram =
            (extracted as? ExtractedDiagram.Uml)?.diagram
                ?: throw ScriptEvaluationException(
                    message =
                        "kuml.describe currently supports UML diagrams and UI wireframes. " +
                            "End the script with a `classDiagram { … }` / `diagram { … }` or `ui(...) { … }` expression.",
                )
        val element =
            (diagram.elements.firstOrNull { it.id == elementId } ?: findInstanceDeep(elements = diagram.elements, id = elementId))
                ?: return listOf(
                    McpContent(type = "text", text = "Element '$elementId' not found. Use kuml.list_elements to list available IDs."),
                )

        val sb = StringBuilder()
        val inherited =
            if (element is UmlTemplateable) {
                inheritedTemplateParameters(classifierId = element.id, elements = diagram.elements).inherited
            } else {
                emptyList()
            }
        when (element) {
            is UmlClass -> {
                sb.appendLine("Class: ${element.templateDisplayName()} (id: ${element.id})")
                if (element.isAbstract) sb.appendLine("  abstract: true")
                if (element.stereotypes.isNotEmpty()) sb.appendLine("  stereotypes: ${element.stereotypes.joinToString()}")
                if (element.attributes.isNotEmpty()) {
                    sb.appendLine("  Attributes:")
                    element.attributes.forEach { a ->
                        val staticMark = if (a.isStatic) " [static]" else ""
                        val readOnlyMark = if (a.isReadOnly) " [readOnly]" else ""
                        sb.appendLine("    - ${a.name}${if (a.type.isUntyped) "" else ": ${a.type.name}"}$staticMark$readOnlyMark")
                    }
                }
                if (element.operations.isNotEmpty()) {
                    sb.appendLine("  Operations:")
                    element.operations.forEach { op ->
                        val params = op.parameters.joinToString(", ") { "${it.name}: ${it.type.name}" }
                        sb.appendLine("    - ${op.name}${op.templateSuffix()}($params): ${op.returnType?.name ?: "void"}")
                        appendOperationExtras(sb = sb, op = op)
                    }
                }
                if (element.parts.isNotEmpty()) {
                    sb.appendLine("  Parts:")
                    element.parts.forEach { part -> sb.appendLine("    - ${partLabel(part)} (id: ${part.id})") }
                }
                if (element.constraints.isNotEmpty()) {
                    sb.appendLine("  Constraints:")
                    element.constraints.forEach { c -> sb.appendLine("    - ${c.name}: ${c.body}") }
                }
                val bindings =
                    diagram.elements
                        .filterIsInstance<UmlTemplateBinding>()
                        .filter { it.boundId == element.id || it.templateId == element.id }
                if (bindings.isNotEmpty()) {
                    sb.appendLine("  Template bindings:")
                    bindings.forEach { sb.appendLine("    - ${bindingText(it)}") }
                }
            }
            is UmlSubstitution -> {
                sb.appendLine("Substitution: ${element.id}")
                sb.appendLine("  client: ${element.clientId}  →  supplier: ${element.supplierId}")
            }
            is dev.kuml.uml.UmlDeploymentSpecification -> {
                sb.appendLine("Deployment specification: ${element.name} (id: ${element.id})")
                sb.appendLine("  deployment: ${element.deploymentId ?: "(none)"}")
                element.fileName?.let { sb.appendLine("  fileName: $it") }
                element.compartmentLines().forEach { sb.appendLine("  $it") }
            }
            is dev.kuml.uml.UmlDeploymentSpecLink -> {
                sb.appendLine("Deployment specification link: ${element.id}")
                sb.appendLine("  specification: ${element.specId}  →  artifact: ${element.clientId}")
            }
            is UmlManifestation -> {
                sb.appendLine("Manifestation: ${element.id}")
                sb.appendLine("  artifact: ${element.artifactId}  →  element: ${element.utilizedElementId}")
            }
            is UmlTemplateBinding -> {
                sb.appendLine("TemplateBinding: ${element.id}")
                sb.appendLine("  bound: ${element.boundId}  →  template: ${element.templateId}")
                if (element.isBoundName()) sb.appendLine("  style: boundName")
                element.substitutions.forEach { sb.appendLine("  substitution: ${it.formal} -> ${it.actual}") }
            }
            is UmlInterface -> {
                sb.appendLine("Interface: ${element.templateDisplayName()} (id: ${element.id})")
                if (element.attributes.isNotEmpty()) {
                    sb.appendLine("  Attributes:")
                    element.attributes.forEach { a -> sb.appendLine("    - ${a.name}${if (a.type.isUntyped) "" else ": ${a.type.name}"}") }
                }
                if (element.operations.isNotEmpty()) {
                    sb.appendLine("  Operations:")
                    element.operations.forEach { op ->
                        sb.appendLine("    - ${op.name}${op.templateSuffix()}(${op.parameters.joinToString { it.name }})")
                        appendOperationExtras(sb = sb, op = op)
                    }
                }
            }
            is UmlDataType -> {
                sb.appendLine("DataType: ${element.templateDisplayName()} (id: ${element.id})")
                if (element.attributes.isNotEmpty()) {
                    sb.appendLine("  Attributes:")
                    element.attributes.forEach { a -> sb.appendLine("    - ${a.name}${if (a.type.isUntyped) "" else ": ${a.type.name}"}") }
                }
                if (element.operations.isNotEmpty()) {
                    sb.appendLine("  Operations:")
                    element.operations.forEach { op ->
                        sb.appendLine("    - ${op.name}${op.templateSuffix()}(${op.parameters.joinToString { it.name }})")
                        appendOperationExtras(sb = sb, op = op)
                    }
                }
            }
            is UmlEnumeration -> {
                sb.appendLine("Enumeration: ${element.templateDisplayName()} (id: ${element.id})")
                sb.appendLine("  Literals: ${element.literals.joinToString { it.name }}")
            }
            is UmlAssociation -> {
                sb.appendLine("Association: ${element.id}")
                val source = element.ends.firstOrNull()?.typeId ?: "?"
                val target = element.ends.lastOrNull()?.typeId ?: "?"
                sb.appendLine("  source: $source  →  target: $target")
                sb.appendLine("  aggregation: ${element.aggregation}")
                appendOwnership(sb = sb, ends = element.ends)
            }
            is UmlGeneralization -> {
                sb.appendLine("Generalization: ${element.id}")
                sb.appendLine("  specific: ${element.specificId}  →  general: ${element.generalId}")
            }
            is dev.kuml.uml.UmlInstanceSpecification -> describeInstance(instance = element).forEach(sb::appendLine)
            else -> {
                sb.appendLine("${element::class.simpleName}: id=${element.id}")
                sb.appendLine("  (no detailed description available for this element type)")
                if (element is UmlTemplateable && element.templateParameters.isNotEmpty()) {
                    sb.appendLine("  template: ${element.templateDisplayName()}")
                }
                if (element is UmlAssociationClass) appendOwnership(sb = sb, ends = element.ends)
            }
        }

        if (element is UmlCollaborationUseOwner && element.collaborationUses.isNotEmpty()) {
            sb.appendLine(
                "  collaboration uses: ${collaborationUseSummaries(owner = element, elements = diagram.elements).joinToString("; ")}",
            )
        }
        if (element is UmlCollaborationUseOwner) representationName(element)?.let { sb.appendLine("  representation: $it") }

        if (inherited.isNotEmpty()) {
            sb.appendLine(
                "  inherited template parameters: " +
                    inherited.joinToString(", ") { "${it.parameter.displayText()} (from ${it.declaredById})" },
            )
        }

        return listOf(McpContent(type = "text", text = sb.toString().trimEnd()))
    }

    private fun bindingText(binding: UmlTemplateBinding): String =
        "${binding.boundId} -> ${binding.templateId} ${binding.labelLines().joinToString(" ")} (id: ${binding.id})" +
            if (binding.isBoundName()) " (style: boundName)" else ""

    /** One line per classifier-owned association end; nothing when no end carries the flag. */
    private fun appendOwnership(
        sb: StringBuilder,
        ends: List<UmlAssociationEnd>,
    ) {
        ends.forEachIndexed { i, end ->
            if (end.qualifiers.isNotEmpty()) {
                val side = if (i == 0) "source" else "target"
                val list = end.qualifiers.joinToString { if (it.type.name.isBlank()) it.name else "${it.name} : ${it.type.name}" }
                sb.appendLine("  $side end (typed ${end.typeId}): qualifiers $list (box at ${ends.getOrNull(1 - i)?.typeId ?: "?"})")
            }
        }
        if (ends.size != 2) return
        ends.forEachIndexed { i, end ->
            if (end.ownedByClassifier) {
                val side = if (i == 0) "source" else "target"
                sb.appendLine(
                    "  $side end (typed ${end.typeId}): owned by ${ends[1 - i].typeId} (ownership dot at ${end.typeId})",
                )
            }
        }
    }
}

/** Parameter sets and methods of an operation (UML-0050, UML-0048), one indented line each. */
private fun appendOperationExtras(
    sb: StringBuilder,
    op: dev.kuml.uml.UmlOperation,
) {
    val names = op.parameters.associate { it.id to it.name }
    op.parameterSets.forEach { set ->
        val members = set.parameterIds.joinToString(", ") { names[it] ?: it }
        val conditions = if (set.conditions.isEmpty()) "" else " [conditions ${set.conditions.size}]"
        sb.appendLine("        parameter set ${set.name}: $members$conditions")
    }
    if (op.methodIds.isNotEmpty()) sb.appendLine("        method: ${op.methodIds.joinToString(", ")}")
}
