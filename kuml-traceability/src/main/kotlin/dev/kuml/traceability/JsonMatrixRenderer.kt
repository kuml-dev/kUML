package dev.kuml.traceability

import kotlinx.serialization.json.Json

/** Complete, untruncated JSON form of a [TraceabilityReport]. */
public object JsonMatrixRenderer {
    private val json =
        Json {
            prettyPrint = true
            encodeDefaults = true
            explicitNulls = true
        }

    /** @throws TraceabilityLimitException when the document would be too large. */
    public fun render(report: TraceabilityReport): String {
        // Checked before encoding: repeated long names could otherwise exhaust the heap first.
        if (stringChars(report) > MAX_REPORT_CHARS) throw reportTooLarge()
        val document = json.encodeToString(TraceabilityReport.serializer(), report)
        if (document.length > MAX_REPORT_CHARS) throw reportTooLarge()
        return document
    }

    /** A lower bound of the encoded length: the characters of every string in the report. */
    private fun stringChars(report: TraceabilityReport): Long {
        var total = 0L

        fun add(value: String?) {
            total += value?.length ?: 0
        }

        fun target(t: LinkTarget?) {
            add(t?.id)
            add(t?.name)
        }
        add(report.model)
        add(report.input.fileName)
        for (row in report.requirements) {
            listOf(row.elementId, row.reqId, row.name, row.text, row.source).forEach { add(it) }
            add(row.externalSource)
            add(row.subject)
            target(row.subjectRef)
            listOf(
                row.satisfiedBy,
                row.verifiedBy,
                row.derivedFrom,
                row.derives,
                row.refinedBy,
                row.refines,
                row.contains,
                row.containedIn,
                row.copies,
                row.copiedBy,
                row.traces,
                row.tracedBy,
            ).forEach { links ->
                links.forEach { link ->
                    target(link.target)
                    link.diagrams.forEach { add(it) }
                }
            }
            (row.specializes + row.specializedBy).forEach { target(it) }
            if (total > MAX_REPORT_CHARS) return total
        }
        for (problem in report.problems) {
            add(problem.message)
            problem.elementIds.forEach { add(it) }
            problem.diagrams.forEach { add(it) }
            if (total > MAX_REPORT_CHARS) return total
        }
        return total
    }
}
