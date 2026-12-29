package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.profile.KumlProfile
import dev.kuml.profile.KumlStereotype
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.ProfileRegistry
import dev.kuml.profile.toTagValue
import dev.kuml.uml.dsl.profile.StereotypeResolution
import dev.kuml.uml.dsl.profile.StereotypeValidator

// ── applyProfile ─────────────────────────────────────────────────────────────

/**
 * Applies a [KumlProfile] to this container scope.
 *
 * Call this at diagram or model root level before using [stereotype] on any element.
 *
 * ```kotlin
 * diagram("Domain", DiagramType.CLASS) {
 *     applyProfile(javaEeProfile)
 *
 *     classOf("User") {
 *         stereotype("Entity") { "tableName" to "users" }
 *     }
 * }
 * ```
 *
 * The profile is also known to [ProfileRegistry] until the next script starts, so `kuml validate
 * --check-stereotypes` can check its stereotypes and a later `applyProfile(namespace = ...)` in the same
 * script finds it.
 */
public fun UmlContainerScope.applyProfile(profile: KumlProfile) {
    ProfileRegistry.registerForScript(profile = profile)
    addAppliedProfile(profile)
}

/**
 * Looks up a profile by [namespace] in [ProfileRegistry] and applies it.
 *
 * @throws IllegalStateException if no profile with the given namespace is registered.
 */
public fun UmlContainerScope.applyProfile(namespace: String) {
    val profile =
        ProfileRegistry.get(namespace)
            ?: error(
                // The hint precedes the list: script errors are cut after 300 characters.
                "applyProfile('$namespace') failed: no profile registered with this namespace. " +
                    "Pass the profile object instead: applyProfile(profile = ...) (see `kuml profile list`; " +
                    "sandboxed MCP runs do not look up installed profiles). " +
                    "Registered: ${ProfileRegistry.all().map { it.namespace }}",
            )
    addAppliedProfile(profile)
}

// ── stereotype ────────────────────────────────────────────────────────────────

/**
 * Applies a stereotype to the element under construction.
 *
 * The [name] can be unqualified (`"Entity"`) or qualified (`"javaee:Entity"`).
 * Qualified form is required when two applied profiles define stereotypes with the
 * same name (ambiguity resolution, D1).
 *
 * ```kotlin
 * classOf("User") {
 *     stereotype("Entity") {
 *         "tableName" to "users"
 *         "schema"    to "auth"
 *     }
 * }
 * ```
 */
public fun UmlElementScope.stereotype(
    name: String,
    block: StereotypeApplicationBuilder.() -> Unit = {},
) {
    val resolved =
        StereotypeResolution.resolve(
            rawName = name,
            appliedProfiles = container.appliedProfiles(),
            elementMetaclass = metaclass,
        )
    val builder = StereotypeApplicationBuilder(profileNamespace = resolved.profile.namespace, stereotype = resolved.stereotype)
    builder.block()
    val app = builder.build()
    StereotypeValidator.validateBuildTime(
        stereotype = resolved.stereotype,
        application = app,
        elementMetaclass = metaclass,
    )
    addStereotype(app)
}

/**
 * Convenience for applying multiple stereotypes without configuration blocks.
 *
 * ```kotlin
 * classOf("Order") {
 *     applyStereotypes("Entity", "OrderLogic")
 * }
 * ```
 */
public fun UmlElementScope.applyStereotypes(vararg names: String) {
    names.forEach { stereotype(name = it) }
}

// ── StereotypeApplicationBuilder ──────────────────────────────────────────────

/**
 * Builder for the tagged-value block inside a [stereotype] call.
 *
 * ```kotlin
 * stereotype("Entity") {
 *     "tableName" to "users"
 *     "schema"    to "auth"
 *     "cacheable" to true
 * }
 * ```
 */
@KumlDsl
public class StereotypeApplicationBuilder internal constructor(
    public val profileNamespace: String,
    public val stereotype: KumlStereotype,
) {
    private val rawTags = mutableMapOf<String, Any?>()

    /** Infix form for tag assignments: `"tableName" to "users"`. */
    public infix fun String.to(value: Any?) {
        rawTags[this] = value
    }

    internal fun build(): KumlStereotypeApplication =
        KumlStereotypeApplication(
            profileNamespace = profileNamespace,
            stereotypeName = stereotype.name,
            tags = rawTags.mapValues { (_, v) -> v.toTagValue() },
        )
}
