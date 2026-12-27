package dev.kuml.uml.constraint

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlConnectorEnds
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlInstanceValueFormat
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateable
import dev.kuml.uml.isBoundName

/** Diagnostic codes of the UML reference checks. */
public object UmlFindingCodes {
    public const val UNRESOLVED_INSTANCE_REF: String = "KUML-UML-W001"
    public const val CONNECTOR_NOT_DRAWN: String = "KUML-UML-W002"
    public const val GSET_UNKNOWN_MEMBER: String = "KUML-UML-W003"
    public const val GSET_MIXED_GENERAL: String = "KUML-UML-W004"
    public const val GSET_UNKNOWN_POWERTYPE: String = "KUML-UML-W005"
    public const val GSET_EMPTY: String = "KUML-UML-W006"
    public const val GSET_SHARED_CONFLICT: String = "KUML-UML-W007"
    public const val SLOT_REPEATED: String = "KUML-UML-W008"
    public const val CLASSIFIER_FINAL_PARENT: String = "KUML-UML-E001"
    public const val PROPERTY_DERIVED_UNION_NOT_DERIVED: String = "KUML-UML-E002"
    public const val PROPERTY_DERIVED_UNION_NOT_READONLY: String = "KUML-UML-E003"
    public const val PARAM_EFFECT_DIRECTION: String = "KUML-UML-E004"
    public const val PARAM_INPUT_EXCEPTION: String = "KUML-UML-E005"
    public const val PARAM_STREAM_AND_EXCEPTION: String = "KUML-UML-E006"
    public const val GSET_POWERTYPE_IN_HIERARCHY: String = "KUML-UML-E007"
    public const val CLASSIFIER_DATATYPE_GENERALIZATION: String = "KUML-UML-E014"
    public const val DUPLICATE_TEMPLATE_PARAMETER: String = "DUPLICATE_TEMPLATE_PARAMETER"
    public const val UNKNOWN_TEMPLATE_PARAMETER: String = "UNKNOWN_TEMPLATE_PARAMETER"
    public const val DUPLICATE_TEMPLATE_SUBSTITUTION: String = "DUPLICATE_TEMPLATE_SUBSTITUTION"
    public const val BOUND_NAME_WITHOUT_SUBSTITUTION: String = "BOUND_NAME_WITHOUT_SUBSTITUTION"
    public const val BOUND_NAME_DUPLICATE: String = "BOUND_NAME_DUPLICATE"
}

/** One finding; [message] names IDs and feature names only, never values or note texts. [isError] is `true` for rule violations (`KUML-UML-E...`). */
public data class UmlReferenceFinding(
    val code: String,
    val subjectId: String,
    val message: String,
    val isError: Boolean = false,
)

/** Pure model checks for references that a renderer cannot draw as meant. */
public object UmlReferenceChecks {
    /** Upper bound of findings per check; one summary finding replaces the rest. */
    public const val MAX_FINDINGS: Int = 200

    /** `KUML-UML-W001`: a slot or the instance value refers to an instance that is not part of the diagram. */
    public fun unresolvedInstanceRefs(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val instances: Map<String, UmlInstanceSpecification> = UmlInstanceValueFormat.instancesById(elements)

        fun unresolved(
            instance: UmlInstanceSpecification,
            value: UmlInstanceValue?,
            subject: String,
        ): UmlReferenceFinding? {
            val ref = value as? UmlInstanceValue.InstanceRef ?: return null
            if (ref.instanceId in instances) return null
            return UmlReferenceFinding(
                code = UmlFindingCodes.UNRESOLVED_INSTANCE_REF,
                subjectId = instance.id,
                message = "$subject of instance '${instance.id}' refers to '${ref.instanceId}', which is not an instance of this diagram.",
            )
        }
        val findings =
            instances.values.flatMap { instance ->
                listOfNotNull(unresolved(instance = instance, value = instance.specification, subject = "specification")) +
                    instance.slots.flatMap { slot ->
                        slot.values.mapNotNull { value ->
                            unresolved(instance = instance, value = value, subject = "slot '${slot.featureName}'")
                        }
                    }
            }
        return capped(findings = findings, code = UmlFindingCodes.UNRESOLVED_INSTANCE_REF)
    }

    /**
     * `KUML-UML-W008` (UML-0054): an instance holds two slots for the same feature. The DSL merges repeated
     * `slot(...)` calls into one multi-valued slot, so this only appears in models from older files or other tools.
     */
    public fun repeatedSlots(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val findings =
            UmlInstanceValueFormat.instancesById(elements).values.flatMap { instance ->
                instance.slots
                    .groupBy { it.definingFeatureId.ifEmpty { it.featureName } }
                    .filterValues { it.size > 1 }
                    .values
                    .map { slots ->
                        UmlReferenceFinding(
                            code = UmlFindingCodes.SLOT_REPEATED,
                            subjectId = instance.id,
                            message =
                                "Slot '${slots.first().featureName}' of instance '${instance.id}' is set ${slots.size} times " +
                                    "and is drawn as separate lines; use slot(feature, values = listOf(...)) for several values.",
                        )
                    }
            }
        return capped(findings = findings, code = UmlFindingCodes.SLOT_REPEATED)
    }

    /**
     * `KUML-UML-W002`: a connector the diagram does not draw. In every diagram type: an end that names no
     * element, component or port. In composite structure and component diagrams also a connector that
     * touches a nested part but does not stay inside one top-level component (or joins a part to itself).
     */
    public fun undrawableConnectors(
        elements: List<KumlElement>,
        diagramType: DiagramType,
    ): List<UmlReferenceFinding> {
        val connectors = elements.filterIsInstance<UmlConnector>()
        if (connectors.isEmpty()) return emptyList()
        val components = UmlConnectorEnds.componentsById(elements)
        val otherIds = elementIds(elements)
        val partOwners = UmlConnectorEnds.partOwnersById(elements)
        val composite = diagramType == DiagramType.COMPOSITE_STRUCTURE || diagramType == DiagramType.COMPONENT
        // Component ID to the top-level component that contains it, and the IDs of all nested parts.
        val rootOf = mutableMapOf<String, String>()
        val nested = mutableSetOf<String>()
        elements.filterIsInstance<UmlComponent>().forEach { root ->
            UmlConnectorEnds.componentsById(listOf(root)).keys.forEach { id -> rootOf[id] = root.id }
        }
        components.values.forEach { component -> component.nestedComponents.forEach { nested += it.id } }

        fun finding(
            connector: UmlConnector,
            reason: String,
        ) = UmlReferenceFinding(
            code = UmlFindingCodes.CONNECTOR_NOT_DRAWN,
            subjectId = connector.id,
            message = "connector '${connector.id}' is not drawn: $reason",
        )

        // UML-0009: a connector that touches a part must join two different parts of one class.
        fun partFinding(
            connector: UmlConnector,
            ends: List<String>,
        ): UmlReferenceFinding? {
            val portEnd = ends.firstOrNull { it !in partOwners && UmlConnectorEnds.partIdOf(endId = it, partOwners = partOwners) != null }
            val owners = ends.map { partOwners[it] }
            return when {
                portEnd != null -> finding(connector, "ports on parts are not supported ('$portEnd').")
                owners.any { it == null } || owners[0] != owners[1] ->
                    finding(connector, "'${ends[0]}' and '${ends[1]}' are not parts of the same class.")
                ends[0] == ends[1] -> finding(connector, "both ends are '${ends[0]}'.")
                else -> null
            }
        }

        val findings =
            connectors.mapNotNull { connector ->
                val ends = listOf(connector.end1Id, connector.end2Id)
                if (ends.any { UmlConnectorEnds.partIdOf(endId = it, partOwners = partOwners) != null }) {
                    return@mapNotNull partFinding(connector = connector, ends = ends)
                }
                val resolved = ends.map { UmlConnectorEnds.resolve(endId = it, componentsById = components) }
                val unknown = ends.indices.firstOrNull { resolved[it] == null && ends[it] !in otherIds }
                if (unknown != null) return@mapNotNull finding(connector, "end '${ends[unknown]}' names no element or port.")
                if (!composite) return@mapNotNull null
                val touched = resolved.mapNotNull { it?.componentId }
                if (touched.none { it in nested }) return@mapNotNull null
                val sameRoot = resolved.all { it != null } && touched.map { rootOf[it] }.distinct().let { it.size == 1 && it[0] != null }
                when {
                    !sameRoot ->
                        finding(connector, "'${ends[0]}' and '${ends[1]}' are not inside the same top-level component.")
                    resolved.all { it?.portName == null } && touched.distinct().size == 1 ->
                        finding(connector, "both ends are '${ends[0]}'.")
                    else -> null
                }
            }
        return capped(findings = findings, code = UmlFindingCodes.CONNECTOR_NOT_DRAWN)
    }

    /**
     * Template errors (UML-0003): a parameter name used twice in one class, a binding that substitutes one formal
     * twice, and a binding that substitutes a formal its template does not declare. A missing template is left to the
     * dangling-reference check; a target that is not a class declares no parameter.
     *
     * Takes the flattened element list (packages already expanded) including relationships.
     */
    public fun templateProblems(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val byId = elements.associateBy { it.id }
        val duplicateParameters = mutableListOf<UmlReferenceFinding>()
        val duplicateSubstitutions = mutableListOf<UmlReferenceFinding>()
        val unknownParameters = mutableListOf<UmlReferenceFinding>()
        val parameterNames = mutableMapOf<String, Set<String>>()
        val inheritance by lazy { dev.kuml.uml.UmlTemplateInheritance(elements) }

        // Own parameters plus the ones inherited through generalizations (UML-0041).
        fun namesOf(template: KumlElement): Set<String> =
            parameterNames.getOrPut(template.id) {
                val own = (template as? UmlTemplateable)?.templateParameters?.mapTo(mutableSetOf()) { it.name }.orEmpty()
                if (template is UmlTemplateable) own + inheritance.of(template.id).inherited.map { it.parameter.name } else own
            }

        for (element in elements) {
            when (element) {
                is UmlTemplateable -> {
                    duplicateParameterFindings(element = element, out = duplicateParameters)
                    if (element is UmlClassifier) {
                        UmlModelWalk.operationsOf(element).forEach { duplicateParameterFindings(element = it, out = duplicateParameters) }
                    }
                }
                is UmlTemplateBinding -> {
                    val formals = element.substitutions.map { it.formal }
                    repeated(formals).forEach { formal ->
                        duplicateSubstitutions +=
                            UmlReferenceFinding(
                                code = UmlFindingCodes.DUPLICATE_TEMPLATE_SUBSTITUTION,
                                subjectId = element.id,
                                message = "Binding '${element.id}' substitutes the formal '$formal' more than once.",
                            )
                    }
                    val template = byId[element.templateId] ?: continue
                    val declared = namesOf(template)
                    formals.distinct().filter { it !in declared }.forEach { formal ->
                        unknownParameters +=
                            UmlReferenceFinding(
                                code = UmlFindingCodes.UNKNOWN_TEMPLATE_PARAMETER,
                                subjectId = element.id,
                                message = "Binding '${element.id}' substitutes '$formal', which '${template.id}' does not declare.",
                            )
                    }
                }
                else -> {}
            }
        }
        return capped(findings = duplicateParameters, code = UmlFindingCodes.DUPLICATE_TEMPLATE_PARAMETER) +
            capped(findings = duplicateSubstitutions, code = UmlFindingCodes.DUPLICATE_TEMPLATE_SUBSTITUTION) +
            capped(findings = unknownParameters, code = UmlFindingCodes.UNKNOWN_TEMPLATE_PARAMETER)
    }

    private fun duplicateParameterFindings(
        element: UmlTemplateable,
        out: MutableList<UmlReferenceFinding>,
    ) {
        repeated(element.templateParameters.map { it.name }).forEach { name ->
            out +=
                UmlReferenceFinding(
                    code = UmlFindingCodes.DUPLICATE_TEMPLATE_PARAMETER,
                    subjectId = element.id,
                    message = "'${element.id}' declares the template parameter '$name' more than once.",
                )
        }
    }

    /**
     * UML-0027: a bound-name binding titles the bound class `Template<T -> Actual>`, so it needs at least one
     * substitution, and a class can carry only one such title. Both are errors.
     */
    public fun boundNameProblems(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val out = mutableListOf<UmlReferenceFinding>()
        val seenBound = mutableSetOf<String>()
        for (binding in elements.filterIsInstance<UmlTemplateBinding>().filter { it.isBoundName() }) {
            if (binding.substitutions.isEmpty()) {
                out +=
                    UmlReferenceFinding(
                        code = UmlFindingCodes.BOUND_NAME_WITHOUT_SUBSTITUTION,
                        subjectId = binding.id,
                        message =
                            "Binding '${binding.id}' uses the bound-name style but has no substitution; " +
                                "the title needs at least one, e.g. substitutions = listOf(\"T\" to \"Item\").",
                    )
            }
            if (!seenBound.add(binding.boundId)) {
                out +=
                    UmlReferenceFinding(
                        code = UmlFindingCodes.BOUND_NAME_DUPLICATE,
                        subjectId = binding.id,
                        message =
                            "Class '${binding.boundId}' has more than one bound-name binding; " +
                                "a class has one title, so give the others the arrow style.",
                    )
            }
        }
        return out
    }

    /** The names that occur more than once, each reported once. */
    private fun repeated(names: List<String>): Set<String> {
        val seen = mutableSetOf<String>()
        return names.filterTo(mutableSetOf()) { !seen.add(it) }
    }

    internal fun elementIds(elements: List<KumlElement>): Set<String> {
        val ids = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            if (ids.add(element.id) && element is UmlPackage) pending.addAll(element.members)
        }
        return ids
    }

    internal fun capped(
        findings: List<UmlReferenceFinding>,
        code: String,
    ): List<UmlReferenceFinding> =
        if (findings.size <= MAX_FINDINGS) {
            findings
        } else {
            findings.take(MAX_FINDINGS) +
                UmlReferenceFinding(code = code, subjectId = "", message = "…and ${findings.size - MAX_FINDINGS} more.")
        }
}
