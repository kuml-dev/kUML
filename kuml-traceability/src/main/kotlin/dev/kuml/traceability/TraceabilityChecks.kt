package dev.kuml.traceability

import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.RequirementDefinition
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.constraint.Sysml2ReqUcChecker

/** Rules of [TraceabilityChecks]. [id] is the stable code, [category] the report section. */
public enum class TraceabilityRule(
    public val id: String,
    public val category: String,
    public val title: String,
) {
    NO_RELATIONS("TRACE600", "traceability", "Model has requirements but no requirement relation"),
    NO_SATISFY_LINK("TRACE601", "traceability", "Requirement without satisfy link"),
    NO_VERIFY_LINK("TRACE602", "traceability", "Requirement without verify link"),
    NO_ORIGIN("TRACE603", "traceability", "Requirement without origin"),
    MISSING_ENDPOINT("TRACE604", "traceability", "Relation endpoint does not exist"),
    NOT_EVALUATED("TRACE605", "traceability", "Traceability checks not run (size limit)"),
    TRUNCATED("TRACE606", "traceability", "Further traceability findings omitted"),
    CONFLICTING_REQ_ID("REQUC218", "reqUc", "Same reqId with different text"),
}

/**
 * One traceability finding. [elementId], [message] and [hint] are cleaned and bounded.
 *
 * @property relation relation kind, set for [TraceabilityRule.MISSING_ENDPOINT] only.
 * @property endpoints the raw ids of the relation, set for [TraceabilityRule.MISSING_ENDPOINT] only; meant for
 *   comparing with other findings, not for display.
 */
public data class TraceabilityFinding(
    val rule: TraceabilityRule,
    val elementId: String,
    val message: String,
    val hint: String,
    val relation: String? = null,
    val endpoints: List<String> = emptyList(),
)

/**
 * Traceability checks over a whole SysML 2 model (all requirement diagrams), built on the data of the
 * traceability matrix. A link is not a test result: the checks only say which links the model declares.
 *
 * Nothing is reported for a model without requirement definitions and without requirement relations. The result
 * is deterministic, holds at most [MAX_FINDINGS] entries and no exception escapes for oversized models
 * ([TraceabilityRule.NOT_EVALUATED] is reported instead).
 *
 * External requirements are exempt from the link and origin checks. Assumptions are exempt from the satisfy and
 * verify checks, as are requirements that contain another requirement of the model (a `contains` cycle makes
 * every member a container). Links are not inherited over `derive`, `copy` or specialisation.
 */
public object TraceabilityChecks {
    private const val MAX_PROBLEM_CHARS = 500
    private const val MAX_CONFLICT_CHARS = 1_000
    private const val CONFLICT_CODE = 218
    private const val REPLACEMENT = '\uFFFD'

    /**
     * @param copyCheckedDiagram the requirement diagram for whose `copy` edges the caller itself reports code 202
     *   of [Sysml2ReqUcChecker]. Only these pairs are not repeated as [TraceabilityRule.CONFLICTING_REQ_ID];
     *   `null` if the caller does not report 202, so that no conflict is lost.
     */
    public fun check(
        model: Sysml2Model,
        copyCheckedDiagram: ReqDiagram? = null,
    ): List<TraceabilityFinding> {
        if (!applies(model)) return emptyList()
        val conflicts = conflictingReqIds(model = model, copyCheckedDiagram = copyCheckedDiagram)
        val findings =
            try {
                val assembly = MatrixAssembly(model = model)
                val report = assembly.report(InputInfo(sha256 = "", fileName = null))
                evaluate(model = model, report = report, hasRelations = assembly.hasRelations, conflicts = conflicts)
            } catch (e: TraceabilityLimitException) {
                listOf(notEvaluated(model = model, reason = e.message.orEmpty())) + conflicts
            }
        return capped(model = model, findings = findings)
    }

    /** Requirements, or a requirement diagram with a relation (which may point into nothing). */
    private fun applies(model: Sysml2Model): Boolean =
        model.definitions.any { it is RequirementDefinition } ||
            model.diagrams.filterIsInstance<ReqDiagram>().any { d ->
                listOf(d.satisfies, d.verifies, d.derives, d.contains, d.refines, d.traces, d.copies).any { it.isNotEmpty() }
            }

    private fun evaluate(
        model: Sysml2Model,
        report: TraceabilityReport,
        hasRelations: Boolean,
        conflicts: List<TraceabilityFinding>,
    ): List<TraceabilityFinding> {
        val missing = report.problems.filter { it.kind == ProblemKind.DANGLING_REFERENCE }.map { missingEndpoint(it) }
        val relevant = report.requirements.count { !it.external && !it.assumption }
        if (relevant > 0 && !hasRelations) {
            return listOf(noRelations(model = model, count = relevant)) + missing + conflicts
        }
        return missing + conflicts + report.requirements.flatMap { rowFindings(it) }
    }

    private fun rowFindings(row: RequirementRow): List<TraceabilityFinding> {
        val container =
            row.contains.any { it.target.resolved && it.target.kind == "RequirementDefinition" && it.target.id != row.elementId }
        val needsLinks = !row.external && !row.assumption && !container
        val findings = ArrayList<TraceabilityFinding>(3)
        if (needsLinks && row.satisfaction == LinkState.NONE) {
            findings +=
                finding(
                    rule = TraceabilityRule.NO_SATISFY_LINK,
                    elementId = row.elementId,
                    message = "Requirement '${label(row.name)}' has no satisfy link.",
                    hint = "Add a satisfy(source = ..., requirement = ...) edge in a reqDiagram.",
                )
        }
        if (needsLinks && row.verification == LinkState.NONE) {
            findings +=
                finding(
                    rule = TraceabilityRule.NO_VERIFY_LINK,
                    elementId = row.elementId,
                    message = "Requirement '${label(row.name)}' has no verify link.",
                    hint = "Add a verify(source = ..., requirement = ...) edge in a reqDiagram.",
                )
        }
        return findings + originFinding(row)
    }

    private fun originFinding(row: RequirementRow): List<TraceabilityFinding> {
        if (row.external || row.source.isNotBlank() || row.externalSource != null) return emptyList()
        return listOf(
            finding(
                rule = TraceabilityRule.NO_ORIGIN,
                elementId = row.elementId,
                message = "Requirement '${label(row.name)}' names no origin (source).",
                hint = "Set source on the requirementDef, or declare it with externalRequirement(...).",
            ),
        )
    }

    private fun noRelations(
        model: Sysml2Model,
        count: Int,
    ): TraceabilityFinding =
        finding(
            rule = TraceabilityRule.NO_RELATIONS,
            elementId = model.name,
            message = "The model has $count requirement(s) but no requirement relation; none has a satisfy or verify link.",
            hint = "Declare satisfy(...) and verify(...) edges in a reqDiagram.",
        )

    private fun missingEndpoint(problem: Problem): TraceabilityFinding =
        TraceabilityFinding(
            rule = TraceabilityRule.MISSING_ENDPOINT,
            elementId = label(problem.elementIds.first()),
            message = clean(text = problem.message, max = MAX_PROBLEM_CHARS),
            hint = "Correct the id or declare the element.",
            relation = problem.relation,
            endpoints = problem.elementIds,
        )

    private fun notEvaluated(
        model: Sysml2Model,
        reason: String,
    ): TraceabilityFinding =
        finding(
            rule = TraceabilityRule.NOT_EVALUATED,
            elementId = model.name,
            message = "Traceability checks were not run: ${clean(text = reason, max = MAX_PROBLEM_CHARS)}",
            hint = "Split the model into smaller models.",
        )

    /**
     * Code 218 of [Sysml2ReqUcChecker] over the whole model: the checker runs on one synthetic diagram that holds
     * only the `copy` edges of [copyCheckedDiagram] (it skips these pairs as 202 reports them). Names and over-long
     * reqIds are bounded first, because the checker repeats them in every message.
     */
    private fun conflictingReqIds(
        model: Sysml2Model,
        copyCheckedDiagram: ReqDiagram?,
    ): List<TraceabilityFinding> {
        val longReqIds = HashMap<String, String>()
        // Sorted, so that the reported element does not depend on the declaration order.
        val definitions =
            model.definitions.sortedWith(compareBy({ it.id }, { it.name }, { (it as? RequirementDefinition)?.text })).map { definition ->
                if (definition !is RequirementDefinition) return@map definition
                val reqId =
                    if (definition.reqId.length <= MAX_LABEL_CHARS) {
                        definition.reqId
                    } else {
                        // Distinct long ids stay distinct after shortening.
                        longReqIds.getOrPut(definition.reqId) { "${label(definition.reqId)}#${longReqIds.size + 1}" }
                    }
                definition.copy(name = label(definition.name), reqId = reqId)
            }
        val copies = copyCheckedDiagram?.copies.orEmpty()
        val merged = ReqDiagram(name = "traceability", copies = copies)
        return Sysml2ReqUcChecker
            .check(model = model.copy(definitions = definitions, diagrams = listOf(merged)))
            .filter { it.code == CONFLICT_CODE }
            .map {
                finding(
                    rule = TraceabilityRule.CONFLICTING_REQ_ID,
                    elementId = it.elementId,
                    message = clean(text = it.message, max = MAX_CONFLICT_CHARS),
                    hint = it.hint,
                )
            }.sortedWith(compareBy({ it.elementId }, { it.message }))
    }

    private fun capped(
        model: Sysml2Model,
        findings: List<TraceabilityFinding>,
    ): List<TraceabilityFinding> {
        if (findings.size <= MAX_FINDINGS) return findings
        val kept = MAX_FINDINGS - 1
        return findings.take(kept) +
            finding(
                rule = TraceabilityRule.TRUNCATED,
                elementId = model.name,
                message = "${findings.size - kept} further traceability findings are not listed.",
                hint = "Fix the listed findings first.",
            )
    }

    private fun finding(
        rule: TraceabilityRule,
        elementId: String,
        message: String,
        hint: String,
    ): TraceabilityFinding = TraceabilityFinding(rule = rule, elementId = label(elementId), message = message, hint = hint)

    private fun label(text: String): String = clean(text = text, max = MAX_LABEL_CHARS)

    /** Cuts [text] to [max] characters without splitting a surrogate pair and replaces control and bidi characters. */
    private fun clean(
        text: String,
        max: Int,
    ): String {
        var end = minOf(text.length, max)
        if (end < text.length && end > 0 && text[end - 1].isHighSurrogate()) end--
        val result = StringBuilder(end)
        for (i in 0 until end) {
            val c = text[i]
            result.append(if (isForbidden(c)) REPLACEMENT else c)
        }
        return result.toString()
    }

    private fun isForbidden(c: Char): Boolean {
        val code = c.code
        return c.isISOControl() ||
            code == 0x061c ||
            code == 0x200e ||
            code == 0x200f ||
            code in 0x2028..0x202e ||
            code in 0x2066..0x2069
    }
}
