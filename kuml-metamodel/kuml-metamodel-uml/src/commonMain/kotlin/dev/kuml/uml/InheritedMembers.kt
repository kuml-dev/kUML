package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/** An attribute a classifier inherits, with the classifier that declares it. */
public data class UmlInheritedProperty(
    val property: UmlProperty,
    val declaredById: String,
)

/** An operation a classifier inherits, with the classifier that declares it. */
public data class UmlInheritedOperation(
    val operation: UmlOperation,
    val declaredById: String,
)

/** The line of an inherited member in a class box: [line] with a leading `^` and no space (UML-0016). */
public fun inheritedLine(line: String): String = "^$line"

/**
 * Derives the attributes and operations a classifier inherits through its [UmlGeneralization]s (UML-0016, UML 2.5.1
 * 9.2.3 and 11.4: `Classifier.inheritedMember`). Nothing is stored: the members follow the generalization, so the two
 * cannot contradict each other and the JSON format is unchanged.
 *
 * Takes the FLATTENED element list (packages already expanded) including relationships. Iterative and memoized, so deep
 * chains do not overflow the stack, cycles are cut and a missing parent is ignored; it never throws.
 *
 * Rules:
 * - `private` members are not inherited; all other visibilities are (also static ones). Enumeration literals are not.
 * - Parents are taken in generalization order; per parent first its own members, then what it inherits itself. The first
 *   occurrence wins, both by element ID (diamond) and by key (attribute: name; operation: name and parameter type names).
 * - A member hides an inherited one with the same key, and an own member hides what it redefines (by name or by ID).
 *   Hiding is transitive: a parent passes on only what its own members have not hidden.
 * - Applies to classes, association classes, interfaces and data types.
 */
public class UmlInheritedMembers(
    elements: List<KumlElement>,
) {
    private val byId = HashMap<String, KumlElement>()
    private val parentsOf = HashMap<String, MutableList<String>>()
    private val results = HashMap<String, Inherited>()

    private class Inherited(
        val attributes: List<UmlInheritedProperty>,
        val operations: List<UmlInheritedOperation>,
    )

    init {
        for (element in elements) {
            if (element is UmlGeneralization) {
                val parents = parentsOf.getOrPut(element.specificId) { mutableListOf() }
                if (element.generalId !in parents) parents += element.generalId
            } else if (element.id !in byId) {
                byId[element.id] = element
            }
        }
    }

    /** The attributes [classifierId] inherits; empty for an unknown ID or an element without attributes. */
    public fun attributesOf(classifierId: String): List<UmlInheritedProperty> = of(classifierId).attributes

    /** The operations [classifierId] inherits; empty for an unknown ID or an element without operations. */
    public fun operationsOf(classifierId: String): List<UmlInheritedOperation> = of(classifierId).operations

    private fun of(classifierId: String): Inherited {
        val element = byId[classifierId] ?: return NONE
        if (ownAttributes(element) == null) return NONE
        return compute(classifierId)
    }

    private class Frame(
        val id: String,
        val parents: List<String>,
    ) {
        var next = 0
    }

    private fun compute(rootId: String): Inherited {
        results[rootId]?.let { return it }
        val stack = ArrayDeque<Frame>()
        val onStack = HashSet<String>()
        stack.addLast(Frame(id = rootId, parents = parentsOf[rootId].orEmpty()))
        onStack += rootId
        while (stack.isNotEmpty()) {
            val frame = stack.last()
            if (frame.next < frame.parents.size) {
                val parent = frame.parents[frame.next++]
                val known = byId[parent]
                val descend =
                    parent !in results &&
                        parent !in onStack &&
                        stack.size < MAX_DEPTH &&
                        known != null &&
                        ownAttributes(known) != null
                if (descend) {
                    stack.addLast(Frame(id = parent, parents = parentsOf[parent].orEmpty()))
                    onStack += parent
                }
            } else {
                stack.removeLast()
                onStack -= frame.id
                results[frame.id] = build(frame)
            }
        }
        return results.getValue(rootId)
    }

    private fun build(frame: Frame): Inherited {
        val self = byId.getValue(frame.id)
        val ownAttrs = ownAttributes(self).orEmpty()
        val ownOps = ownOperations(self).orEmpty()
        val attrs = LinkedHashMap<String, UmlInheritedProperty>()
        val ops = LinkedHashMap<String, UmlInheritedOperation>()
        val seenIds = HashSet<String>()
        for (parentId in frame.parents) {
            val parent = byId[parentId] ?: continue
            val parentResult = results[parentId] ?: continue
            ownAttributes(parent).orEmpty().filter { it.visibility != Visibility.PRIVATE }.forEach {
                if (seenIds.add(
                        it.id,
                    )
                ) {
                    attrs.putIfMissing(key = it.name, value = UmlInheritedProperty(property = it, declaredById = parentId))
                }
            }
            parentResult.attributes.forEach {
                if (seenIds.add(it.property.id)) attrs.putIfMissing(key = it.property.name, value = it)
            }
            ownOperations(parent).orEmpty().filter { it.visibility != Visibility.PRIVATE }.forEach {
                if (seenIds.add(
                        it.id,
                    )
                ) {
                    ops.putIfMissing(key = signatureKey(it), value = UmlInheritedOperation(operation = it, declaredById = parentId))
                }
            }
            parentResult.operations.forEach {
                if (seenIds.add(it.operation.id)) ops.putIfMissing(key = signatureKey(it.operation), value = it)
            }
        }
        val hiddenAttrNames = ownAttrs.mapTo(HashSet()) { it.name } + ownAttrs.mapNotNull { it.redefinedProperty }
        val hiddenAttrIds = ownAttrs.mapNotNullTo(HashSet()) { it.redefinedPropertyId }
        val hiddenOpKeys = ownOps.mapTo(HashSet()) { signatureKey(it) }
        val hiddenOpNames = ownOps.flatMapTo(HashSet()) { it.redefinedOperations }
        val hiddenOpIds = ownOps.flatMapTo(HashSet()) { it.redefinedOperationIds }
        return Inherited(
            attributes = attrs.values.filter { it.property.name !in hiddenAttrNames && it.property.id !in hiddenAttrIds },
            operations =
                ops.values.filter {
                    signatureKey(it.operation) !in hiddenOpKeys &&
                        it.operation.name !in hiddenOpNames &&
                        it.operation.id !in hiddenOpIds
                },
        )
    }

    /** Keeps the first value per key; `putIfAbsent` is not available in common code. */
    private fun <V> MutableMap<String, V>.putIfMissing(
        key: String,
        value: V,
    ) {
        if (key !in this) this[key] = value
    }

    private fun signatureKey(operation: UmlOperation): String =
        operation.name +
            operation.parameters
                .filter { it.direction != ParameterDirection.RETURN }
                .joinToString(separator = ",", prefix = "(", postfix = ")") { it.type.name }

    private fun ownAttributes(element: KumlElement): List<UmlProperty>? =
        when (element) {
            is UmlClass -> element.attributes
            is UmlAssociationClass -> element.attributes
            is UmlInterface -> element.attributes
            is UmlDataType -> element.attributes
            else -> null
        }

    private fun ownOperations(element: KumlElement): List<UmlOperation>? =
        when (element) {
            is UmlClass -> element.operations
            is UmlAssociationClass -> element.operations
            is UmlInterface -> element.operations
            is UmlDataType -> element.operations
            else -> null
        }

    public companion object {
        /** Longest generalization chain followed; a longer one is cut. */
        public const val MAX_DEPTH: Int = 1000

        /**
         * The resolver for the ROOT elements of a diagram: packages are expanded first, so classifiers and generalizations
         * declared in a package are found. Every renderer and the size estimator build their resolver through this one
         * function, so the measured box and the drawn box cannot disagree.
         */
        public fun forRoots(roots: List<KumlElement>): UmlInheritedMembers {
            val flat = mutableListOf<KumlElement>()
            val pending = ArrayDeque<KumlElement>()
            roots.asReversed().forEach { pending.addFirst(it) }
            while (pending.isNotEmpty()) {
                val element = pending.removeFirst()
                flat += element
                if (element is UmlPackage) element.members.asReversed().forEach { pending.addFirst(it) }
            }
            return UmlInheritedMembers(flat)
        }

        /** Resolver without elements: inherits nothing. */
        public val EMPTY: UmlInheritedMembers = UmlInheritedMembers(emptyList())

        private val NONE = Inherited(attributes = emptyList(), operations = emptyList())
    }
}
