package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlVariable
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isVariableAction

/**
 * Checks for activity variables and the four variable actions of wave D4 (UML 2.5.1 16.9): read variable, add variable
 * value, remove variable value and clear variable.
 *
 * Errors:
 *  - `KUML-UML-E072`: `variableId` missing, blank or not a variable of the activity that owns the action; `variableId`
 *    or the flags `isReplaceAll` / `isRemoveDuplicates` on a node of another kind.
 *  - `KUML-UML-E073`: a blank or repeated variable name or ID within one activity, or more than
 *    [UmlActivity.MAX_VARIABLES] variables.
 *  - `KUML-UML-E074`: the type of the pin `result` / `value` differs from the variable type (only if both are set).
 *  - `KUML-UML-E075`: wrong pin set (read: exactly one output pin `result`; add / remove: input pins only; clear: no pin),
 *    an unknown pin name, `value` / `insertAt` / `removeAt` not exactly 1..1, or `insertAt` / `removeAt` not typed
 *    `UnlimitedNatural`.
 *  - `KUML-UML-E076`: an add action on an ordered variable without `insertAt` while `isReplaceAll` is false, or an
 *    `insertAt` pin on an unordered variable.
 *  - `KUML-UML-E077`: a remove action whose pins do not fit 16.9.3.4: `removeAt` and no `value` for an ordered,
 *    non-unique variable with `isRemoveDuplicates` false, else `value` and no `removeAt`.
 *
 * Warnings:
 *  - `KUML-UML-W036`: `insertAt` with `isReplaceAll` (the pin is ignored, 16.9.3.3).
 *  - `KUML-UML-W037`: a variable that no read variable action reads (written but never read, or not used at all).
 *
 * One pass over the elements; the variables of every activity are indexed up front. Messages name IDs only, shortened.
 */
public object ActivityVariableActionChecks {
    public const val VARIABLE_REFERENCE_INVALID: String = "KUML-UML-E072"
    public const val VARIABLE_DECLARATION_INVALID: String = "KUML-UML-E073"
    public const val VARIABLE_TYPE_MISMATCH: String = "KUML-UML-E074"
    public const val VARIABLE_PINS_INVALID: String = "KUML-UML-E075"
    public const val VARIABLE_INSERT_AT_INVALID: String = "KUML-UML-E076"
    public const val VARIABLE_REMOVE_PINS_INVALID: String = "KUML-UML-E077"
    public const val INSERT_AT_IGNORED: String = "KUML-UML-W036"
    public const val VARIABLE_NEVER_READ: String = "KUML-UML-W037"

    private const val MAX_NAME = 80
    private const val UNLIMITED_NATURAL = "UnlimitedNatural"
    private const val PIN_RESULT = "result"
    private const val PIN_VALUE = "value"
    private const val PIN_INSERT_AT = "insertAt"
    private const val PIN_REMOVE_AT = "removeAt"

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val activities = flat.filterIsInstance<UmlActivity>()
        val nodes =
            flat.filterIsInstance<UmlActivityNode>().filter {
                it.kind.isVariableAction ||
                    it.variableId != null ||
                    it.isReplaceAll ||
                    it.isRemoveDuplicates
            }
        if (activities.none { it.variables.isNotEmpty() } && nodes.isEmpty()) return emptyList()
        val errors = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun error(
            code: String,
            subject: String,
            message: String,
        ) {
            errors += UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = true)
        }

        fun warn(
            code: String,
            subject: String,
            message: String,
        ) {
            warnings += UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = false)
        }
        val variablesByActivity = activities.associate { a -> a.id to a.variables.associateBy { it.id } }
        for (a in activities) checkDeclarations(activity = a, error = ::error)
        val read = mutableSetOf<String>()
        val used = mutableSetOf<String>()
        for (n in nodes) {
            val id = n.id.take(MAX_NAME)
            if (!n.kind.isVariableAction) {
                // The flags are valid on the structural feature actions of wave D5 (ActivityStructuralFeatureActionChecks).
                val strayFlags = !n.kind.isStructuralFeatureAction && (n.isReplaceAll || n.isRemoveDuplicates)
                if (n.variableId != null || strayFlags) {
                    error(VARIABLE_REFERENCE_INVALID, n.id, "Node '$id' has variable data, but is no variable action.")
                }
                continue
            }
            checkFlags(node = n, id = id, error = ::error)
            val variable = resolve(node = n, id = id, variablesByActivity = variablesByActivity, error = ::error)
            if (variable != null) {
                used += variable.id
                if (n.kind == UmlActivityNodeKind.READ_VARIABLE) read += variable.id
            }
            checkPins(node = n, id = id, variable = variable, error = ::error, warn = ::warn)
        }
        for (a in activities) {
            for (v in a.variables) {
                if (v.id in read) continue
                val what = if (v.id in used) "is written, but never read" else "is not used by any variable action"
                warn(VARIABLE_NEVER_READ, v.id, "Variable '${v.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}' $what.")
            }
        }
        return UmlReferenceChecks.capped(findings = errors, code = VARIABLE_REFERENCE_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = VARIABLE_NEVER_READ)
    }

    private fun checkDeclarations(
        activity: UmlActivity,
        error: (String, String, String) -> Unit,
    ) {
        val aid = activity.id.take(MAX_NAME)
        if (activity.variables.size > UmlActivity.MAX_VARIABLES) {
            error(VARIABLE_DECLARATION_INVALID, activity.id, "Activity '$aid' has more than ${UmlActivity.MAX_VARIABLES} variables.")
        }
        val names = mutableSetOf<String>()
        val ids = mutableSetOf<String>()
        for (v in activity.variables.take(UmlActivity.MAX_VARIABLES)) {
            val vid = v.id.take(MAX_NAME)
            if (v.name.isBlank() || !names.add(v.name)) {
                error(VARIABLE_DECLARATION_INVALID, v.id, "Variable '$vid' of activity '$aid' has an empty or repeated name.")
            }
            if (!ids.add(v.id)) error(VARIABLE_DECLARATION_INVALID, v.id, "Variable ID '$vid' of activity '$aid' is used more than once.")
        }
    }

    private fun checkFlags(
        node: UmlActivityNode,
        id: String,
        error: (String, String, String) -> Unit,
    ) {
        if (node.isReplaceAll && node.kind != UmlActivityNodeKind.ADD_VARIABLE_VALUE) {
            error(VARIABLE_REFERENCE_INVALID, node.id, "Node '$id' has isReplaceAll, but is no add variable value action.")
        }
        if (node.isRemoveDuplicates && node.kind != UmlActivityNodeKind.REMOVE_VARIABLE_VALUE) {
            error(VARIABLE_REFERENCE_INVALID, node.id, "Node '$id' has isRemoveDuplicates, but is no remove variable value action.")
        }
    }

    private fun resolve(
        node: UmlActivityNode,
        id: String,
        variablesByActivity: Map<String, Map<String, UmlVariable>>,
        error: (String, String, String) -> Unit,
    ): UmlVariable? {
        val variableId = node.variableId
        if (variableId.isNullOrBlank()) {
            error(VARIABLE_REFERENCE_INVALID, node.id, "Variable action '$id' names no variable.")
            return null
        }
        val own = node.ownerActivityId?.let { variablesByActivity[it] }?.get(variableId)
        if (own == null) {
            error(
                VARIABLE_REFERENCE_INVALID,
                node.id,
                "Variable action '$id' names variable '${variableId.take(MAX_NAME)}', which is no variable of the activity of the action.",
            )
        }
        return own
    }

    private fun checkPins(
        node: UmlActivityNode,
        id: String,
        variable: UmlVariable?,
        error: (String, String, String) -> Unit,
        warn: (String, String, String) -> Unit,
    ) {
        val pins = node.pins
        val allowed =
            when (node.kind) {
                UmlActivityNodeKind.READ_VARIABLE -> setOf(PIN_RESULT)
                UmlActivityNodeKind.ADD_VARIABLE_VALUE -> setOf(PIN_VALUE, PIN_INSERT_AT)
                UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> setOf(PIN_VALUE, PIN_REMOVE_AT)
                else -> emptySet()
            }
        val wantedDirection = if (node.kind == UmlActivityNodeKind.READ_VARIABLE) UmlPinDirection.OUT else UmlPinDirection.IN
        if (pins.size > UmlPin.MAX_PER_ACTION) {
            error(VARIABLE_PINS_INVALID, node.id, "Variable action '$id' has more than ${UmlPin.MAX_PER_ACTION} pins.")
            return
        }
        for (pin in pins) {
            val pid = pin.name.take(MAX_NAME)
            if (pin.name !in allowed || pin.direction != wantedDirection) {
                error(
                    VARIABLE_PINS_INVALID,
                    node.id,
                    "Pin '$pid' of variable action '$id' (${node.kind}) is not allowed; expected ${expected(node.kind)}.",
                )
            }
        }
        val byName = pins.filter { it.direction == wantedDirection }.groupBy { it.name }
        for (name in allowed) {
            if ((byName[name]?.size ?: 0) >
                1
            ) {
                error(VARIABLE_PINS_INVALID, node.id, "Variable action '$id' has the pin '$name' more than once.")
            }
        }
        val single = pins.filter { it.direction == wantedDirection && it.name in allowed }.associateBy { it.name }
        if (node.kind == UmlActivityNodeKind.READ_VARIABLE && single[PIN_RESULT] == null) {
            error(VARIABLE_PINS_INVALID, node.id, "Read variable action '$id' needs exactly one output pin 'result'.")
        }
        for (name in listOf(PIN_VALUE, PIN_INSERT_AT, PIN_REMOVE_AT)) {
            val pin = single[name] ?: continue
            if (!PinMultiplicityText.isExactlyOne(pin.multiplicity)) {
                error(VARIABLE_PINS_INVALID, node.id, "Pin '$name' of variable action '$id' must have multiplicity 1..1.")
            }
            if ((name == PIN_INSERT_AT || name == PIN_REMOVE_AT) && pin.type != UNLIMITED_NATURAL) {
                error(VARIABLE_PINS_INVALID, node.id, "Pin '$name' of variable action '$id' must be typed $UNLIMITED_NATURAL.")
            }
        }
        if (variable != null) {
            checkType(node = node, id = id, variable = variable, pin = single[PIN_RESULT] ?: single[PIN_VALUE], error = error)
            checkByKind(node = node, id = id, variable = variable, single = single, error = error, warn = warn)
        }
    }

    private fun expected(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_VARIABLE -> "one output pin 'result'"
            UmlActivityNodeKind.ADD_VARIABLE_VALUE -> "input pins 'value' and optionally 'insertAt'"
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> "an input pin 'value' or 'removeAt'"
            else -> "no pins"
        }

    private fun checkType(
        node: UmlActivityNode,
        id: String,
        variable: UmlVariable,
        pin: UmlPin?,
        error: (String, String, String) -> Unit,
    ) {
        val pinType = pin?.type
        val varType = variable.type
        if (!pinType.isNullOrBlank() && !varType.isNullOrBlank() && pinType != varType) {
            error(
                VARIABLE_TYPE_MISMATCH,
                node.id,
                "Pin '${pin.name}' of variable action '$id' is typed '${pinType.take(MAX_NAME)}', " +
                    "but the variable is typed '${varType.take(MAX_NAME)}'.",
            )
        }
    }

    private fun checkByKind(
        node: UmlActivityNode,
        id: String,
        variable: UmlVariable,
        single: Map<String, UmlPin>,
        error: (String, String, String) -> Unit,
        warn: (String, String, String) -> Unit,
    ) {
        when (node.kind) {
            UmlActivityNodeKind.ADD_VARIABLE_VALUE -> {
                val hasInsert = PIN_INSERT_AT in single
                if (single[PIN_VALUE] ==
                    null
                ) {
                    error(VARIABLE_PINS_INVALID, node.id, "Add variable value action '$id' needs an input pin 'value'.")
                }
                when {
                    variable.isOrdered && !node.isReplaceAll && !hasInsert ->
                        error(
                            VARIABLE_INSERT_AT_INVALID,
                            node.id,
                            "Add variable value action '$id' on an ordered variable needs the pin 'insertAt' unless isReplaceAll is set.",
                        )
                    !variable.isOrdered && hasInsert ->
                        error(
                            VARIABLE_INSERT_AT_INVALID,
                            node.id,
                            "Add variable value action '$id' has the pin 'insertAt', but the variable is not ordered.",
                        )
                }
                if (hasInsert && node.isReplaceAll) {
                    warn(INSERT_AT_IGNORED, node.id, "Add variable value action '$id' has the pin 'insertAt', which isReplaceAll ignores.")
                }
            }
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> {
                val usesPosition = variable.isOrdered && !variable.isUnique && !node.isRemoveDuplicates
                val hasValue = PIN_VALUE in single
                val hasPosition = PIN_REMOVE_AT in single
                val fits = if (usesPosition) hasPosition && !hasValue else hasValue && !hasPosition
                if (!fits) {
                    val want = if (usesPosition) "the pin 'removeAt' and no pin 'value'" else "the pin 'value' and no pin 'removeAt'"
                    error(VARIABLE_REMOVE_PINS_INVALID, node.id, "Remove variable value action '$id' needs $want for this variable.")
                }
            }
            else -> Unit
        }
    }
}
