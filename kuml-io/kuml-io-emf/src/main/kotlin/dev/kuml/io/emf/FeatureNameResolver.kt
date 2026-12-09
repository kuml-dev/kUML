package dev.kuml.io.emf

import org.eclipse.uml2.uml.Classifier
import org.eclipse.uml2.uml.Operation
import org.eclipse.uml2.uml.ParameterDirectionKind
import org.eclipse.uml2.uml.Property

/**
 * UML-0066: resolves the free-text feature names of kUML (`redefinedProperty`, `redefinedOperations`,
 * `subsettedProperties`) to EMF features.
 *
 * kUML keeps these as names, not as ids. The lookup is a documented heuristic: a name is cut to its last
 * segment (`B::o` and `B.o` both mean `o`) and searched in the generalization hierarchy of the owner.
 */
internal object FeatureNameResolver {
    /** The last segment of a qualified name; `B::o` and `B.o` give `o`. */
    fun simpleName(text: String): String = text.substringAfterLast("::").substringAfterLast('.').trim()

    /** Attributes of the ancestors of [owner] called [name], nearest generalization first. */
    fun inheritedProperties(
        owner: Classifier,
        name: String,
    ): List<Property> =
        owner
            .allParents()
            .filter { it !== owner }
            .flatMap { parent -> parent.attributes.filter { it.name == name } }
            .distinct()

    /** Operations of the ancestors of [owner] called [name]. */
    fun inheritedOperations(
        owner: Classifier,
        name: String,
    ): List<Operation> =
        owner
            .allParents()
            .filter { it !== owner }
            .flatMap { parent -> parent.features.filterIsInstance<Operation>().filter { it.name == name } }
            .distinct()

    /** Picks the overload whose in-parameter count is [paramCount]; falls back to the first candidate. */
    fun pickOverload(
        candidates: List<Operation>,
        paramCount: Int,
    ): Operation? =
        candidates.firstOrNull { op ->
            op.ownedParameters.count { it.direction != ParameterDirectionKind.RETURN_LITERAL } == paramCount
        } ?: candidates.firstOrNull()
}
