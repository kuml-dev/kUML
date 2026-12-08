package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface

/**
 * Checks added by UML conformance wave 23. Codes: `KUML-UML-E008` and `E009` (associations), `W009` (n-ary
 * association not drawn). Messages name IDs only.
 */
object Wave23Checks {
    const val ASSOCIATION_TOO_FEW_ENDS: String = "KUML-UML-E008"
    const val ASSOCIATION_NARY_OWNED_END: String = "KUML-UML-E009"
    const val ASSOCIATION_NARY_NOT_DRAWN: String = "KUML-UML-W009"

    const val TEMPLATE_CONSTRAINT_UNRESOLVED: String = "KUML-UML-E010"
    const val REDEFINITION_UNRESOLVED: String = "KUML-UML-E011"
    const val REDEFINITION_SELF: String = "KUML-UML-E012"
    const val REDEFINITION_NOT_INHERITED: String = "KUML-UML-W010"

    fun check(elements: List<KumlElement>): List<UmlReferenceFinding> =
        associationFindings(elements) + templateConstraintFindings(elements) + redefinitionFindings(elements)

    /**
     * UML-0044: a redefinition names an existing element (E011), a classifier does not redefine itself (E012), and
     * a redefined property or operation belongs to a classifier the redefining one inherits from (W010).
     */
    fun redefinitionFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val owners = all.filter { it is UmlClass || it is UmlInterface }
        val classifierIds = all.filterIsInstance<UmlClassifier>().mapTo(mutableSetOf()) { it.id }
        val parents = all.filterIsInstance<UmlGeneralization>().groupBy({ it.specificId }, { it.generalId })

        fun ancestors(id: String): Set<String> {
            val seen = linkedSetOf<String>()
            val queue = ArrayDeque(parents[id].orEmpty())
            while (queue.isNotEmpty()) {
                val next = queue.removeFirst()
                if (seen.add(next)) queue += parents[next].orEmpty()
            }
            return seen
        }
        val propertyOwner = mutableMapOf<String, String>()
        val operationOwner = mutableMapOf<String, String>()
        for (owner in owners) {
            val id = (owner as UmlClassifier).id
            val attributes = (owner as? UmlClass)?.attributes ?: (owner as UmlInterface).attributes
            val operations = (owner as? UmlClass)?.operations ?: (owner as UmlInterface).operations
            attributes.forEach { propertyOwner[it.id] = id }
            operations.forEach { operationOwner[it.id] = id }
        }
        val out = mutableListOf<UmlReferenceFinding>()

        fun unresolved(
            subject: String,
            kind: String,
            target: String,
        ) = UmlReferenceFinding(
            code = REDEFINITION_UNRESOLVED,
            subjectId = subject,
            message = "'$subject' redefines '$target', which is no $kind of the model.",
            isError = true,
        )

        fun notInherited(
            subject: String,
            target: String,
        ) = UmlReferenceFinding(
            code = REDEFINITION_NOT_INHERITED,
            subjectId = subject,
            message = "'$subject' redefines '$target', but its owner does not inherit from the owner of '$target'.",
        )
        for (owner in owners) {
            val ownerId = (owner as UmlClassifier).id
            val redefined = (owner as? UmlClass)?.redefinedClassifierIds ?: (owner as UmlInterface).redefinedClassifierIds
            for (target in redefined) {
                when {
                    target == ownerId ->
                        out +=
                            UmlReferenceFinding(
                                code = REDEFINITION_SELF,
                                subjectId = ownerId,
                                message = "Classifier '$ownerId' redefines itself.",
                                isError = true,
                            )
                    target !in classifierIds -> out += unresolved(ownerId, "classifier", target)
                }
            }
            val attributes = (owner as? UmlClass)?.attributes ?: (owner as UmlInterface).attributes
            val operations = (owner as? UmlClass)?.operations ?: (owner as UmlInterface).operations
            for (property in attributes) {
                val target = property.redefinedPropertyId ?: continue
                val targetOwner = propertyOwner[target]
                if (targetOwner == null) {
                    out += unresolved(property.id, "property", target)
                } else if (targetOwner !in ancestors(ownerId)) {
                    out += notInherited(property.id, target)
                }
            }
            for (operation in operations) {
                for (target in operation.redefinedOperationIds) {
                    val targetOwner = operationOwner[target]
                    if (targetOwner == null) {
                        out += unresolved(operation.id, "operation", target)
                    } else if (targetOwner !in ancestors(ownerId)) {
                        out += notInherited(operation.id, target)
                    }
                }
            }
        }
        return out
    }

    /** UML-0042: every constraining classifier of a template parameter must exist and be a classifier (E010). */
    fun templateConstraintFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val classifierIds = UmlModelWalk.classifiersOf(elements).mapTo(mutableSetOf()) { it.id }
        val out = mutableListOf<UmlReferenceFinding>()
        for (classifier in UmlModelWalk.templateablesOf(elements)) {
            for (parameter in classifier.templateParameters) {
                for (id in parameter.constrainingClassifierIds.filter { it !in classifierIds }) {
                    out +=
                        UmlReferenceFinding(
                            code = TEMPLATE_CONSTRAINT_UNRESOLVED,
                            subjectId = classifier.id,
                            message =
                                "Template parameter '${parameter.name}' of '${classifier.id}' is constrained by '$id', " +
                                    "which is no classifier of the model.",
                            isError = true,
                        )
                }
            }
        }
        return out
    }

    /**
     * UML-0053: an association needs at least two ends (E008); an n-ary association cannot own an end by a
     * classifier (E009) and is not drawn by the renderers (W009).
     */
    fun associationFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val out = mutableListOf<UmlReferenceFinding>()
        for (association in UmlModelWalk.flatten(elements).filterIsInstance<UmlAssociation>()) {
            val size = association.ends.size
            if (size < 2) {
                out +=
                    UmlReferenceFinding(
                        code = ASSOCIATION_TOO_FEW_ENDS,
                        subjectId = association.id,
                        message = "Association '${association.id}' has $size end(s); an association needs at least two.",
                        isError = true,
                    )
            } else if (size > 2) {
                if (association.ends.any { it.ownedByClassifier }) {
                    out +=
                        UmlReferenceFinding(
                            code = ASSOCIATION_NARY_OWNED_END,
                            subjectId = association.id,
                            message =
                                "Association '${association.id}' has $size ends; ownedByClassifier is only defined " +
                                    "for a binary association.",
                            isError = true,
                        )
                }
                out +=
                    UmlReferenceFinding(
                        code = ASSOCIATION_NARY_NOT_DRAWN,
                        subjectId = association.id,
                        message = "Association '${association.id}' has $size ends; n-ary associations are not drawn yet.",
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = out, code = ASSOCIATION_NARY_NOT_DRAWN)
    }
}
