package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/** A formal template parameter a classifier inherits, with the classifier that declares it. */
public data class UmlInheritedTemplateParameter(
    val parameter: UmlTemplateParameter,
    val declaredById: String,
)

/**
 * The template parameters a classifier inherits through its generalizations (UML-0041, UML 2.5.1 9.3.3.2:
 * `RedefinableTemplateSignature.extendedSignature` and the derived `inheritedParameter`).
 *
 * @property inherited Parameters inherited and not redefined, without duplicates. Parents in generalization order; for each
 *   parent first what it inherits itself, then its own parameters.
 * @property redefined Names of own parameters that redefine an inherited parameter of the same name.
 * @property conflicts Names inherited from two or more different classifiers and not redefined by an own parameter.
 * @property cyclic `true` if a generalization cycle (or a chain deeper than [UmlTemplateInheritance.MAX_DEPTH]) is reachable;
 *   the result then leaves out what the cycle would contribute.
 */
public data class UmlInheritedParameters(
    val inherited: List<UmlInheritedTemplateParameter>,
    val redefined: Set<String>,
    val conflicts: List<String>,
    val cyclic: Boolean,
) {
    public companion object {
        public val EMPTY: UmlInheritedParameters =
            UmlInheritedParameters(inherited = emptyList(), redefined = emptySet(), conflicts = emptyList(), cyclic = false)
    }
}

/**
 * Derives inherited template parameters from the [UmlGeneralization]s of a model. Nothing is stored: the parameters
 * follow the generalization, so the two cannot contradict each other and the JSON format is unchanged.
 *
 * Takes the FLATTENED element list (packages already expanded) including relationships. Iterative and memoized, so deep
 * chains do not overflow the stack and cycles terminate. A parent that is not a template passes on what its own parents
 * inherit.
 */
public class UmlTemplateInheritance(
    elements: List<KumlElement>,
) {
    private val byId = HashMap<String, KumlElement>()
    private val parentsOf = HashMap<String, MutableList<String>>()
    private val results = HashMap<String, UmlInheritedParameters>()

    init {
        for (element in elements) {
            if (element is UmlGeneralization) {
                val parents = parentsOf.getOrPut(element.specificId) { mutableListOf() }
                if (element.generalId !in parents) parents += element.generalId
            } else {
                if (element.id !in byId) byId[element.id] = element
            }
        }
    }

    /** What [classifierId] inherits; empty for an unknown ID or an element that cannot be a template. */
    public fun of(classifierId: String): UmlInheritedParameters {
        if (byId[classifierId] !is UmlTemplateable) return UmlInheritedParameters.EMPTY
        return compute(classifierId)
    }

    private class Frame(
        val id: String,
        val parents: List<String>,
    ) {
        var next = 0
        var cyclic = false
    }

    private fun compute(rootId: String): UmlInheritedParameters {
        results[rootId]?.let { return it }
        val stack = ArrayDeque<Frame>()
        val onStack = HashSet<String>()
        stack.addLast(Frame(id = rootId, parents = parentsOf[rootId].orEmpty()))
        onStack += rootId
        while (stack.isNotEmpty()) {
            val frame = stack.last()
            if (frame.next < frame.parents.size) {
                val parent = frame.parents[frame.next++]
                val done = results[parent]
                when {
                    done != null -> frame.cyclic = frame.cyclic || done.cyclic
                    parent in onStack || stack.size >= MAX_DEPTH -> frame.cyclic = true
                    parent in byId -> {
                        stack.addLast(Frame(id = parent, parents = parentsOf[parent].orEmpty()))
                        onStack += parent
                    }
                }
            } else {
                stack.removeLast()
                onStack -= frame.id
                val result = build(frame)
                results[frame.id] = result
                if (result.cyclic) stack.lastOrNull()?.cyclic = true
            }
        }
        return results.getValue(rootId)
    }

    private fun build(frame: Frame): UmlInheritedParameters {
        val own = (byId[frame.id] as? UmlTemplateable)?.templateParameters.orEmpty()
        val ownNames = own.mapTo(HashSet()) { it.name }
        val collected = LinkedHashMap<Pair<String, String>, UmlInheritedTemplateParameter>()
        for (parentId in frame.parents) {
            val parentResult = results[parentId] ?: continue
            parentResult.inherited.forEach { collected.getOrPut(it.parameter.name to it.declaredById) { it } }
            (byId[parentId] as? UmlTemplateable)?.templateParameters?.forEach {
                collected.getOrPut(it.name to parentId) { UmlInheritedTemplateParameter(parameter = it, declaredById = parentId) }
            }
        }
        val redefined = collected.values.mapNotNullTo(LinkedHashSet()) { it.parameter.name.takeIf { name -> name in ownNames } }
        val inherited = collected.values.filter { it.parameter.name !in ownNames }
        val conflicts =
            inherited
                .groupBy { it.parameter.name }
                .filterValues { group -> group.map { it.declaredById }.distinct().size > 1 }
                .keys
                .toList()
        return UmlInheritedParameters(inherited = inherited, redefined = redefined, conflicts = conflicts, cyclic = frame.cyclic)
    }

    public companion object {
        /** Longest generalization chain followed; a longer one is reported as [UmlInheritedParameters.cyclic]. */
        public const val MAX_DEPTH: Int = 1000
    }
}

/** What [classifierId] inherits through its generalizations; [elements] is the flattened element list incl. relationships. */
public fun inheritedTemplateParameters(
    classifierId: String,
    elements: List<KumlElement>,
): UmlInheritedParameters = UmlTemplateInheritance(elements).of(classifierId)

/** Own and inherited template parameters of this element, inherited ones first. */
public fun UmlTemplateable.allTemplateParameters(elements: List<KumlElement>): List<UmlTemplateParameter> =
    inheritedTemplateParameters(classifierId = id, elements = elements).inherited.map { it.parameter } + templateParameters
