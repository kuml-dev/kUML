package dev.kuml.plugin.loader.apicheck

import dev.kuml.plugin.loader.manifest.PluginApiVersion

/*
 * The version rule of ADR-0018 (c), applied to snapshot lines. No reflection here.
 */

internal enum class ChangeKind { ADDITIVE, BREAKING_EXPERIMENTAL, BREAKING_STABLE }

internal data class ApiChange(
    val kind: ChangeKind,
    val line: ApiLine,
    val removed: Boolean,
)

internal data class Baseline(
    val version: PluginApiVersion,
    val lines: Set<ApiLine>,
)

/** Packages of experimental API. Everything else counts as stabilising (fail closed). */
private val EXPERIMENTAL_PACKAGES =
    listOf(
        "dev.kuml.plugin.api.codegen",
        "dev.kuml.plugin.api.reverse",
        "dev.kuml.plugin.api.renderer",
        "dev.kuml.codegen",
        "dev.kuml.core.model",
        "dev.kuml.uml",
    )

/** Classes of experimental packages that stabilising API refers to and that are therefore stabilising. */
internal val STABLE_EXCEPTIONS: Set<String> = emptySet()

internal fun isExperimental(className: String): Boolean =
    className.substringBefore(delimiter = '$') !in STABLE_EXCEPTIONS &&
        EXPERIMENTAL_PACKAGES.any { className.startsWith("$it.") }

internal val VERSION_ORDER: Comparator<PluginApiVersion> = compareBy({ it.major }, { it.minor })

private val LINE_ORDER: Comparator<ApiLine> = compareBy({ it.owner }, { it.signature }, { it.requiredOfImplementers })

/**
 * Removed lines are breaking; a changed signature is a removed and an added line. Added lines are additive,
 * unless existing implementers of an existing type would have to provide them.
 */
internal fun diff(
    baseline: Set<ApiLine>,
    current: Set<ApiLine>,
): List<ApiChange> {
    val knownOwners = baseline.map { it.owner }.toSet()

    fun breaking(line: ApiLine) = if (isExperimental(line.owner)) ChangeKind.BREAKING_EXPERIMENTAL else ChangeKind.BREAKING_STABLE

    val removed =
        (baseline - current)
            .sortedWith(LINE_ORDER)
            .map { ApiChange(kind = breaking(it), line = it, removed = true) }
    val added =
        (current - baseline).sortedWith(LINE_ORDER).map { line ->
            val burdensImplementers = line.requiredOfImplementers && line.owner in knownOwners
            ApiChange(
                kind = if (burdensImplementers) breaking(line) else ChangeKind.ADDITIVE,
                line = line,
                removed = false,
            )
        }
    return removed + added
}

/** The lowest version that may follow [from] with [changes]. */
internal fun requiredVersion(
    from: PluginApiVersion,
    changes: List<ApiChange>,
): PluginApiVersion =
    when {
        changes.isEmpty() -> from
        changes.any { it.kind == ChangeKind.BREAKING_STABLE } -> PluginApiVersion(major = from.major + 1, minor = 0)
        else -> PluginApiVersion(major = from.major, minor = from.minor + 1)
    }

private const val STEPS =
    "Make the change compatible, or follow \"Plugin API compatibility\" in docs/api-compatibility.adoc: " +
        "raise KumlPluginApi.VERSION, run ./gradlew clean :kuml-plugin-loader:writePluginApiBaseline, " +
        "review the diff and commit the baseline with the code."

private fun describe(change: ApiChange): String {
    val marker = if (change.removed) "-" else "+"
    return "$marker ${formatLine(change.line)}  (${change.kind})"
}

/** Error messages; empty if the current API matches the history of baselines. */
internal fun checkAgainst(
    baselines: List<Baseline>,
    currentVersion: PluginApiVersion,
    current: Set<ApiLine>,
): List<String> {
    val history = baselines.sortedWith(compareBy(VERSION_ORDER) { it.version })
    val latest = history.lastOrNull() ?: return listOf("No plugin API baseline found. $STEPS")
    val errors = mutableListOf<String>()

    if (latest.version != currentVersion) {
        errors += "KumlPluginApi.VERSION is $currentVersion, the latest baseline is ${latest.version}. $STEPS"
    }

    val changes = diff(baseline = latest.lines, current = current)
    if (changes.isNotEmpty()) {
        val required = requiredVersion(from = latest.version, changes = changes)
        errors +=
            "The plugin API differs from baseline ${latest.version} and needs at least version $required:\n" +
            changes.joinToString(separator = "\n") { describe(it) } + "\n" + STEPS
    }

    history.zipWithNext().forEach { (previous, next) ->
        val required = requiredVersion(from = previous.version, changes = diff(baseline = previous.lines, current = next.lines))
        if (VERSION_ORDER.compare(next.version, required) < 0) {
            errors += "Baseline ${next.version} follows ${previous.version}, but its changes need at least $required."
        }
    }
    return errors
}
