package dev.kuml.codegen.kotlin

import dev.kuml.codegen.api.SafeOutput
import dev.kuml.codegen.api.UnsafeGeneratedNameException
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.isUntyped
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger {}

/** A generatable classifier together with its effective package (option prefix plus enclosing [UmlPackage]s). */
internal class Placed(
    val element: UmlNamedElement,
    val pkg: List<String>,
    /** Number of enclosing [UmlPackage]s of the model (the `package` option prefix is not counted). */
    val modelDepth: Int,
) {
    val id: String get() = element.id
    val name: String get() = element.name
    val isInterface: Boolean get() = element is UmlInterface
    val isEnum: Boolean get() = element is UmlEnumeration
    val isClassLike: Boolean get() = element is UmlClass || element is UmlDataType
    val packageName: String? get() = pkg.takeIf { it.isNotEmpty() }?.joinToString(".")
    val qualifiedName: String get() = packageName?.let { "$it.$name" } ?: name

    /** The operations declared by the classifier (empty for enumerations). */
    val operations: List<UmlOperation>
        get() =
            when (element) {
                is UmlClass -> element.operations
                is UmlDataType -> element.operations
                is UmlInterface -> element.operations
                else -> emptyList()
            }
}

/**
 * Index over all classifiers of a diagram, including those nested in packages: where they live, which generalizations
 * and realizations connect them, and which types a file has to import. Built iteratively, bounded and cycle-safe,
 * because the model is untrusted input.
 */
internal class ModelIndex private constructor(
    val placed: List<Placed>,
    private val byId: Map<String, Placed>,
    private val byName: Map<String, List<Placed>>,
    private val generals: Map<String, List<Placed>>,
    private val realized: Map<String, List<Placed>>,
) {
    fun get(id: String): Placed? = byId[id]

    /** The first class-like parent of [p] (Java and Kotlin have single class inheritance). */
    fun superClass(p: Placed): Placed? = if (p.isClassLike) generals[p.id].orEmpty().firstOrNull { it.isClassLike } else null

    /** Class-like parents beyond the first one; they cannot be expressed in the target language. */
    fun ignoredSuperClasses(p: Placed): List<Placed> =
        if (p.isClassLike) generals[p.id].orEmpty().filter { it.isClassLike }.drop(1) else emptyList()

    /**
     * The interfaces [p] implements (a class: generalizations and realizations that point to an interface) or extends
     * (an interface: generalizations to interfaces), in declaration order and without duplicates.
     */
    fun interfaces(p: Placed): List<Placed> {
        if (p.isEnum) return emptyList()
        val out = LinkedHashSet<Placed>()
        generals[p.id].orEmpty().filterTo(out) { it.isInterface }
        if (p.isClassLike) out += realized[p.id].orEmpty()
        return out.toList()
    }

    /** The class chain above [p], nearest first. Cycle-free by construction. */
    fun superClassChain(p: Placed): List<Placed> {
        val chain = mutableListOf<Placed>()
        var cur = superClass(p)
        while (cur != null && chain.size < MAX_DEPTH && cur !in chain) {
            chain += cur
            cur = superClass(cur)
        }
        return chain
    }

    /** All interface operations [p] has to provide: its own interfaces and those of its superclasses, transitively. */
    fun inheritedInterfaceOperations(p: Placed): List<UmlOperation> {
        val seen = mutableSetOf<String>()
        val ops = mutableListOf<UmlOperation>()
        val pending = ArrayDeque<Placed>()
        for (owner in listOf(p) + superClassChain(p)) pending += interfaces(owner)
        while (pending.isNotEmpty()) {
            val iface = pending.removeFirst()
            if (!seen.add(iface.id)) continue
            ops += iface.operations
            pending += interfaces(iface)
        }
        return ops
    }

    /** Resolves a type reference to a classifier of the diagram, or `null` (built-in type, unknown, or ambiguous). */
    fun resolve(type: UmlTypeRef): Placed? {
        if (type.isUntyped) return null
        type.referencedId?.let { id -> byId[id]?.let { return it } }
        val candidates = byName[type.name] ?: return null
        if (candidates.size == 1) return candidates.single()
        logger.warn { "Type name '${type.name.take(MAX_LOGGED)}' is ambiguous (${candidates.size} packages); no import generated." }
        return null
    }

    companion object {
        const val MAX_DEPTH = 64
        private const val MAX_LOGGED = 64

        fun build(
            roots: List<KumlElement>,
            rootPackage: String?,
        ): ModelIndex {
            val prefix = rootPackage?.split('.').orEmpty()
            val placed = collect(roots = roots, prefix = prefix)
            val byId = linkedMapOf<String, Placed>()
            val seenKeys = mutableSetOf<String>()
            for (p in placed) {
                if (!seenKeys.add("${p.packageName.orEmpty()}#${p.name}")) {
                    throw UnsafeGeneratedNameException(
                        "Duplicate type '${p.name.take(MAX_LOGGED)}' in package '${p.packageName.orEmpty()}'",
                    )
                }
                byId.putIfAbsent(p.id, p)
            }
            val byName = placed.groupBy { it.name }
            val generals = linkedMapOf<String, MutableList<Placed>>()
            for (g in roots.filterIsInstance<UmlGeneralization>()) {
                val specific = byId[g.specificId] ?: continue
                val general = byId[g.generalId] ?: continue
                if (specific.id == general.id || reaches(generals = generals, from = general.id, to = specific.id)) {
                    logger.warn { "Generalization '${g.id.take(MAX_LOGGED)}' closes an inheritance cycle and is ignored." }
                    continue
                }
                val list = generals.getOrPut(specific.id) { mutableListOf() }
                if (general !in list) list += general
            }
            val realized = linkedMapOf<String, MutableList<Placed>>()
            for (r in roots.filterIsInstance<UmlInterfaceRealization>()) {
                val impl = byId[r.implementingId] ?: continue
                val iface = byId[r.interfaceId]?.takeIf { it.isInterface } ?: continue
                val list = realized.getOrPut(impl.id) { mutableListOf() }
                if (iface !in list) list += iface
            }
            return ModelIndex(placed = placed, byId = byId, byName = byName, generals = generals, realized = realized)
        }

        private fun reaches(
            generals: Map<String, List<Placed>>,
            from: String,
            to: String,
        ): Boolean {
            val seen = mutableSetOf<String>()
            val stack = ArrayDeque<String>()
            stack += from
            while (stack.isNotEmpty()) {
                val cur = stack.removeLast()
                if (cur == to) return true
                if (!seen.add(cur)) continue
                generals[cur].orEmpty().forEach { stack += it.id }
            }
            return false
        }

        private fun collect(
            roots: List<KumlElement>,
            prefix: List<String>,
        ): List<Placed> {
            val out = mutableListOf<Placed>()
            val visitedPackages = mutableSetOf<String>()
            val stack = ArrayDeque<Triple<KumlElement, List<String>, Int>>()
            for (e in roots.asReversed()) stack.addLast(Triple(e, prefix, 0))
            while (stack.isNotEmpty()) {
                val (element, pkg, depth) = stack.removeLast()
                when (element) {
                    is UmlClass, is UmlDataType, is UmlInterface, is UmlEnumeration ->
                        out +=
                            Placed(element = element as UmlNamedElement, pkg = pkg, modelDepth = depth)
                    is UmlPackage -> {
                        if (!visitedPackages.add(element.id)) continue
                        if (depth >= MAX_DEPTH) {
                            throw UnsafeGeneratedNameException("Packages are nested deeper than $MAX_DEPTH levels")
                        }
                        val segment = SafeOutput.requireIdentifier(name = element.name, what = "package name")
                        val inner = pkg + segment
                        for (m in element.members.asReversed()) stack.addLast(Triple(m, inner, depth + 1))
                    }
                    else -> Unit
                }
            }
            return out
        }
    }
}
