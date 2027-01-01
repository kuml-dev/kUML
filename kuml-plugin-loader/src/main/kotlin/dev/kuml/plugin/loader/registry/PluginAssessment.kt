package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.install.PluginInstallRecord
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginSignatureState
import dev.kuml.plugin.loader.install.sameFileName
import dev.kuml.plugin.loader.loader.PluginCompatibility
import dev.kuml.plugin.loader.loader.PluginJarException
import dev.kuml.plugin.loader.loader.PluginJarSnapshot
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.scan.InstalledPlugin
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.time.LocalDate

private const val MAX_DETAIL_LENGTH = 300

/** How much a [PluginWarning] speaks against a plugin. */
public enum class PluginWarningSeverity {
    WARNING,

    /** Worth knowing, but nothing against the plugin. */
    NOTE,
}

/** What the registry part of a [PluginAssessment] is based on. */
public enum class RegistryCheck {
    /** A readable registry entry was looked at. */
    CHECKED,

    /** The registry does not list the plugin. */
    NOT_LISTED,

    /** The entry of the plugin, or an entry without a readable id, could not be read. */
    UNREADABLE,

    /** The registry could not be loaded. */
    UNAVAILABLE,

    /** The registry was not asked. */
    NOT_CHECKED,
}

/** The kinds of findings, in the order they are listed within one severity. */
public enum class PluginWarningCode(
    public val severity: PluginWarningSeverity,
) {
    LOCAL_NOT_LOADABLE(PluginWarningSeverity.WARNING),
    LOCAL_INCOMPATIBLE(PluginWarningSeverity.WARNING),
    SIGNATURE_NOT_VERIFIED(PluginWarningSeverity.WARNING),
    SIGNATURE_CHECK_SKIPPED(PluginWarningSeverity.WARNING),
    SIGNATURE_NOT_CHECKED(PluginWarningSeverity.WARNING),
    REGISTRY_DUPLICATE_ID(PluginWarningSeverity.WARNING),
    REGISTRY_ENTRY_PARTLY_UNREADABLE(PluginWarningSeverity.WARNING),
    REGISTRY_NO_SIGNING_KEY(PluginWarningSeverity.WARNING),
    REGISTRY_NO_USABLE_KEY(PluginWarningSeverity.WARNING),
    REGISTRY_NO_COMPATIBLE_RELEASE(PluginWarningSeverity.WARNING),
    REGISTRY_VERSION_NOT_LISTED(PluginWarningSeverity.WARNING),
    REGISTRY_VERSION_AMBIGUOUS(PluginWarningSeverity.WARNING),
    REGISTRY_HASH_DIFFERS(PluginWarningSeverity.WARNING),
    REGISTRY_KEY_REVOKED(PluginWarningSeverity.NOTE),
    REGISTRY_NO_RELEASE(PluginWarningSeverity.NOTE),
}

/** One finding. */
public class PluginWarning internal constructor(
    public val code: PluginWarningCode,
    /** Sanitised, at most 300 characters. May repeat registry-controlled text. */
    public val detail: String?,
) {
    /** Fixed English sentence for [code], without [detail]. */
    public val englishText: String
        get() =
            when (code) {
                PluginWarningCode.LOCAL_NOT_LOADABLE -> "kUML will not load the installed file."
                PluginWarningCode.LOCAL_INCOMPATIBLE -> "The installed plugin is not compatible with this kUML."
                PluginWarningCode.SIGNATURE_NOT_VERIFIED -> "Installed without a verified signature (--allow-unsigned)."
                PluginWarningCode.SIGNATURE_CHECK_SKIPPED -> "Installed with the signature check skipped."
                PluginWarningCode.SIGNATURE_NOT_CHECKED -> "Adopted into the install record; no signature was checked."
                PluginWarningCode.REGISTRY_DUPLICATE_ID ->
                    "The registry lists this plugin ID more than once; the first readable entry is used."
                PluginWarningCode.REGISTRY_ENTRY_PARTLY_UNREADABLE -> "Some releases of this registry entry could not be read."
                PluginWarningCode.REGISTRY_NO_SIGNING_KEY -> "The registry lists no signing key for this plugin."
                PluginWarningCode.REGISTRY_NO_USABLE_KEY -> "The registry lists no signing key that is usable today."
                PluginWarningCode.REGISTRY_NO_COMPATIBLE_RELEASE -> "No listed release can be installed on this kUML."
                PluginWarningCode.REGISTRY_VERSION_NOT_LISTED -> "The installed version is not listed in the registry."
                PluginWarningCode.REGISTRY_VERSION_AMBIGUOUS -> "The registry lists the installed version more than once."
                PluginWarningCode.REGISTRY_HASH_DIFFERS ->
                    "The installed file differs from the registry release of the same version."
                PluginWarningCode.REGISTRY_KEY_REVOKED -> "One or more signing keys are revoked; another key is usable."
                PluginWarningCode.REGISTRY_NO_RELEASE -> "The registry lists no installable release."
            }
}

/** The findings about one plugin and what they are based on. */
public class PluginAssessment internal constructor(
    public val registry: RegistryCheck,
    /** `false` if a declared `kumlVersionRange` could not be checked because this kUML has no readable version. */
    public val versionRangeChecked: Boolean,
    /** [PluginWarningSeverity.WARNING] before [PluginWarningSeverity.NOTE], otherwise in [PluginWarningCode] order. */
    public val warnings: List<PluginWarning>,
)

/**
 * Collects what speaks against a plugin, from the local files and the registry index.
 *
 * This is **not a security review**: an empty list says nothing about what the code of a plugin does. Plugins are
 * not sandboxed or isolated; their code runs with the full rights of the user. The registry keys are claims of the
 * registry and say nothing about which key a JAR was actually signed with.
 *
 * Reads files only. Runs no plugin code and changes nothing.
 */
public object PluginAssessor {
    /** Findings about a registry entry of [index], without anything installed. */
    public fun ofEntry(
        entry: PluginRegistryEntry,
        index: PluginRegistryIndex,
        runtimeVersion: PluginVersion?,
        today: LocalDate = LocalDate.now(),
    ): PluginAssessment =
        PluginAssessment(
            registry = RegistryCheck.CHECKED,
            versionRangeChecked = runtimeVersion != null || entry.releases.none { it.kumlVersionRange != null },
            warnings =
                ordered(
                    entryWarnings(entry = entry, index = index, today = today) +
                        listOfNotNull(releaseWarning(entry = entry, runtimeVersion = runtimeVersion)),
                ),
        )

    /** Findings about an installed plugin. [index] is `null` if the registry could not be loaded. */
    public fun ofInstalled(
        plugin: InstalledPlugin,
        index: PluginRegistryIndex?,
        runtimeVersion: PluginVersion?,
        today: LocalDate = LocalDate.now(),
    ): PluginAssessment {
        val id = plugin.manifest.id
        val entry = index?.find(id)
        val local = localState(plugin = plugin, needHash = entry != null)
        val registryWarnings =
            if (entry == null) {
                emptyList()
            } else {
                entryWarnings(entry = entry, index = index, today = today) +
                    installedVersionWarnings(
                        entry = entry,
                        partlyUnreadable = id in index.skips.releaseIds,
                        version = plugin.manifest.version,
                        localSha256 = local.sha256,
                    )
            }
        return PluginAssessment(
            registry = registryCheck(id = id, index = index),
            versionRangeChecked = rangeChecked(plugin = plugin, runtimeVersion = runtimeVersion),
            warnings = ordered(localWarnings(plugin = plugin, local = local, runtimeVersion = runtimeVersion) + registryWarnings),
        )
    }

    /** Findings about an installed plugin from its files only; the registry is not asked. */
    public fun localOnly(
        plugin: InstalledPlugin,
        runtimeVersion: PluginVersion?,
    ): PluginAssessment =
        PluginAssessment(
            registry = RegistryCheck.NOT_CHECKED,
            versionRangeChecked = rangeChecked(plugin = plugin, runtimeVersion = runtimeVersion),
            warnings =
                ordered(
                    localWarnings(
                        plugin = plugin,
                        local = localState(plugin = plugin, needHash = false),
                        runtimeVersion = runtimeVersion,
                    ),
                ),
        )

    private fun rangeChecked(
        plugin: InstalledPlugin,
        runtimeVersion: PluginVersion?,
    ): Boolean = runtimeVersion != null || plugin.manifest.kumlVersionRange == null

    private fun registryCheck(
        id: String,
        index: PluginRegistryIndex?,
    ): RegistryCheck =
        when {
            index == null -> RegistryCheck.UNAVAILABLE
            index.readableCount(id) > 0 -> RegistryCheck.CHECKED
            id in index.skips.entriesById || index.skips.entriesWithoutId > 0 -> RegistryCheck.UNREADABLE
            else -> RegistryCheck.NOT_LISTED
        }

    private fun entryWarnings(
        entry: PluginRegistryEntry,
        index: PluginRegistryIndex,
        today: LocalDate,
    ): List<PluginWarning> {
        val found = mutableListOf<PluginWarning>()
        val unreadable = index.skips.entriesById[entry.id] ?: 0
        val readable = index.readableCount(entry.id)
        if (readable >= 1 && readable + unreadable >= 2) {
            found +=
                warning(
                    code = PluginWarningCode.REGISTRY_DUPLICATE_ID,
                    detail = if (unreadable > 0) "$unreadable of them unreadable" else null,
                )
        }
        val partlyUnreadable = entry.id in index.skips.releaseIds
        if (partlyUnreadable) found += warning(code = PluginWarningCode.REGISTRY_ENTRY_PARTLY_UNREADABLE)
        if (entry.releases.isEmpty() && !partlyUnreadable) found += warning(code = PluginWarningCode.REGISTRY_NO_RELEASE)
        found += keyWarnings(entry = entry, hasReleases = entry.releases.isNotEmpty() || partlyUnreadable, today = today)
        return found
    }

    private fun keyWarnings(
        entry: PluginRegistryEntry,
        hasReleases: Boolean,
        today: LocalDate,
    ): List<PluginWarning> {
        if (entry.signingKeys.isEmpty()) {
            // Without a release there is nothing a key would sign.
            return if (hasReleases) listOf(warning(code = PluginWarningCode.REGISTRY_NO_SIGNING_KEY)) else emptyList()
        }
        val statuses = entry.signingKeys.map { it.effectiveStatus(today) }
        if (EffectiveKeyStatus.ACTIVE !in statuses) {
            return listOf(warning(code = PluginWarningCode.REGISTRY_NO_USABLE_KEY, detail = entry.keyStatusSummary(today)))
        }
        val revoked = statuses.count { it == EffectiveKeyStatus.REVOKED }
        if (revoked == 0) return emptyList()
        return listOf(warning(code = PluginWarningCode.REGISTRY_KEY_REVOKED, detail = "$revoked revoked"))
    }

    private fun releaseWarning(
        entry: PluginRegistryEntry,
        runtimeVersion: PluginVersion?,
    ): PluginWarning? {
        // Without a readable kUML version the ranges cannot be checked; the plugin API still is.
        val checked =
            if (runtimeVersion != null) entry else entry.copy(releases = entry.releases.map { it.copy(kumlVersionRange = null) })
        val choice = PluginReleaseSelection.choose(entry = checked, runtimeVersion = runtimeVersion ?: NO_VERSION)
        if (choice !is PluginReleaseChoice.Incompatible) return null
        return warning(code = PluginWarningCode.REGISTRY_NO_COMPATIBLE_RELEASE, detail = choice.reason)
    }

    private fun installedVersionWarnings(
        entry: PluginRegistryEntry,
        partlyUnreadable: Boolean,
        version: String,
        localSha256: String?,
    ): List<PluginWarning> {
        val parsed = PluginVersion.parseOrNull(version)
        val matching = entry.releases.filter { sameVersion(listed = it.version, installed = version, parsed = parsed) }
        return when {
            matching.size > 1 -> listOf(warning(code = PluginWarningCode.REGISTRY_VERSION_AMBIGUOUS))
            matching.size == 1 ->
                if (localSha256 != null && !matching.single().sha256.equals(localSha256, ignoreCase = true)) {
                    listOf(warning(code = PluginWarningCode.REGISTRY_HASH_DIFFERS))
                } else {
                    emptyList()
                }
            // Nothing is listed, or the missing version may be among the unreadable releases.
            entry.releases.isEmpty() || partlyUnreadable -> emptyList()
            else -> listOf(warning(code = PluginWarningCode.REGISTRY_VERSION_NOT_LISTED))
        }
    }

    private fun sameVersion(
        listed: String,
        installed: String,
        parsed: PluginVersion?,
    ): Boolean {
        val other = PluginVersion.parseOrNull(listed)
        return if (parsed != null && other != null) parsed.compareTo(other) == 0 else listed == installed
    }

    private fun localWarnings(
        plugin: InstalledPlugin,
        local: LocalState,
        runtimeVersion: PluginVersion?,
    ): List<PluginWarning> {
        val found = mutableListOf<PluginWarning>()
        local.refusal?.let {
            found += warning(code = PluginWarningCode.LOCAL_NOT_LOADABLE, detail = it.name.lowercase())
        }
        val manifest = plugin.manifest
        PluginCompatibility
            .incompatibility(
                id = manifest.id,
                pluginApiVersion = manifest.pluginApiVersion,
                kumlVersionRange = if (runtimeVersion == null) null else manifest.kumlVersionRange,
                runtimeVersion = runtimeVersion ?: NO_VERSION,
            )?.let { found += warning(code = PluginWarningCode.LOCAL_INCOMPATIBLE, detail = it) }
        when (local.record?.signature) {
            PluginSignatureState.UNVERIFIED_ACCEPTED -> found += warning(code = PluginWarningCode.SIGNATURE_NOT_VERIFIED)
            PluginSignatureState.CHECK_SKIPPED -> found += warning(code = PluginWarningCode.SIGNATURE_CHECK_SKIPPED)
            PluginSignatureState.NOT_CHECKED -> found += warning(code = PluginWarningCode.SIGNATURE_NOT_CHECKED)
            PluginSignatureState.VERIFIED, null -> Unit
        }
        return found
    }

    /**
     * What the loader would say about the JAR, its record and its hash. Reads the record once and the JAR at most
     * once. [needHash]: also hash a JAR that is refused by its name, to compare it with the registry.
     */
    private fun localState(
        plugin: InstalledPlugin,
        needHash: Boolean,
    ): LocalState {
        val jar = plugin.jar
        val id = plugin.manifest.id
        val store = PluginInstallStore(dir = jar.absoluteFile.parentFile.toPath())
        val snapshot = store.snapshot()
        val byName = store.checkName(snapshot = snapshot, jar = jar, pluginId = id)
        if (byName != null && !needHash) return LocalState(refusal = byName.reason, record = null, sha256 = null)
        val sha256 =
            try {
                PluginJarSnapshot.readHashed(jar = jar).sha256
            } catch (e: PluginJarException) {
                return LocalState(refusal = byName?.reason ?: PluginLoadFailureReason.UNREADABLE_JAR, record = null, sha256 = null)
            }
        val refusal = byName ?: store.check(snapshot = snapshot, jar = jar, pluginId = id, sha256 = sha256)
        val record =
            if (refusal != null) {
                null
            } else {
                (snapshot as? PluginInstallStore.Snapshot.Ok)?.records?.firstOrNull {
                    sameFileName(a = it.fileName, b = jar.name) && it.sha256 == sha256
                }
            }
        return LocalState(refusal = refusal?.reason, record = record, sha256 = sha256)
    }

    private fun warning(
        code: PluginWarningCode,
        detail: String? = null,
    ): PluginWarning =
        PluginWarning(
            code = code,
            detail = detail?.let { PluginDisplayText.sanitize(raw = it, maxLength = MAX_DETAIL_LENGTH) },
        )

    private fun ordered(warnings: List<PluginWarning>): List<PluginWarning> =
        warnings.sortedWith(compareBy<PluginWarning> { it.code.severity.ordinal }.thenBy { it.code.ordinal })

    private class LocalState(
        val refusal: PluginLoadFailureReason?,
        val record: PluginInstallRecord?,
        val sha256: String?,
    )

    // Only passed where no range is checked.
    private val NO_VERSION = PluginVersion(major = 0, minor = 0, patch = 0)
}
