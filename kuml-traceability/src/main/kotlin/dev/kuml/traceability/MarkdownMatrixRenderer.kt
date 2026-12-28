package dev.kuml.traceability

/**
 * Markdown form of a [TraceabilityReport]. Every string from the model is escaped. The wording states
 * that links exist, never that a requirement is met: a linked test case is not a test result.
 */
public object MarkdownMatrixRenderer {
    /** @throws TraceabilityLimitException when the document would be too large. */
    public fun render(report: TraceabilityReport): String {
        val out = StringBuilder()

        fun line(text: String = "") {
            if (out.length + text.length + 1 > MAX_REPORT_CHARS) throw reportTooLarge()
            out.append(text).append('\n')
        }

        fun row(cells: List<Cell>) = line(cells.joinToString(separator = " | ", prefix = "| ", postfix = " |") { orDash(it) })

        val summary = report.summary
        line("# Traceability matrix: ${MarkdownText.cell(report.model)}")
        line()
        line("- Tool: ${MarkdownText.cell(report.tool.name)} ${MarkdownText.cell(report.tool.version)}")
        line("- Schema version: ${report.schemaVersion}")
        line("- Input SHA-256: ${MarkdownText.cell(report.input.sha256)}")
        report.input.fileName?.let { line("- Input file: ${MarkdownText.cell(it)}") }
        line()
        line(
            "Requirements: ${summary.requirements}, with satisfy link: ${summary.withSatisfyLink}, " +
                "with verification evidence linked: ${summary.withVerificationLink}, problems: ${summary.problems}",
        )
        if (report.problems.isNotEmpty()) {
            line()
            line("**${summary.problems} problem(s) found, see Problems below.**")
        }
        line()

        if (report.requirements.isEmpty()) {
            line("The model declares no requirements.")
        } else {
            line("| Requirement | Text | Satisfied by | Verification evidence | Declared status (model) | Priority |")
            line("| --- | --- | --- | --- | --- | --- |")
            report.requirements.forEach { r ->
                row(
                    listOf(
                        requirement(r),
                        Cell().user(r.text),
                        satisfaction(r),
                        verification(r),
                        Cell().user(r.declaredStatus.orEmpty()),
                        Cell().user(r.declaredPriority.orEmpty()),
                    ),
                )
            }
            line()
            line("## Origin and relations")
            line()
            line(
                "| Requirement | Source | Subject | Derived from / derives | Refined by | Contains / contained in " +
                    "| Copy | Trace | Specializes |",
            )
            line("| --- | --- | --- | --- | --- | --- | --- | --- | --- |")
            report.requirements.forEach { r ->
                row(
                    listOf(
                        requirement(r),
                        source(r),
                        subject(r),
                        relations("from" to r.derivedFrom.targets(), "derives" to r.derives.targets()),
                        relations("by" to r.refinedBy.targets(), "refines" to r.refines.targets()),
                        relations("contains" to r.contains.targets(), "in" to r.containedIn.targets()),
                        relations("copy of" to r.copies.targets(), "copied by" to r.copiedBy.targets()),
                        relations("to" to r.traces.targets(), "from" to r.tracedBy.targets()),
                        relations("specializes" to r.specializes, "specialized by" to r.specializedBy),
                    ),
                )
            }
        }

        line()
        line("## Problems")
        line()
        if (report.problems.isEmpty()) {
            line("None found in the model.")
        } else {
            report.problems.forEach { line("- ${it.kind}: ${MarkdownText.cell(it.message)}") }
        }
        return out.toString().trimEnd('\n')
    }

    private fun orDash(cell: Cell): String = if (cell.isEmpty) "-" else cell.toString()

    private fun List<Link>.targets(): List<LinkTarget> = map { it.target }

    private fun requirement(r: RequirementRow): Cell {
        val cell = Cell()
        if (r.reqId.isNotEmpty()) cell.user(r.reqId).literal(" ")
        cell.user(r.name)
        if (r.external) cell.literal(" (external)")
        if (r.assumption) cell.literal(" (assumption)")
        return cell
    }

    private fun Cell.target(t: LinkTarget): Cell =
        if (t.resolved) {
            user(t.kind.orEmpty()).literal(" ").user(t.name?.takeIf { it.isNotEmpty() } ?: t.id)
        } else {
            literal("⚠ missing ").user(t.id)
        }

    private fun Cell.targets(list: List<LinkTarget>): Cell {
        list.forEachIndexed { index, t ->
            if (index > 0) literal(", ")
            target(t)
        }
        return this
    }

    private fun satisfaction(r: RequirementRow): Cell =
        when (r.satisfaction) {
            LinkState.LINKED -> Cell().literal("linked: ").targets(r.satisfiedBy.targets())
            LinkState.UNRESOLVED -> Cell().literal("unresolved: ").targets(r.satisfiedBy.targets())
            LinkState.NONE -> Cell().literal("none")
        }

    private fun verification(r: RequirementRow): Cell =
        when (r.verification) {
            LinkState.LINKED -> Cell().literal("evidence linked: ").targets(r.verifiedBy.targets())
            LinkState.UNRESOLVED -> Cell().literal("unresolved link: ").targets(r.verifiedBy.targets())
            LinkState.NONE -> Cell().literal("no evidence linked")
        }

    private fun source(r: RequirementRow): Cell {
        val cell = Cell().user(r.source)
        r.externalSource?.let {
            if (!cell.isEmpty) cell.literal("; ")
            cell.literal("external document ").user(it)
        }
        return cell
    }

    private fun subject(r: RequirementRow): Cell {
        val cell = Cell().user(r.subject.orEmpty())
        r.subjectRef?.let {
            if (!cell.isEmpty) cell.literal("; ")
            cell.target(it)
        }
        return cell
    }

    private fun relations(vararg groups: Pair<String, List<LinkTarget>>): Cell {
        val cell = Cell()
        groups.filter { it.second.isNotEmpty() }.forEach { (label, list) ->
            if (!cell.isEmpty) cell.literal("; ")
            cell.literal("$label: ").targets(list)
        }
        return cell
    }
}
