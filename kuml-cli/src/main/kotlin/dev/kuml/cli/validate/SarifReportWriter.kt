package dev.kuml.cli.validate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Writes a [ValidationReport] as SARIF 2.1.0 with one run. The output is pure ASCII. */
internal object SarifReportWriter {
    private const val SCHEMA = "https://json.schemastore.org/sarif-2.1.0.json"
    private val prettyJson = Json { prettyPrint = true }

    fun write(
        report: ValidationReport,
        toolVersion: String,
    ): String = asciiOnly(prettyJson.encodeToString(JsonObject.serializer(), document(report = report, toolVersion = toolVersion)))

    private fun document(
        report: ValidationReport,
        toolVersion: String,
    ): JsonObject {
        // Unique rule ids in order of first appearance.
        val rules = LinkedHashMap<String, ReportFinding>()
        for (finding in report.findings) rules.putIfAbsent(finding.ruleId, finding)
        val ruleIndex = rules.keys.withIndex().associate { (index, id) -> id to index }

        return buildJsonObject {
            put("\$schema", SCHEMA)
            put("version", "2.1.0")
            putJsonArray("runs") {
                addJsonObject {
                    putJsonObject("tool") {
                        putJsonObject("driver") {
                            put("name", "kUML")
                            put("version", toolVersion)
                            put("informationUri", "https://kuml.dev")
                            putJsonArray("rules") {
                                for ((id, first) in rules) {
                                    addJsonObject {
                                        put("id", id)
                                        val title = first.ruleDescription
                                        putJsonObject("shortDescription") { put("text", title ?: "kUML ${first.category} rule $id") }
                                        if (title != null) putJsonObject("defaultConfiguration") { put("level", "warning") }
                                    }
                                }
                            }
                        }
                    }
                    // One category per file, so that uploading a directory of reports does not replace results.
                    putJsonObject("automationDetails") { put("id", "kuml-validate/${report.artifactUri}/") }
                    put("columnKind", "utf16CodeUnits")
                    putJsonArray("invocations") {
                        addJsonObject {
                            put("executionSuccessful", report.exitCode == 0 || report.exitCode == 5)
                            put("exitCode", report.exitCode)
                        }
                    }
                    putJsonArray("results") {
                        for (finding in report.findings) {
                            add(result(finding = finding, ruleIndex = ruleIndex.getValue(finding.ruleId), uri = report.artifactUri))
                        }
                    }
                }
            }
        }
    }

    private fun result(
        finding: ReportFinding,
        ruleIndex: Int,
        uri: String,
    ): JsonObject =
        buildJsonObject {
            put("ruleId", finding.ruleId)
            put("ruleIndex", ruleIndex)
            put(
                "level",
                when (finding.level) {
                    ReportLevel.ERROR -> "error"
                    ReportLevel.WARNING -> "warning"
                    ReportLevel.NOTE -> "note"
                },
            )
            putJsonObject("message") { put("text", finding.message) }
            putJsonArray("locations") {
                addJsonObject {
                    putJsonObject("physicalLocation") {
                        putJsonObject("artifactLocation") { put("uri", uri) }
                        val line = finding.line
                        if (line != null && line >= 1) {
                            putJsonObject("region") {
                                put("startLine", line)
                                finding.column?.takeIf { it >= 1 }?.let { put("startColumn", it) }
                            }
                        }
                    }
                    finding.location?.let { name ->
                        putJsonArray("logicalLocations") { addJsonObject { put("fullyQualifiedName", name) } }
                    }
                }
            }
            putJsonObject("properties") {
                put("category", finding.category)
                put("severity", finding.severity)
            }
        }

    /** Characters above `~` only occur inside strings, where `\uXXXX` is equivalent; independent of the console charset. */
    private fun asciiOnly(json: String): String =
        buildString(json.length) {
            for (c in json) {
                if (c.code > 0x7E) {
                    append("\\u").append(c.code.toString(16).padStart(4, '0'))
                } else {
                    append(c)
                }
            }
        }
}
