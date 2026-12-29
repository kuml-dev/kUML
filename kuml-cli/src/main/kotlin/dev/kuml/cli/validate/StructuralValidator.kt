package dev.kuml.cli.validate

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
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
import dev.kuml.uml.constraint.QualifierChecks
import dev.kuml.uml.constraint.TemplateChecks
import dev.kuml.uml.constraint.UmlReferenceChecks

/**
 * A structural violation found during [StructuralValidator.validate].
 *
 * @property id Short machine-readable code for the violation kind.
 * @property severity `"error"` for violations that make the model invalid;
 *   `"warning"` for issues worth reporting but not fatal.
 * @property message Human-readable description.
 * @property location Optional element ID or position where the violation was found.
 * @property category Discriminator for the violation source; always `"structural"` here.
 * @property line Script line, when known (used by the SARIF and JUnit reports only, not by the JSON output).
 * @property column Script column, only together with [line] (reports only).
 * @property reportMessage Message for the reports when [message] repeats the position (reports only).
 */
internal data class StructuralViolation(
    val id: String,
    val severity: String,
    val message: String,
    val location: String? = null,
    val category: String = "structural",
    val line: Int? = null,
    val column: Int? = null,
    val reportMessage: String? = null,
)

/**
 * Validates the structural integrity of a [KumlDiagram].
 *
 * Four checks (V2.0.31):
 *
 *  1. **Duplicate IDs** — two elements share the same `id` field → error.
 *  2. **Circular inheritance** — a `UmlGeneralization` chain leads back to its
 *     own starting classifier (A→B→A, A→B→C→A, …) → error.
 *  3. **Dangling references** — a `UmlAssociation` end or `UmlDependency`
 *     client/supplier references an ID that is not present in the diagram → warning.
 *  4. **Missing required stereotype property** — a stereotyped element is missing
 *     a tagged value that the profile's stereotype definition marks required → warning.
 *
 * Checks 1–3 operate purely on the diagram without profile registry access.
 * Check 4 is opportunistic: if the profile registry is populated (e.g. the
 * caller ran [dev.kuml.profile.ProfileRegistry.loadFromClasspath]) the check
 * runs; otherwise it yields no results.
 */
internal object StructuralValidator {
    /**
     * Run all structural checks on [diagram] and return the collected violations.
     *
     * Returns an empty list for an empty diagram.
     */
    internal fun validate(diagram: KumlDiagram): List<StructuralViolation> {
        val violations = mutableListOf<StructuralViolation>()
        val all = allElements(diagram.elements)
        val knownIds = all.map { it.id }.toSet()

        violations += checkDuplicateIds(all)
        violations += checkParts(all)
        violations +=
            (UmlReferenceChecks.templateProblems(all) + UmlReferenceChecks.boundNameProblems(all)).map {
                StructuralViolation(id = it.code, severity = "error", message = it.message, location = it.subjectId)
            }
        violations +=
            TemplateChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            QualifierChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            CollaborationUseChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            InstanceDeploymentChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            DeploymentChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            DeploymentSpecificationChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            ParameterSetChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            ActivityPinChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations +=
            ActivityParameterChecks.check(diagram.elements).map {
                StructuralViolation(
                    id = it.code,
                    severity = if (it.isError) "error" else "warning",
                    message = it.message,
                    location = it.subjectId,
                )
            }
        violations += checkCircularInheritance(all)
        violations += checkDanglingReferences(elements = all, knownIds = knownIds)
        violations += checkMissingRequiredStereotypeProperties(diagram)

        return violations
    }

    /**
     * Flattens [roots] with everything nested in packages, components and deployment nodes, in declaration
     * order. Iterative, so deeply nested models cannot overflow the stack.
     */
    private fun allElements(roots: List<KumlElement>): List<KumlElement> {
        val out = mutableListOf<KumlElement>()
        val pending = ArrayDeque<KumlElement>(roots)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            out += element
            val children: List<KumlElement> =
                when (element) {
                    is UmlPackage -> element.members
                    is UmlComponent -> element.nestedComponents
                    is UmlNode -> element.children + element.artifacts
                    else -> emptyList()
                }
            for (child in children.asReversed()) pending.addFirst(child)
        }
        return out
    }

    // ── Check 1: Duplicate IDs ────────────────────────────────────────────────

    /** Duplicate IDs over the whole model, including everything nested in packages, components and nodes. */
    private fun checkDuplicateIds(all: List<KumlElement>): List<StructuralViolation> {
        val seen = mutableSetOf<String>()
        val duplicates = linkedSetOf<String>()
        for (element in all) {
            if (!seen.add(element.id)) {
                duplicates.add(element.id)
            }
        }
        return duplicates.map { id ->
            StructuralViolation(
                id = "DUPLICATE_ID",
                severity = "error",
                message = "Duplicate element ID '$id' — each element must have a unique ID.",
                location = id,
            )
        }
    }

    // ── UML-0009: parts ──────────────────────────────────────────────────────

    /**
     * Part IDs must not collide with other part or element IDs, and the non-empty part names of one class
     * must be unique. Part IDs are deliberately not part of the known reference targets.
     */
    private fun checkParts(all: List<KumlElement>): List<StructuralViolation> {
        val violations = mutableListOf<StructuralViolation>()
        val elementIds = all.map { it.id }.toSet()
        val seenPartIds = mutableSetOf<String>()
        val reported = mutableSetOf<String>()
        for (cls in all.filterIsInstance<UmlClass>()) {
            val names = mutableSetOf<String>()
            for (part in cls.parts) {
                if ((part.id in elementIds || !seenPartIds.add(part.id)) && reported.add(part.id)) {
                    violations.add(
                        StructuralViolation(
                            id = "DUPLICATE_ID",
                            severity = "error",
                            message = "Duplicate element ID '${part.id}' — each element must have a unique ID.",
                            location = part.id,
                        ),
                    )
                }
                if (part.name.isNotEmpty() && !names.add(part.name)) {
                    violations.add(
                        StructuralViolation(
                            id = "DUPLICATE_PART_NAME",
                            severity = "error",
                            message = "Class '${cls.id}' has more than one part with the name of part '${part.id}'.",
                            location = part.id,
                        ),
                    )
                }
            }
        }
        return violations
    }

    // ── Check 2: Circular inheritance ────────────────────────────────────────

    /**
     * Builds the parent graph from every [UmlGeneralization] of the whole model (also inside packages) and reports
     * the nodes that lie on a cycle. A classifier may have several parents, so the graph is a multimap. Iterative
     * three-colour depth-first search: deep chains cannot overflow the stack, and nodes that merely lead into a
     * cycle (tails) are not reported.
     */
    private fun checkCircularInheritance(all: List<KumlElement>): List<StructuralViolation> {
        val parents = linkedMapOf<String, MutableList<String>>()
        for (element in all) {
            if (element is UmlGeneralization) {
                parents.getOrPut(element.specificId) { mutableListOf() } += element.generalId
            }
        }
        if (parents.isEmpty()) return emptyList()

        val onCycle = linkedSetOf<String>()
        val state = mutableMapOf<String, Int>() // 1 = on the current path (grey), 2 = done (black)
        for (start in parents.keys.toList()) {
            if (state.containsKey(start)) continue
            val path = ArrayList<String>()
            val cursor = ArrayList<Int>()
            path += start
            cursor += 0
            state[start] = 1
            while (path.isNotEmpty()) {
                val node = path.last()
                val next = parents[node].orEmpty()
                val i = cursor.last()
                if (i >= next.size) {
                    state[node] = 2
                    path.removeAt(path.lastIndex)
                    cursor.removeAt(cursor.lastIndex)
                    continue
                }
                cursor[cursor.lastIndex] = i + 1
                val target = next[i]
                when (state[target]) {
                    1 -> {
                        // back edge: everything on the path from `target` to the top lies on a cycle
                        val from = path.lastIndexOf(target)
                        for (k in from until path.size) onCycle += path[k]
                    }
                    null -> {
                        state[target] = 1
                        path += target
                        cursor += 0
                    }
                    else -> Unit
                }
            }
        }
        return onCycle.map { id ->
            StructuralViolation(
                id = "CIRCULAR_INHERITANCE",
                severity = "error",
                message =
                    "Circular inheritance detected starting from element '$id'. " +
                        "Inheritance chains must be acyclic.",
                location = id,
            )
        }
    }

    // ── Check 3: Dangling references ─────────────────────────────────────────

    private fun checkDanglingReferences(
        elements: List<KumlElement>,
        knownIds: Set<String>,
    ): List<StructuralViolation> {
        val violations = mutableListOf<StructuralViolation>()
        for (element in elements) {
            when (element) {
                is UmlAssociation -> {
                    for (end in element.ends) {
                        if (end.typeId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message =
                                        "Association '${element.id}' references unknown type '${end.typeId}'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                is UmlAssociationClass -> {
                    // Same check as UmlAssociation above — an association class's ends
                    // reference classifiers by ID just like a plain association's do, and
                    // a mistyped endpoint ID should not go undetected just because the
                    // relationship is also a classifier.
                    for (end in element.ends) {
                        if (end.typeId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message =
                                        "Association class '${element.id}' references unknown type '${end.typeId}'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                is UmlDependency -> {
                    if (element.clientId !in knownIds) {
                        violations.add(
                            StructuralViolation(
                                id = "DANGLING_REFERENCE",
                                severity = "warning",
                                message =
                                    "Dependency '${element.id}' has unknown client '${element.clientId}'.",
                                location = element.id,
                            ),
                        )
                    }
                    if (element.supplierId !in knownIds) {
                        violations.add(
                            StructuralViolation(
                                id = "DANGLING_REFERENCE",
                                severity = "warning",
                                message =
                                    "Dependency '${element.id}' has unknown supplier '${element.supplierId}'.",
                                location = element.id,
                            ),
                        )
                    }
                }
                is dev.kuml.uml.UmlRealization -> {
                    for ((label, endId) in listOf("client" to element.clientId, "supplier" to element.supplierId)) {
                        if (endId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message = "Realization '${element.id}' has unknown $label '$endId'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                    if (element.clientId == element.supplierId) {
                        violations.add(
                            StructuralViolation(
                                id = "SELF_REALIZATION",
                                severity = "error",
                                message = "Realization '${element.id}' has the same element as client and supplier.",
                                location = element.id,
                            ),
                        )
                    }
                }
                is UmlSubstitution -> {
                    for ((label, endId) in listOf("client" to element.clientId, "supplier" to element.supplierId)) {
                        if (endId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message = "Substitution '${element.id}' has unknown $label '$endId'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                is UmlTemplateBinding -> {
                    for ((label, endId) in listOf("bound element" to element.boundId, "template" to element.templateId)) {
                        if (endId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message = "Template binding '${element.id}' has unknown $label '$endId'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                is dev.kuml.uml.UmlDeploymentSpecLink -> {
                    for ((label, endId) in listOf("specification" to element.specId, "artifact" to element.clientId)) {
                        if (endId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message = "Deployment specification link '${element.id}' has unknown $label '$endId'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                is UmlManifestation -> {
                    for ((label, endId) in listOf("artifact" to element.artifactId, "element" to element.utilizedElementId)) {
                        if (endId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message = "Manifestation '${element.id}' has unknown $label '$endId'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                is UmlCommunicationPath -> {
                    for ((label, endId) in listOf("end1" to element.end1Id, "end2" to element.end2Id)) {
                        if (endId !in knownIds) {
                            violations.add(
                                StructuralViolation(
                                    id = "DANGLING_REFERENCE",
                                    severity = "warning",
                                    message = "Communication path '${element.id}' has unknown $label '$endId'.",
                                    location = element.id,
                                ),
                            )
                        }
                    }
                }
                else -> {}
            }
        }
        return violations
    }

    // ── Check 4: Missing required stereotype properties ───────────────────────

    /**
     * Cross-check stereotyped elements against the profile registry.
     *
     * Opportunistic: silently yields no results if the profile registry is
     * empty (no profiles loaded). Applications that cannot be resolved at all are reported by
     * [dev.kuml.core.ocl.StereotypeValidator] as `KUML-PROFILE-E001`/`E002`.
     */
    private fun checkMissingRequiredStereotypeProperties(diagram: KumlDiagram): List<StructuralViolation> {
        val violations = mutableListOf<StructuralViolation>()
        for (element in diagram.elements) {
            if (element !is dev.kuml.uml.Stereotypable) continue
            for (applied in element.appliedStereotypes) {
                val profile =
                    try {
                        dev.kuml.profile.ProfileRegistry
                            .get(applied.profileNamespace)
                    } catch (_: Throwable) {
                        null
                    } ?: continue
                val stereotypeDef =
                    profile.stereotypes.firstOrNull { it.name == applied.stereotypeName }
                        ?: continue
                for (prop in stereotypeDef.properties) {
                    if (prop.required && !applied.tags.containsKey(prop.name)) {
                        violations.add(
                            StructuralViolation(
                                id = "MISSING_REQUIRED_STEREOTYPE_PROPERTY",
                                severity = "warning",
                                message =
                                    "Element '${element.id}' is missing required tagged value " +
                                        "'${prop.name}' for stereotype '${applied.stereotypeName}'.",
                                location = element.id,
                            ),
                        )
                    }
                }
            }
        }
        return violations
    }
}
