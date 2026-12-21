package dev.kuml.ai.tools.patch.validation

// TODO(v3.x): drop in favour of dev.kuml.cli.validate.StructuralValidator once promoted to
// kuml-core-validation. Keep this clone in sync with that file (V2.0.31 reference).
// Reference: kuml-cli/src/main/kotlin/dev/kuml/cli/validate/StructuralValidator.kt

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
import dev.kuml.uml.constraint.CollaborationUseChecks
import dev.kuml.uml.constraint.DeploymentChecks
import dev.kuml.uml.constraint.DeploymentSpecificationChecks
import dev.kuml.uml.constraint.InstanceDeploymentChecks
import dev.kuml.uml.constraint.ParameterSetChecks
import dev.kuml.uml.constraint.TemplateChecks
import dev.kuml.uml.constraint.UmlReferenceChecks

/**
 * Structural integrity checks for a patched [AnyKumlModel]. This is a clone of the
 * four V2.0.31 checks from `dev.kuml.cli.validate.StructuralValidator`, adapted to
 * work on [AnyKumlModel] rather than [dev.kuml.core.model.KumlDiagram].
 *
 * The clone is necessary because [dev.kuml.cli.validate.StructuralValidator] is
 * `internal object` — a future `kuml-core-validation` extraction will eliminate
 * this duplication.
 */
internal object StructuralPatchChecks {
    /**
     * Run all four structural checks on [model] and return the collected [ValidationError]s.
     *
     * Errors are things that make the model invalid (DUPLICATE_ID, CIRCULAR_INHERITANCE).
     * Warnings are returned in the [warnings] out-parameter (DANGLING_REFERENCE,
     * MISSING_REQUIRED_STEREOTYPE_PROPERTY).
     */
    internal fun run(
        model: AnyKumlModel,
        warnings: MutableList<String>,
    ): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()

        when (model) {
            is AnyKumlModel.Uml -> {
                val allElementIds = (model.elements.map { it.id } + model.relationships.map { it.id }).toSet()

                errors +=
                    checkDuplicateIds(knownIds = allElementIds, allIds = model.elements.map { it.id } + model.relationships.map { it.id })
                errors += checkParts(model.elements)
                errors +=
                    (
                        UmlReferenceChecks.templateProblems(flattened(model.elements) + model.relationships) +
                            UmlReferenceChecks.boundNameProblems(model.relationships)
                    ).map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                val templateFindings = TemplateChecks.check(model.elements + model.relationships)
                errors +=
                    templateFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(templateFindings.filterNot { it.isError }.map { it.message })
                val collaborationFindings = CollaborationUseChecks.check(model.elements + model.relationships)
                errors +=
                    collaborationFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(collaborationFindings.filterNot { it.isError }.map { it.message })
                val instanceFindings = InstanceDeploymentChecks.check(model.elements + model.relationships)
                errors +=
                    instanceFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(instanceFindings.filterNot { it.isError }.map { it.message })
                val deploymentFindings = DeploymentChecks.check(model.elements + model.relationships)
                errors +=
                    deploymentFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(deploymentFindings.filterNot { it.isError }.map { it.message })
                val specFindings = DeploymentSpecificationChecks.check(model.elements + model.relationships)
                errors +=
                    specFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(specFindings.filterNot { it.isError }.map { it.message })
                val parameterSetFindings = ParameterSetChecks.check(model.elements + model.relationships)
                errors +=
                    parameterSetFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(parameterSetFindings.filterNot { it.isError }.map { it.message })
                val pinFindings = ActivityPinChecks.check(model.elements + model.relationships)
                errors +=
                    pinFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(pinFindings.filterNot { it.isError }.map { it.message })
                val activityParameterFindings = ActivityParameterChecks.check(model.elements + model.relationships)
                errors +=
                    activityParameterFindings
                        .filter { it.isError }
                        .map { ValidationError(code = it.code, message = it.message, locationHint = it.subjectId) }
                warnings.addAll(activityParameterFindings.filterNot { it.isError }.map { it.message })
                errors += checkCircularInheritance(model.relationships.filterIsInstance<UmlGeneralization>())
                val (danglingErrors, danglingWarnings) =
                    checkDanglingReferences(
                        model = model,
                        knownIds = allElementIds + nestedIds(model.elements),
                    )
                // Per V2.0.31: dangling references are warnings, not errors
                warnings.addAll(danglingWarnings)
                errors.addAll(danglingErrors.filter { it.code != "DANGLING_REFERENCE" })
                warnings.addAll(danglingErrors.filter { it.code == "DANGLING_REFERENCE" }.map { it.message })
            }
            is AnyKumlModel.C4 -> {
                // C4: check for duplicate IDs across all C4 elements
                val ids = model.model.elements.map { it.id }
                errors += checkDuplicateIds(knownIds = ids.toSet(), allIds = ids)
            }
            is AnyKumlModel.Sysml2 -> {
                // SysML 2: check for duplicate IDs across definitions and usages
                val ids = model.model.definitions.map { it.id } + model.model.usages.map { it.id }
                errors += checkDuplicateIds(knownIds = ids.toSet(), allIds = ids)
            }
        }

        return errors
    }

    /**
     * IDs of [roots] and everything nested in packages, components and deployment nodes. Iterative, so deeply
     * nested models cannot overflow the stack. Used only by the dangling-reference check.
     */
    private fun nestedIds(roots: List<KumlElement>): Set<String> {
        val ids = mutableSetOf<String>()
        val pending = ArrayDeque<KumlElement>(roots)
        while (pending.isNotEmpty()) {
            val element = pending.removeLast()
            ids += element.id
            when (element) {
                is UmlPackage -> pending.addAll(element.members)
                is UmlComponent -> pending.addAll(element.nestedComponents)
                is UmlNode -> {
                    pending.addAll(element.children)
                    pending.addAll(element.artifacts)
                }
                else -> {}
            }
        }
        return ids
    }

    // ── Check 1: Duplicate IDs ────────────────────────────────────────────────

    private fun checkDuplicateIds(
        knownIds: Set<String>,
        allIds: List<String>,
    ): List<ValidationError> {
        val seen = mutableSetOf<String>()
        val duplicates = mutableSetOf<String>()
        for (id in allIds) {
            if (!seen.add(id)) duplicates.add(id)
        }
        return duplicates.map { id ->
            ValidationError(
                code = "DUPLICATE_ID",
                message = "Duplicate element ID '$id' — each element must have a unique ID.",
                locationHint = id,
            )
        }
    }

    // ── UML-0009: parts ───────────────────────────────────────────────────────

    /** [roots] with everything nested in packages, components and deployment nodes, in declaration order. */
    private fun flattened(roots: List<KumlElement>): List<KumlElement> {
        val all = mutableListOf<KumlElement>()
        val pending = ArrayDeque(roots)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            all += element
            when (element) {
                is UmlPackage -> pending.addAll(element.members)
                is UmlComponent -> pending.addAll(element.nestedComponents)
                is UmlNode -> {
                    pending.addAll(element.children)
                    pending.addAll(element.artifacts)
                }
                else -> {}
            }
        }
        return all
    }

    /** Clone of `StructuralValidator.checkParts`; keep both in sync. */
    private fun checkParts(roots: List<KumlElement>): List<ValidationError> {
        val all = flattened(roots)
        val errors = mutableListOf<ValidationError>()
        val elementIds = all.map { it.id }.toSet()
        val seenPartIds = mutableSetOf<String>()
        val reported = mutableSetOf<String>()
        for (cls in all.filterIsInstance<UmlClass>()) {
            val names = mutableSetOf<String>()
            for (part in cls.parts) {
                if ((part.id in elementIds || !seenPartIds.add(part.id)) && reported.add(part.id)) {
                    errors.add(
                        ValidationError(
                            code = "DUPLICATE_ID",
                            message = "Duplicate element ID '${part.id}' — each element must have a unique ID.",
                            locationHint = part.id,
                        ),
                    )
                }
                if (part.name.isNotEmpty() && !names.add(part.name)) {
                    errors.add(
                        ValidationError(
                            code = "DUPLICATE_PART_NAME",
                            message = "Class '${cls.id}' has more than one part with the name of part '${part.id}'.",
                            locationHint = part.id,
                        ),
                    )
                }
            }
        }
        return errors
    }

    // ── Check 2: Circular inheritance ─────────────────────────────────────────

    private fun checkCircularInheritance(generalizations: List<UmlGeneralization>): List<ValidationError> {
        val parentMap = generalizations.associate { it.specificId to it.generalId }
        val violations = mutableListOf<ValidationError>()
        val allIds = (parentMap.keys + parentMap.values).toSet()
        for (startId in allIds) {
            if (hasCycle(current = startId, parentMap = parentMap, visited = mutableSetOf())) {
                violations.add(
                    ValidationError(
                        code = "CIRCULAR_INHERITANCE",
                        message = "Circular inheritance detected starting from element '$startId'. Inheritance chains must be acyclic.",
                        locationHint = startId,
                    ),
                )
            }
        }
        return violations.distinctBy { it.locationHint }
    }

    private fun hasCycle(
        current: String,
        parentMap: Map<String, String>,
        visited: MutableSet<String>,
    ): Boolean {
        val parent = parentMap[current] ?: return false
        if (!visited.add(current)) return true
        return hasCycle(current = parent, parentMap = parentMap, visited = visited)
    }

    // ── Check 3: Dangling references ──────────────────────────────────────────

    /**
     * Returns a pair of (errors, warningMessages). Per V2.0.31 convention,
     * DANGLING_REFERENCE is a warning for associations and dependencies.
     */
    private fun checkDanglingReferences(
        model: AnyKumlModel.Uml,
        knownIds: Set<String>,
    ): Pair<List<ValidationError>, List<String>> {
        val errors = mutableListOf<ValidationError>()
        val warningMessages = mutableListOf<String>()

        for (rel in model.relationships) {
            when (rel) {
                is UmlAssociation -> {
                    for (end in rel.ends) {
                        if (end.typeId !in knownIds) {
                            warningMessages.add(
                                "Association '${rel.id}' references unknown type '${end.typeId}'.",
                            )
                        }
                    }
                }
                is UmlDependency -> {
                    if (rel.clientId !in knownIds) {
                        warningMessages.add("Dependency '${rel.id}' has unknown client '${rel.clientId}'.")
                    }
                    if (rel.supplierId !in knownIds) {
                        warningMessages.add("Dependency '${rel.id}' has unknown supplier '${rel.supplierId}'.")
                    }
                }
                is UmlSubstitution -> {
                    if (rel.clientId !in knownIds) {
                        warningMessages.add("Substitution '${rel.id}' has unknown client '${rel.clientId}'.")
                    }
                    if (rel.supplierId !in knownIds) {
                        warningMessages.add("Substitution '${rel.id}' has unknown supplier '${rel.supplierId}'.")
                    }
                }
                is UmlTemplateBinding -> {
                    if (rel.boundId !in knownIds) {
                        warningMessages.add("Template binding '${rel.id}' has unknown bound element '${rel.boundId}'.")
                    }
                    if (rel.templateId !in knownIds) {
                        warningMessages.add("Template binding '${rel.id}' has unknown template '${rel.templateId}'.")
                    }
                }
                is dev.kuml.uml.UmlDeploymentSpecLink -> {
                    if (rel.specId !in knownIds) {
                        warningMessages.add("Deployment specification link '${rel.id}' has unknown specification '${rel.specId}'.")
                    }
                    if (rel.clientId !in knownIds) {
                        warningMessages.add("Deployment specification link '${rel.id}' has unknown artifact '${rel.clientId}'.")
                    }
                }
                is UmlManifestation -> {
                    if (rel.artifactId !in knownIds) {
                        warningMessages.add("Manifestation '${rel.id}' has unknown artifact '${rel.artifactId}'.")
                    }
                    if (rel.utilizedElementId !in knownIds) {
                        warningMessages.add("Manifestation '${rel.id}' has unknown element '${rel.utilizedElementId}'.")
                    }
                }
                is UmlCommunicationPath -> {
                    if (rel.end1Id !in knownIds) {
                        warningMessages.add("Communication path '${rel.id}' has unknown end1 '${rel.end1Id}'.")
                    }
                    if (rel.end2Id !in knownIds) {
                        warningMessages.add("Communication path '${rel.id}' has unknown end2 '${rel.end2Id}'.")
                    }
                }
                is UmlGeneralization -> {
                    if (rel.specificId !in knownIds) {
                        warningMessages.add("Generalization '${rel.id}' has unknown specific '${rel.specificId}'.")
                    }
                    if (rel.generalId !in knownIds) {
                        warningMessages.add("Generalization '${rel.id}' has unknown general '${rel.generalId}'.")
                    }
                }
                else -> {}
            }
        }
        return errors to warningMessages
    }
}
