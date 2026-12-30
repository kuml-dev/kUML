package dev.kuml.cli.plugin

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.loader.PluginCompatibility
import dev.kuml.plugin.loader.registry.PluginRelease
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.io.IOException
import java.security.MessageDigest

/** Result of [releaseEntryOf]. */
internal sealed interface ReleaseEntryResult {
    class Entry(
        val release: PluginRelease,
        val pluginId: String,
    ) : ReleaseEntryResult

    class Rejected(
        val problems: List<ReleaseProblem>,
    ) : ReleaseEntryResult
}

/**
 * The `releases` element for [jarBytes], published at [url]. Hash, size and manifest come from the same bytes.
 * No plugin code is run, nothing is fetched or written.
 */
internal fun releaseEntryOf(
    jarBytes: ByteArray,
    url: String,
): ReleaseEntryResult {
    val problems = mutableListOf<ReleaseProblem>()
    RegistryReleaseRules.urlProblem(url)?.let {
        problems +=
            ReleaseProblem(
                message = "--url is not allowed: $it",
                fix = "publish the JAR under a permanent https URL with a plain file name ending in .jar.",
            )
    }
    if (jarBytes.size > RegistryReleaseRules.MAX_JAR_BYTES) {
        problems +=
            ReleaseProblem(
                message = "the JAR is larger than ${RegistryReleaseRules.MAX_JAR_BYTES} bytes",
                fix = "make the JAR smaller.",
            )
        return ReleaseEntryResult.Rejected(problems = problems)
    }
    val manifest =
        try {
            val bytes = RegistryJar.readManifest(jar = jarBytes)
            val json = RegistryReleaseRules.parseManifest(bytes)
            val found = RegistryReleaseRules.manifestProblems(json)
            problems += found
            // Only if the rules found nothing: otherwise it mostly repeats them.
            if (found.isEmpty()) RegistryReleaseRules.clientProblem(bytes)?.let { problems += it }
            json
        } catch (e: ReleaseProblemException) {
            problems += e.problem
            null
        }
    if (manifest == null || problems.isNotEmpty()) return ReleaseEntryResult.Rejected(problems = problems)

    fun field(name: String): String = checkNotNull(RegistryReleaseRules.text(manifest[name]))
    val release =
        PluginRelease(
            version = field("version"),
            pluginApiVersion = field("pluginApiVersion"),
            kumlVersionRange = RegistryReleaseRules.text(manifest["kumlVersionRange"]),
            url = url,
            sha256 =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest(jarBytes)
                    .joinToString("") { "%02x".format(it) },
            size = jarBytes.size.toLong(),
            permissions =
                (manifest["permissions"] as JsonArray)
                    .mapNotNull { RegistryReleaseRules.text(it) }
                    .distinct(),
        )
    return ReleaseEntryResult.Entry(release = release, pluginId = field("id"))
}

private val releaseJson =
    Json {
        prettyPrint = true
        encodeDefaults = false
    }

/** `kuml plugin release-entry <plugin.jar> --url <https-url>` */
internal class PluginReleaseEntryCommand : CliktCommand(name = "release-entry") {
    private val jar by argument(name = "plugin.jar", help = "The plugin JAR exactly as it is published")
        .file(mustExist = true, canBeDir = false, mustBeReadable = true)

    private val url by option("--url", help = "Permanent https URL under which the JAR is published").required()

    override fun help(context: Context): String =
        "Print the registry `releases` entry (JSON) for a plugin JAR. Checks the rules of plugins.kuml.dev; runs no " +
            "plugin code, uploads and fetches nothing."

    override fun run() {
        val bytes =
            try {
                // One read: hash, size and manifest are of the same bytes. One byte more shows that it is too large.
                jar.inputStream().use { it.readNBytes(RegistryReleaseRules.MAX_JAR_BYTES + 1) }
            } catch (e: IOException) {
                echo("Error: cannot read '${safe(jar.name)}' (${e.javaClass.simpleName}).", err = true)
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        when (val result = releaseEntryOf(jarBytes = bytes, url = url)) {
            is ReleaseEntryResult.Rejected -> {
                result.problems.forEach {
                    echo("Error: ${safeMessage(it.message)}", err = true)
                    echo("  Fix: ${safeMessage(it.fix)}", err = true)
                }
                throw ProgramResult(ExitCodes.VALIDATION_VIOLATIONS)
            }
            is ReleaseEntryResult.Entry -> {
                echo(releaseJson.encodeToString(PluginRelease.serializer(), result.release))
                hints(result)
            }
        }
    }

    private fun hints(entry: ReleaseEntryResult.Entry) {
        echo("Plugin id: ${safe(entry.pluginId)}", err = true)
        echo(
            "The URL was not fetched: exactly this file has to be available there, and its signature, if any, at " +
                "the same URL plus .sig.",
            err = true,
        )
        PluginCompatibility
            .incompatibility(
                id = entry.pluginId,
                pluginApiVersion = entry.release.pluginApiVersion,
                kumlVersionRange = entry.release.kumlVersionRange,
                runtimeVersion = parseRuntimeVersion(),
            )?.let { echo("Note: this kUML would not install it. ${safeMessage(it)}", err = true) }
    }
}
