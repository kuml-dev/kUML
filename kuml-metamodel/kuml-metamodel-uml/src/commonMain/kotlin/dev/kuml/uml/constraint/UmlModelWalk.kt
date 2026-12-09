package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateable

/**
 * One way to walk a UML model for the checks. Every check receives the ROOT elements of a diagram and flattens them
 * here, so a package member or a nested component cannot be forgotten (wave 23 review). Iterative, so a deeply
 * nested model cannot overflow the stack. Pass roots, not an already flattened list, or findings are counted twice.
 */
internal object UmlModelWalk {
    /** [roots] and everything nested in packages and components, in declaration order. */
    fun flatten(roots: List<KumlElement>): List<KumlElement> {
        val out = mutableListOf<KumlElement>()
        val pending = ArrayDeque<KumlElement>()
        roots.asReversed().forEach { pending.addFirst(it) }
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            out += element
            val children: List<KumlElement> =
                when (element) {
                    is UmlPackage -> element.members
                    is UmlComponent -> element.nestedComponents
                    is UmlNode -> element.children + element.artifacts
                    is UmlInstanceSpecification -> element.deployedInstances
                    else -> emptyList()
                }
            children.asReversed().forEach { pending.addFirst(it) }
        }
        return out
    }

    fun classifiersOf(roots: List<KumlElement>): List<UmlClassifier> = flatten(roots).filterIsInstance<UmlClassifier>()

    /** The attributes a classifier owns; an enumeration, actor and use case own none. */
    fun attributesOf(classifier: UmlClassifier): List<UmlProperty> =
        when (classifier) {
            is UmlClass -> classifier.attributes
            is UmlInterface -> classifier.attributes
            is UmlDataType -> classifier.attributes
            is UmlComponent -> classifier.attributes
            is UmlAssociationClass -> classifier.attributes
            else -> emptyList()
        }

    /** The classifiers a class, interface or data type redefines (UML-0044). */
    fun redefinedClassifierIdsOf(classifier: UmlClassifier): List<String> =
        when (classifier) {
            is UmlClass -> classifier.redefinedClassifierIds
            is UmlInterface -> classifier.redefinedClassifierIds
            is UmlDataType -> classifier.redefinedClassifierIds
            else -> emptyList()
        }

    /** The operations a classifier owns; an enumeration, actor and use case own none. */
    fun operationsOf(classifier: UmlClassifier): List<UmlOperation> =
        when (classifier) {
            is UmlClass -> classifier.operations
            is UmlInterface -> classifier.operations
            is UmlDataType -> classifier.operations
            is UmlComponent -> classifier.operations
            is UmlAssociationClass -> classifier.operations
            else -> emptyList()
        }

    /** Every classifier with its operations, in declaration order. */
    fun operationsOf(roots: List<KumlElement>): List<Pair<UmlClassifier, UmlOperation>> =
        classifiersOf(roots).flatMap { owner -> operationsOf(owner).map { owner to it } }

    /** Every element that can own template parameters: the classifiers and all their operations. */
    fun templateablesOf(roots: List<KumlElement>): List<UmlTemplateable> =
        classifiersOf(roots).flatMap { owner ->
            listOfNotNull(owner as? UmlTemplateable) + operationsOf(owner)
        }

    /** Every classifier that can own collaboration uses (UML-0045), in declaration order. */
    fun collaborationUseOwnersOf(roots: List<KumlElement>): List<UmlCollaborationUseOwner> =
        flatten(roots).filterIsInstance<UmlCollaborationUseOwner>()
}
