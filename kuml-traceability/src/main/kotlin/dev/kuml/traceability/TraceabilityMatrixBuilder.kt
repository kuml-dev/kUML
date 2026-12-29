package dev.kuml.traceability

import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.RequirementDefinition
import dev.kuml.sysml2.RequirementUsage
import dev.kuml.sysml2.Sysml2Model
import java.security.MessageDigest

/**
 * Builds the traceability matrix of a SysML 2 model.
 *
 * Rows are all [RequirementDefinition]s of the model (with or without a diagram). Relations are read from all
 * requirement diagrams. The result is deterministic: it does not depend on declaration order, time or locale.
 */
public object TraceabilityMatrixBuilder {
    /**
     * @param sha256 hash of the evaluated script, see [sha256Hex].
     * @param fileName bare file name of the script, or `null`.
     * @throws TraceabilityLimitException when the model is too large.
     */
    public fun build(
        model: Sysml2Model,
        sha256: String,
        fileName: String?,
    ): TraceabilityReport = MatrixAssembly(model = model).report(input = InputInfo(sha256 = sha256, fileName = fileName))

    /** Lower-case hex SHA-256 of [bytes]. */
    public fun sha256Hex(bytes: ByteArray): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
}

/** The seven relation kinds of a requirement diagram; `from` to `to` is the direction of the DSL call. */
private enum class Relation(
    val label: String,
    val fromMustBeRequirement: Boolean,
    val toMustBeRequirement: Boolean,
) {
    SATISFY(label = "satisfy", fromMustBeRequirement = false, toMustBeRequirement = true),
    VERIFY(label = "verify", fromMustBeRequirement = false, toMustBeRequirement = true),
    DERIVE(label = "derive", fromMustBeRequirement = true, toMustBeRequirement = true),
    CONTAINS(label = "contains", fromMustBeRequirement = true, toMustBeRequirement = true),
    REFINE(label = "refine", fromMustBeRequirement = false, toMustBeRequirement = true),
    TRACE(label = "trace", fromMustBeRequirement = false, toMustBeRequirement = false),
    COPY(label = "copy", fromMustBeRequirement = true, toMustBeRequirement = true),
}

private data class Edge(
    val relation: Relation,
    val from: String,
    val to: String,
)

private data class Entity(
    val name: String,
    val kind: String,
    val isRequirement: Boolean,
)

/**
 * Problems with a running count of their characters, so that repeated names and diagram lists cannot exhaust the
 * heap before a renderer checks the size. Counts no more than [JsonMatrixRenderer] does.
 */
private class ProblemList {
    val items = ArrayList<Problem>()
    private var chars = 0L

    fun add(problem: Problem) {
        chars += problem.message.length
        problem.elementIds.forEach { chars += it.length }
        problem.diagrams.forEach { chars += it.length }
        if (chars > MAX_REPORT_CHARS) throw reportTooLarge()
        items += problem
    }
}

internal class MatrixAssembly(
    private val model: Sysml2Model,
) {
    private val requirements: List<RequirementDefinition> = model.definitions.filterIsInstance<RequirementDefinition>()
    private val requirementIds: Set<String> = requirements.mapTo(HashSet()) { it.id }
    private val requirementUsages: List<RequirementUsage> = model.usages.filterIsInstance<RequirementUsage>()

    /** Specialisations that touch a requirement, as (specific definition id to general id). */
    private val specializations: List<Pair<String, String>> =
        model.definitions.flatMap { definition ->
            definition.specializations
                .filter { definition is RequirementDefinition || it.generalId in requirementIds }
                .map { definition.id to it.generalId }
        }

    init {
        if (requirements.size > MAX_REQUIREMENTS) {
            throw TraceabilityLimitException("The model declares more than $MAX_REQUIREMENTS requirements.")
        }
        var relations = specializations.size.toLong() + requirementUsages.size + requirements.count { it.subjectRef != null }
        for (d in model.diagrams.filterIsInstance<ReqDiagram>()) {
            relations += d.satisfies.size.toLong() + d.verifies.size + d.derives.size + d.contains.size +
                d.refines.size + d.traces.size + d.copies.size
        }
        if (relations > MAX_RELATIONS) {
            throw TraceabilityLimitException("The model declares more than $MAX_RELATIONS requirement relations.")
        }
    }

    private val entities: Map<String, List<Entity>> = indexEntities()

    /** Every relation once, with the sorted names of the diagrams that declare it. */
    private val edges: Map<Edge, List<String>> = collectEdges()
    private val edgesByFrom: Map<String, List<Edge>> = edges.keys.groupBy { it.from }
    private val edgesByTo: Map<String, List<Edge>> = edges.keys.groupBy { it.to }
    private val generalsOf: Map<String, List<String>> = specializations.groupBy(keySelector = { it.first }) { it.second }
    private val specificsOf: Map<String, List<String>> = specializations.groupBy(keySelector = { it.second }) { it.first }
    private val diagramsOfElement: Map<String, Set<String>> = indexDiagramMembership()

    /** `true` when a requirement diagram declares at least one of the seven relations. */
    val hasRelations: Boolean get() = edges.isNotEmpty()

    fun report(input: InputInfo): TraceabilityReport {
        checkLinkEntries()
        val rows = requirements.map { row(it) }.sortedWith(rowOrder)
        val problems = problems()
        return TraceabilityReport(
            schemaVersion = TRACEABILITY_SCHEMA_VERSION,
            tool = ToolInfo(name = "kuml", version = toolVersion),
            input = input,
            model = model.name,
            summary =
                Summary(
                    requirements = rows.size,
                    withSatisfyLink = rows.count { it.satisfaction == LinkState.LINKED },
                    withVerificationLink = rows.count { it.verification == LinkState.LINKED },
                    problems = problems.size,
                ),
            requirements = rows,
            problems = problems,
        )
    }

    /**
     * Rows that share an element id each carry all links of that id, so the limits on requirements and relations
     * do not bound their product. Counted before any row is built. With unique ids every relation shows up in at
     * most two rows, so the limit never rejects such a model.
     */
    private fun checkLinkEntries() {
        var entries = 0L
        for ((id, rows) in requirements.groupingBy { it.id }.eachCount()) {
            val perRow =
                edgesByTo[id].orEmpty().size + edgesByFrom[id].orEmpty().size +
                    generalsOf[id].orEmpty().distinct().size + specificsOf[id].orEmpty().distinct().size
            entries += rows.toLong() * perRow
        }
        if (entries > MAX_LINK_ENTRIES) {
            throw TraceabilityLimitException(
                "The matrix would list more than $MAX_LINK_ENTRIES links; requirements sharing an element id repeat them.",
            )
        }
    }

    private fun indexEntities(): Map<String, List<Entity>> {
        val all = ArrayList<Pair<String, Entity>>()

        fun add(
            id: String,
            name: String,
            kind: String,
            isRequirement: Boolean = false,
        ) {
            all += id to Entity(name = name, kind = kind, isRequirement = isRequirement)
        }
        model.definitions.forEach {
            add(id = it.id, name = it.name, kind = it::class.simpleName.orEmpty(), isRequirement = it is RequirementDefinition)
        }
        model.usages.forEach { add(id = it.id, name = it.name, kind = it::class.simpleName.orEmpty()) }
        // The DSL registers a nested part as a feature and as a usage under the same id: one element.
        val usageIds = model.usages.mapTo(HashSet()) { it.id }
        model.definitions.forEach { definition ->
            definition.features.filter { it.id !in usageIds }.forEach { add(id = it.id, name = it.name, kind = "Feature") }
        }
        model.packages.forEach { add(id = it.id, name = it.name, kind = "Package") }
        model.views.forEach { add(id = it.id, name = it.name, kind = "View") }
        model.viewpoints.forEach { add(id = it.id, name = it.name, kind = "Viewpoint") }
        val order = compareBy<Entity>({ !it.isRequirement }, { it.kind }, { it.name })
        return all.groupBy(keySelector = { it.first }) { it.second }.mapValues { it.value.sortedWith(order) }
    }

    private fun collectEdges(): Map<Edge, List<String>> {
        val collected = LinkedHashMap<Edge, MutableSet<String>>()
        for (d in model.diagrams.filterIsInstance<ReqDiagram>()) {
            fun add(
                relation: Relation,
                from: String,
                to: String,
            ) {
                collected.getOrPut(Edge(relation = relation, from = from, to = to)) { sortedSetOf() }.add(d.name)
            }
            d.satisfies.forEach { add(relation = Relation.SATISFY, from = it.sourceId, to = it.requirementId) }
            d.verifies.forEach { add(relation = Relation.VERIFY, from = it.sourceId, to = it.requirementId) }
            d.derives.forEach { add(relation = Relation.DERIVE, from = it.sourceRequirementId, to = it.targetRequirementId) }
            d.contains.forEach { add(relation = Relation.CONTAINS, from = it.parentRequirementId, to = it.childRequirementId) }
            d.refines.forEach { add(relation = Relation.REFINE, from = it.sourceId, to = it.requirementId) }
            d.traces.forEach { add(relation = Relation.TRACE, from = it.sourceId, to = it.targetId) }
            d.copies.forEach { add(relation = Relation.COPY, from = it.sourceRequirementId, to = it.targetRequirementId) }
        }
        return collected.mapValues { it.value.toList() }
    }

    private fun indexDiagramMembership(): Map<String, Set<String>> {
        val index = HashMap<String, MutableSet<String>>()
        model.diagrams.forEach { d -> d.elementIds.forEach { index.getOrPut(it) { sortedSetOf() }.add(d.name) } }
        return index
    }

    private fun target(id: String): LinkTarget {
        val entity = entities[id]?.first()
        return LinkTarget(id = id, name = entity?.name, kind = entity?.kind, resolved = entity != null)
    }

    private fun targets(ids: List<String>?): List<LinkTarget> =
        ids
            .orEmpty()
            .distinct()
            .sorted()
            .map { target(it) }

    private fun row(requirement: RequirementDefinition): RequirementRow {
        val incoming = edgesByTo[requirement.id].orEmpty().groupBy { it.relation }
        val outgoing = edgesByFrom[requirement.id].orEmpty().groupBy { it.relation }

        fun from(relation: Relation): List<Link> =
            incoming[relation].orEmpty().sortedBy { it.from }.map { Link(target = target(it.from), diagrams = edges.getValue(it)) }

        fun to(relation: Relation): List<Link> =
            outgoing[relation].orEmpty().sortedBy { it.to }.map { Link(target = target(it.to), diagrams = edges.getValue(it)) }

        val satisfiedBy = from(Relation.SATISFY)
        val verifiedBy = from(Relation.VERIFY)
        return RequirementRow(
            elementId = requirement.id,
            reqId = requirement.reqId,
            name = requirement.name,
            text = requirement.text,
            external = requirement.externalSource != null,
            externalSource = requirement.externalSource,
            assumption = requirement.isAssumption,
            declaredStatus = requirement.status?.name,
            declaredPriority = requirement.priority?.name,
            source = requirement.source,
            subject = requirement.subject,
            subjectRef = requirement.subjectRef?.let { target(it) },
            satisfaction = state(satisfiedBy),
            satisfiedBy = satisfiedBy,
            verification = state(verifiedBy),
            verifiedBy = verifiedBy,
            derivedFrom = to(Relation.DERIVE),
            derives = from(Relation.DERIVE),
            refinedBy = from(Relation.REFINE),
            refines = to(Relation.REFINE),
            contains = to(Relation.CONTAINS),
            containedIn = from(Relation.CONTAINS),
            copies = to(Relation.COPY),
            copiedBy = from(Relation.COPY),
            traces = to(Relation.TRACE),
            tracedBy = from(Relation.TRACE),
            specializes = targets(generalsOf[requirement.id]),
            specializedBy = targets(specificsOf[requirement.id]),
        )
    }

    private fun state(links: List<Link>): LinkState =
        when {
            links.isEmpty() -> LinkState.NONE
            links.any { it.target.resolved } -> LinkState.LINKED
            else -> LinkState.UNRESOLVED
        }

    private fun problems(): List<Problem> {
        val problems = ProblemList()
        edgeProblems(into = problems)
        referenceProblems(into = problems)
        textConflicts(into = problems)
        duplicateIds(into = problems)
        return problems.items.sortedWith(problemOrder)
    }

    private fun edgeProblems(into: ProblemList) {
        for ((edge, diagrams) in edges) {
            val label = edge.relation.label
            val from = entities[edge.from]?.first()
            val to = entities[edge.to]?.first()
            val missing = listOfNotNull(edge.from.takeIf { from == null }, edge.to.takeIf { to == null }).distinct()

            fun problem(
                kind: ProblemKind,
                message: String,
            ) {
                into.add(
                    Problem(kind = kind, message = message, relation = label, elementIds = listOf(edge.from, edge.to), diagrams = diagrams),
                )
            }
            if (missing.isNotEmpty()) {
                problem(
                    kind = ProblemKind.DANGLING_REFERENCE,
                    message =
                        "$label '${edge.from}' -> '${edge.to}': " +
                            "no element with id ${missing.joinToString(" and ") { "'$it'" }}.",
                )
            }
            val wrong =
                listOfNotNull(
                    edge.from.takeIf { edge.relation.fromMustBeRequirement && from != null && !from.isRequirement },
                    edge.to.takeIf { edge.relation.toMustBeRequirement && to != null && !to.isRequirement },
                ).distinct()
            if (wrong.isNotEmpty()) {
                problem(
                    kind = ProblemKind.UNEXPECTED_ENDPOINT_KIND,
                    message =
                        "$label '${edge.from}' -> '${edge.to}': " +
                            "${wrong.joinToString(" and ") { "'$it'" }} must be a requirement.",
                )
            }
            val bothKnown = from != null && to != null
            if (edge.relation == Relation.TRACE && bothKnown && !from.isRequirement && !to.isRequirement) {
                problem(
                    kind = ProblemKind.UNEXPECTED_ENDPOINT_KIND,
                    message = "$label '${edge.from}' -> '${edge.to}': neither end is a requirement.",
                )
            }
        }
    }

    /** Dangling `subjectRef`, specialisation and requirement-usage types. */
    private fun referenceProblems(into: ProblemList) {
        fun check(
            relation: String,
            from: String,
            to: String,
        ) {
            if (to in entities) return
            into.add(
                Problem(
                    kind = ProblemKind.DANGLING_REFERENCE,
                    message = "$relation of '$from': no element with id '$to'.",
                    relation = relation,
                    elementIds = listOf(from, to),
                    diagrams = emptyList(),
                ),
            )
        }
        requirements.forEach { r -> r.subjectRef?.let { check(relation = "subjectRef", from = r.id, to = it) } }
        specializations.distinct().forEach { check(relation = "specializes", from = it.first, to = it.second) }
        requirementUsages.forEach { check(relation = "requirementUsage", from = it.id, to = it.definitionId) }
    }

    private fun textConflicts(into: ProblemList) {
        val reported = HashSet<List<RequirementDefinition>>()

        fun check(
            label: String,
            group: List<RequirementDefinition>,
        ) {
            if (group.size < 2) return
            // An external stub without a text only points at a requirement; it states nothing.
            val stated = group.filterNot { it.externalSource != null && it.text.isBlank() }
            if (stated.mapTo(HashSet()) { normalized(it.text) }.size < 2) return
            val members = group.sortedWith(compareBy({ it.id }, { it.name }, { it.text }))
            if (!reported.add(members)) return
            val ids = members.map { it.id }.distinct()
            val diagrams = ids.flatMapTo(sortedSetOf()) { diagramsOfElement[it].orEmpty() }.toList()
            val listed = members.joinToString(", ") { "'${it.id}' (${it.name})" }
            val where = if (diagrams.isEmpty()) "no diagram" else diagrams.joinToString(", ") { "'$it'" }
            into.add(
                Problem(
                    kind = ProblemKind.CONFLICTING_REQUIREMENT_TEXT,
                    message = "Requirements sharing $label have different texts: $listed. Shown in: $where.",
                    relation = null,
                    elementIds = ids,
                    diagrams = diagrams,
                ),
            )
        }
        requirements
            .filter { it.reqId.isNotBlank() }
            .groupBy { it.reqId }
            .forEach { (reqId, group) -> check(label = "reqId '$reqId'", group = group) }
        requirements.groupBy { it.id }.forEach { (id, group) -> check(label = "element id '$id'", group = group) }
    }

    private fun duplicateIds(into: ProblemList) {
        val referenced = HashSet<String>()
        edges.keys.forEach {
            referenced += it.from
            referenced += it.to
        }
        specializations.forEach {
            referenced += it.first
            referenced += it.second
        }
        requirements.forEach { r -> r.subjectRef?.let { referenced += it } }
        requirementUsages.forEach { referenced += it.definitionId }
        for ((id, candidates) in entities) {
            if (candidates.size < 2) continue
            if (id !in referenced && candidates.none { it.isRequirement }) continue
            val listed = candidates.joinToString(", ") { "${it.kind} '${it.name}'" }
            into.add(
                Problem(
                    kind = ProblemKind.DUPLICATE_ELEMENT_ID,
                    message = "Element id '$id' is used ${candidates.size} times ($listed); references to it are ambiguous.",
                    relation = null,
                    elementIds = listOf(id),
                    diagrams = diagramsOfElement[id].orEmpty().toList(),
                ),
            )
        }
    }

    private fun normalized(text: String): String = text.trim().replace(whitespace, " ")

    private companion object {
        val whitespace = Regex("\\s+")

        val rowOrder: Comparator<RequirementRow> =
            compareBy<RequirementRow> { it.reqId.isEmpty() }
                .thenBy(NaturalOrder) { it.reqId }
                .thenBy { it.elementId }
                .thenBy { it.name }
                .thenBy { it.text }
                .thenBy { it.source }
                .thenBy { it.externalSource.orEmpty() }
                .thenBy { it.declaredStatus.orEmpty() }
                .thenBy { it.declaredPriority.orEmpty() }
                .thenBy { it.subject.orEmpty() }

        val problemOrder: Comparator<Problem> =
            compareBy<Problem> { it.kind }
                .thenBy { it.elementIds.joinToString("\u0000") }
                .thenBy { it.relation.orEmpty() }
                .thenBy { it.message }
    }
}
