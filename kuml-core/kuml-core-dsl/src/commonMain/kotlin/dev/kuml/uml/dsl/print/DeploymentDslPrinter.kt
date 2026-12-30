package dev.kuml.uml.dsl.print

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.dsl.print.UmlModelDslPrinter.quote

/**
 * Prints a deployment diagram as a `deploymentDiagram(name = …) { }` script (compiler dialect), at both levels:
 * nodes, devices, execution environments and artifacts, and (UML-0055) instances of them. Types of instances are
 * declared with `nodeType`/`deviceType`/`executionEnvironmentType`/`artifactType`, instances with
 * `nodeInstance`/`artifactInstance`; every instance and type carries its explicit `id`, so the script reads back
 * to the same model. Order: types, elements, then relationships.
 *
 * Ids go through [quote] in comments too: a line break in a raw id would end the comment and turn the rest into
 * code.
 *
 * Not printed (reported as `// TODO` lines): a second or further classifier of an instance, nested elements that are
 * not nodes or artifacts, a relationship end that is not an element of the diagram. Layout hints, stereotypes
 * and metadata of nodes and instances are not printed.
 */
internal object DeploymentDslPrinter {
    fun print(diagram: KumlDiagram): String = Run(diagram).print()

    private class Run(
        private val diagram: KumlDiagram,
    ) {
        private val sb = StringBuilder()
        private val elements = diagram.elements
        private val dependencies = elements.filterIsInstance<UmlDependency>()
        private val paths = elements.filterIsInstance<UmlCommunicationPath>()
        private val manifestations = elements.filterIsInstance<UmlManifestation>()
        private val specs = elements.filterIsInstance<UmlDeploymentSpecification>()
        private val specDeploymentIds: Set<String> = specs.mapNotNullTo(HashSet()) { it.deploymentId }
        private val referenced: Set<String> =
            (
                dependencies.flatMap { listOf(it.clientId, it.supplierId) } +
                    paths.flatMap { listOf(it.end1Id, it.end2Id) } +
                    manifestations.flatMap { listOf(it.artifactId, it.utilizedElementId) }
            ).toSet()
        private val vars = linkedMapOf<String, String>()
        private val nestedVars = mutableSetOf<String>()
        private val typeVars = linkedMapOf<Pair<String, String>, String>()
        private val instanceIds = mutableSetOf<String>()
        private val typeLevelIds = mutableSetOf<String>()

        private fun varOf(id: String): String = vars.getOrPut(id) { "v${vars.size}" }

        /** `v0 = ` / `val v0 = ` / nothing, depending on whether the element is referenced and where it is declared. */
        private fun assign(id: String): String =
            when {
                id in nestedVars -> "${varOf(id)} = "
                id in referenced -> "val ${varOf(id)} = "
                else -> ""
            }

        private fun ref(id: String): String = if (id in nestedVars) "${varOf(id)}!!" else varOf(id)

        fun print(): String {
            sb.appendLine("deploymentDiagram(name = ${quote(diagram.name)}) {")
            val top = elements.filterIsInstance<UmlInstanceSpecification>()
            top.forEach { declareTypes(instance = it) }
            top.forEach { scanInstance(instance = it, nested = false) }
            elements.filterIsInstance<UmlNode>().forEach { scanNode(node = it, nested = false) }
            elements.filterIsInstance<UmlArtifact>().forEach { typeLevelIds += it.id }
            elements.filterIsInstance<UmlComponent>().forEach { typeLevelIds += it.id }
            for (id in nestedVars) sb.appendLine("    var ${varOf(id)}: ${nestedType(id)}? = null")
            for (element in elements) {
                when (element) {
                    is UmlNode -> printNode(node = element, indent = "    ")
                    is UmlArtifact -> printArtifact(artifact = element, indent = "    ")
                    is UmlComponent ->
                        sb.appendLine("    ${assign(element.id)}component(name = ${quote(element.name)}, id = ${quote(element.id)})")
                    is UmlInstanceSpecification -> printInstance(instance = element, indent = "    ")
                    else -> Unit
                }
            }
            printRelationships()
            UmlModelDslPrinter.printComments(sb = sb, elements = elements)
            sb.appendLine("}")
            return sb.toString()
        }

        private fun nestedType(id: String): String =
            when (id) {
                in nestedArtifactIds -> "dev.kuml.uml.UmlArtifact"
                in nestedNodeIds -> "dev.kuml.uml.UmlNode"
                else -> "dev.kuml.uml.UmlInstanceSpecification"
            }

        private val nestedArtifactIds = mutableSetOf<String>()
        private val nestedNodeIds = mutableSetOf<String>()

        private fun scanInstance(
            instance: UmlInstanceSpecification,
            nested: Boolean,
        ) {
            instanceIds += instance.id
            if (nested && instance.id in referenced) nestedVars += instance.id
            instance.deployedInstances.forEach { scanInstance(instance = it, nested = true) }
        }

        private fun scanNode(
            node: UmlNode,
            nested: Boolean,
        ) {
            typeLevelIds += node.id
            if (nested && node.id in referenced) {
                nestedVars += node.id
                nestedNodeIds += node.id
            }
            node.artifacts.forEach {
                typeLevelIds += it.id
                if (it.id in referenced) {
                    nestedVars += it.id
                    nestedArtifactIds += it.id
                }
            }
            node.children.filterIsInstance<UmlNode>().forEach { scanNode(node = it, nested = true) }
        }

        private fun kindKey(kind: UmlDeploymentInstanceKind): String =
            if (kind ==
                UmlDeploymentInstanceKind.ARTIFACT
            ) {
                "artifact"
            } else {
                kind.name
            }

        private fun declareTypes(instance: UmlInstanceSpecification) {
            val kind = instance.deploymentKind
            val typeId = instance.classifierIds.firstOrNull()
            val typeName = instance.classifierNames.firstOrNull()
            if (kind != null && typeId != null && typeName != null && (kindKey(kind = kind) to typeId) !in typeVars) {
                val name = "t${typeVars.size}"
                typeVars[kindKey(kind = kind) to typeId] = name
                val fn =
                    when (kind) {
                        UmlDeploymentInstanceKind.NODE -> "nodeType"
                        UmlDeploymentInstanceKind.DEVICE -> "deviceType"
                        UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT -> "executionEnvironmentType"
                        UmlDeploymentInstanceKind.ARTIFACT -> "artifactType"
                    }
                sb.appendLine("    val $name = $fn(name = ${quote(typeName)}, id = ${quote(typeId)})")
            }
            instance.deployedInstances.forEach { declareTypes(instance = it) }
        }

        private fun printArtifact(
            artifact: UmlArtifact,
            indent: String,
        ) {
            val file = artifact.fileName?.let { ", fileName = ${quote(it)}" } ?: ""
            sb.appendLine("$indent${assign(artifact.id)}artifact(name = ${quote(artifact.name)}$file)")
        }

        private fun printNode(
            node: UmlNode,
            indent: String,
        ) {
            val fn =
                when (node.nodeKind) {
                    "device" -> "device"
                    "executionEnvironment" -> "executionEnvironment"
                    else -> "node"
                }
            if (node.artifacts.isEmpty() && node.children.isEmpty()) {
                sb.appendLine("$indent${assign(node.id)}$fn(name = ${quote(node.name)})")
                return
            }
            sb.appendLine("$indent${assign(node.id)}$fn(name = ${quote(node.name)}) {")
            node.artifacts.forEach { printArtifact(artifact = it, indent = "$indent    ") }
            node.children.forEach { child ->
                if (child is UmlNode) {
                    printNode(node = child, indent = "$indent    ")
                } else {
                    sb.appendLine("$indent    // TODO: nested element ${quote(child.id)} not represented")
                }
            }
            sb.appendLine("$indent}")
        }

        private fun printInstance(
            instance: UmlInstanceSpecification,
            indent: String,
        ) {
            val kind = instance.deploymentKind ?: return
            if (instance.classifierIds.size > 1) {
                sb.appendLine(
                    "$indent// TODO: ${instance.classifierIds.size - 1} further classifier(s) of ${quote(instance.id)} not represented",
                )
            }
            val args = mutableListOf<String>()
            instance.classifierIds
                .firstOrNull()
                ?.let { typeVars[kindKey(kind = kind) to it] }
                ?.let { args += "instanceOf = $it" }
            if (instance.name.isNotEmpty()) args += "name = ${quote(instance.name)}"
            args += "id = ${quote(instance.id)}"
            val fn = if (kind == UmlDeploymentInstanceKind.ARTIFACT) "artifactInstance" else "nodeInstance"
            val hasBody = instance.slots.isNotEmpty() || instance.specification != null || instance.deployedInstances.isNotEmpty()
            if (!hasBody) {
                sb.appendLine("$indent${assign(instance.id)}$fn(${args.joinToString(", ")})")
                return
            }
            sb.appendLine("$indent${assign(instance.id)}$fn(${args.joinToString(", ")}) {")
            instance.specification?.let { sb.appendLine("$indent    value(${valueText(value = it)})") }
            instance.slots.forEach {
                sb.appendLine("$indent    slot(feature = ${quote(it.featureName)}, values = ${valuesText(it)})")
            }
            instance.deployedInstances.forEach { printInstance(instance = it, indent = "$indent    ") }
            sb.appendLine("$indent}")
        }

        private fun printRelationships() {
            for (d in dependencies) {
                val bothInstances = d.clientId in instanceIds && d.supplierId in instanceIds
                val bothTypes = d.clientId in typeLevelIds && d.supplierId in typeLevelIds
                when {
                    d.name == "«deploy»" && bothInstances ->
                        sb.appendLine(
                            "    ${deployAssign(d)}deploy(artifact = ${ref(id = d.clientId)}, target = ${ref(id = d.supplierId)})",
                        )
                    d.name == "«deploy»" && bothTypes ->
                        sb.appendLine(
                            "    ${deployAssign(d)}deploy(artifact = ${ref(id = d.clientId)}, node = ${ref(id = d.supplierId)})",
                        )
                    else -> UmlModelDslPrinter.printDependency(sb = sb, d = d)
                }
            }
            for (spec in specs) printSpec(spec = spec)
            for (m in manifestations) {
                if (m.artifactId in typeLevelIds && m.utilizedElementId in typeLevelIds) {
                    val name = m.name?.let { ", name = ${quote(it)}" } ?: ""
                    sb.appendLine("    manifest(artifact = ${ref(id = m.artifactId)}, element = ${ref(id = m.utilizedElementId)}$name)")
                } else {
                    sb.appendLine("    // TODO: manifestation ${quote(m.id)} not represented")
                }
            }
            for (p in paths) {
                if (p.end1Id in typeLevelIds && p.end2Id in typeLevelIds) {
                    val name = p.name?.let { ", name = ${quote(it)}" } ?: ""
                    sb.appendLine("    communicationPath(end1 = ${ref(id = p.end1Id)}, end2 = ${ref(id = p.end2Id)}$name)")
                } else {
                    sb.appendLine("    // TODO: communication path ${quote(p.id)} not represented")
                }
            }
        }

        /** `val v3 = ` for a deployment that a specification refers to, so that the script can pass it on. */
        private fun deployAssign(d: UmlDependency): String = if (d.id in specDeploymentIds) "val ${varOf(d.id)} = " else ""

        private fun printSpec(spec: UmlDeploymentSpecification) {
            val deployment = dependencies.firstOrNull { it.id == spec.deploymentId && it.name == "«deploy»" }
            val representable =
                spec.deploymentId == null ||
                    (
                        deployment != null &&
                            (
                                (deployment.clientId in instanceIds && deployment.supplierId in instanceIds) ||
                                    (deployment.clientId in typeLevelIds && deployment.supplierId in typeLevelIds)
                            )
                    )
            if (!representable) {
                sb.appendLine("    // TODO: deployment specification ${quote(spec.id)} not represented")
                return
            }
            val args = mutableListOf("name = ${quote(spec.name)}")
            if (deployment != null) args += "deployment = ${varOf(deployment.id)}"
            spec.fileName?.let { args += "fileName = ${quote(it)}" }
            spec.deploymentLocation?.let { args += "deploymentLocation = ${quote(it)}" }
            spec.executionLocation?.let { args += "executionLocation = ${quote(it)}" }
            if (spec.properties.isEmpty()) {
                sb.appendLine("    deploymentSpec(${args.joinToString(", ")})")
                return
            }
            sb.appendLine("    deploymentSpec(${args.joinToString(", ")}) {")
            for (p in spec.properties) {
                val parts = mutableListOf("name = ${quote(p.name)}")
                p.type?.let { parts += "type = ${quote(it)}" }
                p.value?.let { parts += "value = ${quote(it)}" }
                sb.appendLine("        property(${parts.joinToString(", ")})")
            }
            sb.appendLine("    }")
        }

        private fun valueText(value: UmlInstanceValue): String =
            when (value) {
                is UmlInstanceValue.Literal -> "literal(${quote(value.text)})"
                is UmlInstanceValue.InstanceRef -> "dev.kuml.uml.UmlInstanceValue.InstanceRef(${quote(value.instanceId)})"
                UmlInstanceValue.Null -> "nullValue"
            }

        private fun valuesText(slot: UmlSlot): String = "listOf(${slot.values.joinToString(", ") { valueText(value = it) }})"
    }
}
