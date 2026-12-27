package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd

/**
 * Checks for association-end qualifiers (UML-0051). Codes: `KUML-UML-E015` (qualifier name empty or repeated in one
 * end), `E016` (qualifier type refers to an element that is not part of the model), `E017` (qualifier on an
 * association that is not binary). Messages name IDs only.
 */
public object QualifierChecks {
    public const val NAME_INVALID: String = "KUML-UML-E015"
    public const val TYPE_UNRESOLVED: String = "KUML-UML-E016"
    public const val NOT_BINARY: String = "KUML-UML-E017"

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val owners =
            all.mapNotNull {
                when (it) {
                    is UmlAssociation -> it.id to it.ends
                    is UmlAssociationClass -> it.id to it.ends
                    else -> null
                }
            }
        if (owners.none { (_, ends) -> ends.any { it.qualifiers.isNotEmpty() } }) return emptyList()
        val ids = UmlReferenceChecks.elementIds(elements)
        val name = mutableListOf<UmlReferenceFinding>()
        val type = mutableListOf<UmlReferenceFinding>()
        val binary = mutableListOf<UmlReferenceFinding>()
        for ((ownerId, ends) in owners) {
            if (ends.none { it.qualifiers.isNotEmpty() }) continue
            if (ends.size != 2) {
                binary +=
                    UmlReferenceFinding(
                        code = NOT_BINARY,
                        subjectId = ownerId,
                        message = "Association '$ownerId' has ${ends.size} ends and qualifiers; only binary associations carry qualifiers.",
                        isError = true,
                    )
            }
            ends.forEachIndexed {
                index,
                end,
                ->
                endFindings(ownerId = ownerId, index = index, end = end, ids = ids, name = name, type = type)
            }
        }
        return UmlReferenceChecks.capped(findings = name, code = NAME_INVALID) +
            UmlReferenceChecks.capped(findings = type, code = TYPE_UNRESOLVED) +
            UmlReferenceChecks.capped(findings = binary, code = NOT_BINARY)
    }

    private fun endFindings(
        ownerId: String,
        index: Int,
        end: UmlAssociationEnd,
        ids: Set<String>,
        name: MutableList<UmlReferenceFinding>,
        type: MutableList<UmlReferenceFinding>,
    ) {
        val seen = mutableSetOf<String>()
        for (qualifier in end.qualifiers) {
            if (qualifier.name.isBlank()) {
                name +=
                    UmlReferenceFinding(
                        code = NAME_INVALID,
                        subjectId = qualifier.id,
                        message = "Association '$ownerId', end $index: a qualifier has an empty name.",
                        isError = true,
                    )
            } else if (!seen.add(qualifier.name)) {
                name +=
                    UmlReferenceFinding(
                        code = NAME_INVALID,
                        subjectId = qualifier.id,
                        message = "Association '$ownerId', end $index: qualifier name '${qualifier.name.take(MAX_NAME)}' is used twice.",
                        isError = true,
                    )
            }
            val ref = qualifier.type.referencedId
            if (ref != null && ref !in ids) {
                type +=
                    UmlReferenceFinding(
                        code = TYPE_UNRESOLVED,
                        subjectId = qualifier.id,
                        message = "Association '$ownerId', end $index: qualifier type refers to unknown element '${ref.take(MAX_NAME)}'.",
                        isError = true,
                    )
            }
        }
    }

    private const val MAX_NAME = 80
}
