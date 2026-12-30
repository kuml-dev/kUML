package dev.kuml.cli.plugin

import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Why a `kumlVersionRange` cannot be published. */
internal enum class RangeProblem { INVALID, INCLUDES_0_60_0 }

/**
 * What `plugins.kuml.dev` requires of a release, so that an author learns it before the pull request. The source of
 * truth is the registry: `schema/v1/\*.json`, `scripts/lib/{releases,range}.mjs` and `scripts/check-releases.mjs`;
 * keep this in step. The client does not apply these rules to what it installs.
 */
internal object RegistryReleaseRules {
    const val MAX_JAR_BYTES: Int = 67_108_864

    private const val MAX_URL_LENGTH = 2048
    private const val MAX_FILE_NAME_LENGTH = 128

    // The `url` pattern of the index schema.
    private val URL_PATTERN =
        Regex("""(?!.*\.\.)https://[a-z0-9.-]+/(?:[A-Za-z0-9_.~+%-]+/)*[A-Za-z0-9_][A-Za-z0-9._+-]*\.jar""")
    private val DEVICE_FILE = Regex("""(con|prn|aux|nul|com\d|lpt\d)(\..*)?""", RegexOption.IGNORE_CASE)
    private val NUMBER_LABEL = Regex("""\d+|0x[0-9a-f]*""")
    private val BAD_ESCAPE = Regex("""%(?![0-9A-Fa-f]{2})""")

    private val PLAIN_VERSION = Regex("""\d{1,9}\.\d{1,9}\.\d{1,9}""")
    private val RELEASE_VERSION = Regex("""(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})""")
    private val API_VERSION = Regex("""(0|[1-9]\d{0,3})\.(0|[1-9]\d{0,3})""")

    // Longer operators first, so that ">=" is not read as ">".
    private val OPERATORS = listOf(">=", ">", "<=", "<", "=")
    private val LIMIT = listOf(0L, 60L, 0L)

    private val PERMISSIONS = setOf("render.read-resources", "fs.read", "fs.write", "network.http", "process.exec")
    private val CATEGORIES = setOf("theme", "renderer", "layout", "codegen", "reverse")
    private val JSON_LITERAL = Regex("""true|false|null|-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")

    private const val MANIFEST_FIX = "correct the kuml-plugin.json inside the JAR, rebuild it and publish it under a new version."
    private const val RANGE_FIX =
        "drop kumlVersionRange from the kuml-plugin.json (it is optional), or use a range that starts after 0.60.0, " +
            "e.g. \">=0.61.0, <1.0.0\" or \"[0.61.0,1.0.0)\"; rebuild the JAR and publish it under a new version."
    private const val API_FIX =
        "build the plugin against the plugin API of a kUML version after 0.60.0, add \"pluginApiVersion\": \"1.0\" to its " +
            "kuml-plugin.json, rebuild the JAR and publish it under a new version."

    /** Null if [url] can be the `url` of a release, otherwise the reason. */
    fun urlProblem(url: String): String? {
        if (url.length > MAX_URL_LENGTH) return "it is longer than $MAX_URL_LENGTH characters"
        if (!URL_PATTERN.matches(url)) {
            return "it must be https://<lower-case host>/<path>/<name>.jar without port, user information, query, " +
                "fragment or \"..\""
        }
        val rest = url.removePrefix("https://")
        val labels = rest.substringBefore('/').split('.')
        if (labels.any { it.isEmpty() }) return "the host has an empty label or ends with a dot"
        if (NUMBER_LABEL.matches(labels.last())) return "the host is an IP address"
        val segments = rest.substringAfter('/').split('/')
        val dots = segments.map { it.replace("%2e", ".", ignoreCase = true) }
        if (dots.any { it == "." || it == ".." } || BAD_ESCAPE.containsMatchIn(url)) return "it is not written in its normalised form"
        val file = segments.last()
        if (file.length > MAX_FILE_NAME_LENGTH) return "the file name is longer than $MAX_FILE_NAME_LENGTH characters"
        if (DEVICE_FILE.matches(file)) return "the file name is a Windows device name"
        return null
    }

    /** Null if [range] can be published: readable and excluding kUML 0.60.0 by a plain `X.Y.Z` lower bound. */
    fun rangeProblem(range: String): RangeProblem? {
        if (range.any { it !in ' '..'~' } || KumlVersionRange(range).validationError() != null) return RangeProblem.INVALID
        val text = range.trim()
        val excluded =
            if (text.startsWith('[') || text.startsWith('(')) {
                val operator = if (text.startsWith('[')) ">=" else ">"
                excludes(operator = operator, bound = text.substring(1).substringBefore(','))
            } else {
                text.split(',').any { part ->
                    val condition = part.trim()
                    val operator = OPERATORS.first { condition.startsWith(it) }
                    excludes(operator = operator, bound = condition.removePrefix(operator))
                }
            }
        return if (excluded) null else RangeProblem.INCLUDES_0_60_0
    }

    private fun excludes(
        operator: String,
        bound: String,
    ): Boolean {
        val value = bound.trim()
        if (!PLAIN_VERSION.matches(value)) return false
        val parts = value.split('.').map { it.toLong() }
        val order =
            parts.indices
                .firstOrNull { parts[it] != LIMIT[it] }
                ?.let { parts[it].compareTo(LIMIT[it]) }
                ?: 0
        return when (operator) {
            ">=", "=" -> order > 0
            ">" -> order >= 0
            else -> false
        }
    }

    /** The manifest as a JSON object, read as strictly as the registry reads it. */
    fun parseManifest(bytes: ByteArray): JsonObject {
        val bom = byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte())
        if (bytes.size >= bom.size && bytes.copyOf(bom.size).contentEquals(bom)) invalid("starts with a byte order mark")
        val element =
            try {
                val text = decode(bytes)
                // kotlinx.serialization also takes raw control characters in strings, which are not JSON.
                if (hasRawControlCharacter(text)) invalid("is not valid UTF-8 JSON")
                Json.parseToJsonElement(text)
            } catch (e: CharacterCodingException) {
                invalid("is not valid UTF-8 JSON")
            } catch (e: IllegalArgumentException) {
                invalid("is not valid UTF-8 JSON")
            } catch (e: StackOverflowError) {
                invalid("is nested too deeply")
            }
        // kotlinx.serialization also takes unquoted words, which are not JSON.
        if (!onlyJsonLiterals(element)) invalid("is not valid UTF-8 JSON")
        return element as? JsonObject ?: invalid("is not a JSON object")
    }

    private fun decode(bytes: ByteArray): String =
        Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()

    /** True if [json] has a character below U+0020 that JSON forbids there: any in a string, outside all but tab, LF and CR. */
    private fun hasRawControlCharacter(json: String): Boolean {
        var inString = false
        var escaped = false
        for (char in json) {
            if (char < ' ' && (inString || char !in "\t\n\r")) return true
            when {
                escaped -> escaped = false
                inString && char == '\\' -> escaped = true
                char == '"' -> inString = !inString
            }
        }
        return false
    }

    private fun onlyJsonLiterals(root: JsonElement): Boolean {
        val pending = ArrayDeque(listOf(root))
        while (pending.isNotEmpty()) {
            when (val element = pending.removeLast()) {
                is JsonObject -> pending.addAll(element.values)
                is JsonArray -> pending.addAll(element)
                is JsonPrimitive -> if (!element.isString && !JSON_LITERAL.matches(element.content)) return false
            }
        }
        return true
    }

    private fun invalid(reason: String): Nothing =
        throw ReleaseProblemException(ReleaseProblem(message = "kuml-plugin.json inside the JAR $reason", fix = MANIFEST_FIX))

    /** Everything that is wrong with [manifest], the raw JSON object of the JAR. */
    fun manifestProblems(manifest: JsonObject): List<ReleaseProblem> {
        val problems = mutableListOf<ReleaseProblem>()

        fun problem(
            message: String,
            fix: String = MANIFEST_FIX,
        ) {
            problems += ReleaseProblem(message = "kuml-plugin.json $message", fix = fix)
        }

        manifest.filterValues { it is JsonNull }.keys.forEach { problem("has null in \"$it\"") }
        val schemaVersion = manifest["schemaVersion"] as? JsonPrimitive
        if (schemaVersion == null || schemaVersion.isString || schemaVersion.content != "1") problem("needs \"schemaVersion\": 1")
        for (field in listOf("id", "name", "version")) {
            if (text(manifest[field]).isNullOrEmpty()) problem("needs a non-empty string \"$field\"")
        }

        val id = text(manifest["id"])
        if (!id.isNullOrEmpty()) {
            val source = installSourceOf(id)
            if (source !is InstallSource.Registry || source.id != id) {
                problem("\"id\" $id cannot be installed by id: use lower-case letters, digits, \"-\" and \".\"")
            }
        }
        val version = text(manifest["version"])
        if (!version.isNullOrEmpty() && !RELEASE_VERSION.matches(version)) {
            problem("\"version\" $version is not a plain X.Y.Z version; pre-releases cannot be published as a release")
        }

        val api = text(manifest["pluginApiVersion"])
        if ("pluginApiVersion" !in manifest) {
            problem(message = "has no \"pluginApiVersion\"", fix = API_FIX)
        } else if (api == null || !API_VERSION.matches(api)) {
            problem(message = "needs \"pluginApiVersion\" to be <major>.<minor>", fix = API_FIX)
        }

        manifest["kumlVersionRange"]?.let { element ->
            val range = text(element)
            when (range?.let { rangeProblem(it) } ?: if (range == null) RangeProblem.INVALID else null) {
                RangeProblem.INVALID -> problem(message = "\"kumlVersionRange\" is not a valid range", fix = RANGE_FIX)
                RangeProblem.INCLUDES_0_60_0 ->
                    problem(message = "\"kumlVersionRange\" $range does not exclude kUML 0.60.0", fix = RANGE_FIX)
                null -> Unit
            }
        }

        val permissions = manifest["permissions"] as? JsonArray
        if (permissions == null || !permissions.all { text(it) in PERMISSIONS }) {
            problem("needs \"permissions\" to be an array of known permissions (${PERMISSIONS.joinToString(", ")}), also if empty")
        }
        val extensions = manifest["extensions"] as? JsonArray
        if (extensions.isNullOrEmpty() || !extensions.all { isExtension(it) }) {
            problem("needs a non-empty \"extensions\" array with category, implementation and id")
        }
        return problems
    }

    /** What kUML itself refuses when it reads the manifest; null if it can read it. */
    fun clientProblem(bytes: ByteArray): ReleaseProblem? =
        try {
            PluginManifestParser.parse(bytes.toString(Charsets.UTF_8))
            null
        } catch (e: ManifestParseException) {
            ReleaseProblem(
                message = "kUML cannot read kuml-plugin.json: ${e.message
                    .orEmpty()
                    .substringBefore('\n')}",
                fix = MANIFEST_FIX,
            )
        }

    private fun isExtension(element: JsonElement): Boolean =
        element is JsonObject &&
            text(element["category"]) in CATEGORIES &&
            !text(element["implementation"]).isNullOrEmpty() &&
            !text(element["id"]).isNullOrEmpty()

    /** The value of a JSON string, null for everything else. */
    fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
}
