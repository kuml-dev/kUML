package dev.kuml.profile

import kotlin.concurrent.Volatile

/**
 * In-process registry for [KumlProfile] instances.
 *
 * Profiles are keyed by their [KumlProfile.namespace].
 * The registry is populated either by explicit [register] calls (for tests and
 * programmatic use) or by [loadFromClasspath] (for production use via
 * [java.util.ServiceLoader]).
 *
 * A second, short-lived set holds the profiles the script being evaluated has applied
 * ([registerForScript]). It takes precedence over the installed profiles and is forgotten by
 * [resetForScript].
 *
 * Both maps are copy-on-write, so reading is safe while another thread writes. Known limit: the
 * registry is global, so scripts evaluated in parallel in one process share (and reset) the script
 * profiles, and two simultaneous registrations can lose one of them.
 */
public object ProfileRegistry {
    @Volatile
    private var byNamespace: Map<String, KumlProfile> = emptyMap()

    @Volatile
    private var scriptProfiles: Map<String, KumlProfile> = emptyMap()

    /**
     * Register a profile explicitly.
     *
     * Does NOT run closure validation — call [validateClosure] explicitly when
     * all required profiles have been registered.
     */
    public fun register(profile: KumlProfile) {
        byNamespace = byNamespace + (profile.namespace to profile)
    }

    /** Registers a profile for the script being evaluated; takes precedence over an installed profile of the same namespace. */
    public fun registerForScript(profile: KumlProfile) {
        scriptProfiles = scriptProfiles + (profile.namespace to profile)
    }

    /**
     * Starts a new script: forgets the profiles of the previous one; with [loadInstalled] also loads the installed
     * profiles. A broken installed profile does not fail the call; it still shows up in [loadFromClasspath] and
     * `kuml profile list`.
     */
    public fun resetForScript(loadInstalled: Boolean) {
        scriptProfiles = emptyMap()
        if (!loadInstalled) return
        try {
            loadFromClasspath()
        } catch (_: Throwable) {
            // A defective third-party profile must not abort every script evaluation.
        }
    }

    /** Look up a profile by its namespace. Returns `null` if not found. */
    public fun get(namespace: String): KumlProfile? = scriptProfiles[namespace] ?: byNamespace[namespace]

    /** All currently registered profiles. */
    public fun all(): List<KumlProfile> = (byNamespace + scriptProfiles).values.toList()

    /** Clear all registered profiles (useful in tests). */
    public fun clear() {
        byNamespace = emptyMap()
        scriptProfiles = emptyMap()
    }

    /**
     * Discover and register all profiles provided via [java.util.ServiceLoader].
     *
     * Runs [validateClosure] after loading to enforce D4.
     */
    public fun loadFromClasspath() {
        discoverProfileProviders().forEach { register(it.profile) }
        validateClosure()
    }

    /**
     * Validate that all `specializes` references in registered profiles can be
     * resolved within the transitive `extends`-closure (D4).
     *
     * @throws IllegalArgumentException if a dangling `specializes` reference is found.
     */
    public fun validateClosure() {
        for (profile in byNamespace.values) {
            val closure = transitiveClosure(profile)
            for (stereotype in profile.stereotypes) {
                val parent = stereotype.specializes ?: continue
                val found =
                    closure.any { p ->
                        p.stereotypes.any { it.name == parent }
                    }
                require(found) {
                    "Profile '${profile.namespace}' stereotype '${stereotype.name}' " +
                        "specializes '$parent', but '$parent' is not found in the " +
                        "extends-closure of this profile. " +
                        "Closure: ${closure.map { it.namespace }}"
                }
            }
        }
    }

    private fun transitiveClosure(profile: KumlProfile): List<KumlProfile> {
        val visited = mutableSetOf<String>()
        val result = mutableListOf<KumlProfile>()

        fun visit(p: KumlProfile) {
            if (p.namespace in visited) return
            visited += p.namespace
            result += p
            for (ns in p.extendsProfiles) {
                byNamespace[ns]?.let { visit(it) }
            }
        }

        visit(profile)
        return result
    }
}
