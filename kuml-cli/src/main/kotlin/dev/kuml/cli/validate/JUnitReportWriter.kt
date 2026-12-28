package dev.kuml.cli.validate

/** Writes a [ValidationReport] as JUnit XML: one testsuite per file, one testcase per finding. ASCII only. */
internal object JUnitReportWriter {
    private const val REPLACEMENT = 0xFFFD

    fun write(report: ValidationReport): String {
        val path = report.displayPath
        // Exit 3 and 4 mean the validation could not run: an error, not a failed check.
        val broken = report.exitCode == 3 || report.exitCode == 4
        val failing = report.findings.count { it.level == ReportLevel.ERROR }
        val errors = if (broken) failing else 0
        val failures = if (broken) 0 else failing
        val tests = maxOf(report.findings.size, 1)
        val counts = "tests=\"$tests\" failures=\"$failures\" errors=\"$errors\" skipped=\"0\""
        val used = mutableSetOf<String>()
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<testsuites name=\"kuml validate\" $counts>\n")
            append("  <testsuite name=\"${attribute(path)}\" $counts>\n")
            if (report.findings.isEmpty()) {
                append("    <testcase classname=\"${attribute(path)}\" name=\"validate\" file=\"${attribute(path)}\"/>\n")
            }
            for (finding in report.findings) {
                val base = "[${finding.ruleId}]" + finding.location?.let { " $it" }.orEmpty()
                var name = base
                var n = 1
                while (!used.add(name)) name = "$base #${++n}"
                val line = finding.line?.let { " line=\"$it\"" }.orEmpty()
                append("    <testcase classname=\"${attribute(path)}\" name=\"${attribute(name)}\" ")
                append("file=\"${attribute(path)}\"$line>\n")
                val position =
                    path + finding.line?.let { l -> ":$l" + finding.column?.let { ":$it" }.orEmpty() }.orEmpty()
                val body = text("${finding.message}\n$position")
                if (finding.level == ReportLevel.ERROR) {
                    val tag = if (broken) "error" else "failure"
                    append("      <$tag type=\"${attribute(finding.ruleId)}\" message=\"${attribute(finding.message)}\">")
                    append("$body</$tag>\n")
                } else {
                    append("      <system-out>${text("${finding.level.name}: ")}$body</system-out>\n")
                }
                append("    </testcase>\n")
            }
            append("  </testsuite>\n")
            append("</testsuites>\n")
        }
    }

    private fun attribute(value: String): String = xmlEscape(text = value, attribute = true)

    private fun text(value: String): String = xmlEscape(text = value, attribute = false)

    /** Escapes [text] for XML 1.0; in an [attribute] line breaks and tabs are kept as references. */
    fun xmlEscape(
        text: String,
        attribute: Boolean,
    ): String =
        buildString(text.length) {
            var i = 0
            while (i < text.length) {
                var code = text.codePointAt(i)
                i += Character.charCount(code)
                // Characters XML 1.0 cannot carry, not even as a reference (unpaired surrogates included).
                val illegal =
                    (code < 0x20 && code != 0x9 && code != 0xA && code != 0xD) ||
                        code in 0xD800..0xDFFF ||
                        code == 0xFFFE ||
                        code == 0xFFFF
                if (illegal) code = REPLACEMENT
                when {
                    code == '&'.code -> append("&amp;")
                    code == '<'.code -> append("&lt;")
                    code == '>'.code -> append("&gt;")
                    code == '"'.code -> append("&quot;")
                    code == '\''.code -> append("&apos;")
                    code == '\r'.code -> append("&#13;")
                    code == '\n'.code && attribute -> append("&#10;")
                    code == '\t'.code && attribute -> append("&#9;")
                    code > 0x7E -> append("&#x").append(code.toString(16).uppercase()).append(';')
                    else -> append(code.toChar())
                }
            }
        }
}
