package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlStateMachine

/**
 * Checks for parameter sets and methods of operations (UML-0050, UML-0048). Codes: `KUML-UML-E025` (a set names a
 * parameter the operation does not own), `E026` (a parameter appears twice in one set), `E027` (a method ID names
 * no element of the model), `E028` (a method is neither a state machine nor an interaction), `E029` (two sets of one
 * operation share a name), `W020` (a set without parameters), `W021` (a blank condition). Messages name IDs only;
 * names are shortened. Conditions are never evaluated.
 */
public object ParameterSetChecks {
    public const val PARAMETER_SET_PARAMETER_UNKNOWN: String = "KUML-UML-E025"
    public const val PARAMETER_SET_DUPLICATE_PARAMETER: String = "KUML-UML-E026"
    public const val METHOD_UNRESOLVED: String = "KUML-UML-E027"
    public const val METHOD_NOT_BEHAVIOR: String = "KUML-UML-E028"
    public const val PARAMETER_SET_DUPLICATE_NAME: String = "KUML-UML-E029"
    public const val PARAMETER_SET_EMPTY: String = "KUML-UML-W020"
    public const val PARAMETER_SET_CONDITION_BLANK: String = "KUML-UML-W021"

    private const val MAX_NAME = 80

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val operations = UmlModelWalk.operationsOf(elements).map { it.second }
        if (operations.none { it.parameterSets.isNotEmpty() || it.methodIds.isNotEmpty() }) return emptyList()
        val byId = UmlModelWalk.flatten(elements).associateBy { it.id }
        val buckets = linkedMapOf<String, MutableList<UmlReferenceFinding>>()

        fun add(
            code: String,
            subject: String,
            isError: Boolean,
            message: String,
        ) {
            buckets.getOrPut(code) { mutableListOf() } +=
                UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = isError)
        }
        for (operation in operations) {
            checkSets(operation = operation, add = ::add)
            checkMethods(operation = operation, byId = byId, add = ::add)
        }
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) }
    }

    private fun checkSets(
        operation: UmlOperation,
        add: (String, String, Boolean, String) -> Unit,
    ) {
        val parameterIds = operation.parameters.mapTo(mutableSetOf()) { it.id }
        val opId = operation.id.take(MAX_NAME)
        operation.parameterSets.groupBy { it.name }.filterValues { it.size > 1 }.keys.forEach { name ->
            add(
                PARAMETER_SET_DUPLICATE_NAME,
                operation.id,
                true,
                "Operation '$opId' has two parameter sets named '${name.take(MAX_NAME)}'.",
            )
        }
        for (set in operation.parameterSets) {
            val setId = set.id.take(MAX_NAME)
            if (set.parameterIds.isEmpty()) {
                add(PARAMETER_SET_EMPTY, set.id, false, "Parameter set '$setId' of operation '$opId' has no parameters.")
            }
            set.parameterIds.filter { it !in parameterIds }.distinct().forEach {
                add(
                    PARAMETER_SET_PARAMETER_UNKNOWN,
                    set.id,
                    true,
                    "Parameter set '$setId' names '${it.take(MAX_NAME)}', which is no parameter of operation '$opId'.",
                )
            }
            set.parameterIds.groupBy { it }.filterValues { it.size > 1 }.keys.forEach {
                add(
                    PARAMETER_SET_DUPLICATE_PARAMETER,
                    set.id,
                    true,
                    "Parameter set '$setId' lists parameter '${it.take(MAX_NAME)}' more than once.",
                )
            }
            if (set.conditions.any { it.isBlank() }) {
                add(PARAMETER_SET_CONDITION_BLANK, set.id, false, "Parameter set '$setId' has a blank condition.")
            }
        }
    }

    private fun checkMethods(
        operation: UmlOperation,
        byId: Map<String, KumlElement>,
        add: (String, String, Boolean, String) -> Unit,
    ) {
        val opId = operation.id.take(MAX_NAME)
        for (methodId in operation.methodIds.distinct()) {
            val target = byId[methodId]
            if (target == null) {
                add(
                    METHOD_UNRESOLVED,
                    operation.id,
                    true,
                    "Operation '$opId' names method '${methodId.take(MAX_NAME)}', which is no element of the model.",
                )
            } else if (target !is UmlStateMachine && target !is UmlInteraction) {
                add(
                    METHOD_NOT_BEHAVIOR,
                    operation.id,
                    true,
                    "Operation '$opId' names method '${methodId.take(MAX_NAME)}', which is neither a state machine nor an interaction.",
                )
            }
        }
    }
}
