package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/**
 * Returns this class with the classifier-owned association ends it owns added to [UmlClass.attributes],
 * for consumers (such as code generators) that only read attributes.
 *
 * An end flagged [UmlAssociationEnd.ownedByClassifier] in a binary association is owned by the classifier
 * at the opposite end. An end without a role is named after its type. An attribute that already has that
 * name wins, so nothing is added twice. Ends whose type is not a class, interface or enumeration found in
 * [elements] (packages included) are skipped.
 */
public fun UmlClass.withOwnedEndAttributes(elements: List<KumlElement>): UmlClass {
    val classifiers = classifiersIn(elements).associateBy { it.id }
    val names = attributes.mapTo(mutableSetOf()) { it.name }
    val added = mutableListOf<UmlProperty>()
    for (association in elements.filterIsInstance<UmlAssociation>()) {
        if (association.ends.size != 2) continue
        association.ends.forEachIndexed { index, end ->
            if (!end.ownedByClassifier || association.ends[1 - index].typeId != id) return@forEachIndexed
            val type = classifiers[end.typeId] ?: return@forEachIndexed
            val name = end.role?.takeIf { it.isNotBlank() } ?: type.name.replaceFirstChar { it.lowercase() }
            if (names.add(name)) {
                added +=
                    UmlProperty(
                        id = "$id.$name",
                        name = name,
                        type = UmlTypeRef(name = type.name),
                        multiplicity = end.multiplicity,
                    )
            }
        }
    }
    return if (added.isEmpty()) this else copy(attributes = attributes + added)
}

private fun classifiersIn(elements: List<KumlElement>): List<UmlClassifier> =
    elements.flatMap { element ->
        when (element) {
            is UmlPackage -> classifiersIn(element.members)
            is UmlClassifier -> listOf(element)
            else -> emptyList()
        }
    }
