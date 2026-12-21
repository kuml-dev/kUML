package dev.kuml.uml.dsl.print

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.TransitionMetadataKeys
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.UmlTransition
import dev.kuml.uml.UmlVertex
import dev.kuml.uml.Visibility
import dev.kuml.uml.dsl.print.UmlModelDslPrinter.quote

/**
 * Prints a state machine as a `stateDiagram(name = …) { }` script (compiler dialect). Every vertex carries its explicit
 * `id`, transitions are printed with `transitionByIds`, so the script reads back to the same machine except for what the
 * script DSL cannot say; that is reported as `// TODO` lines (the import command counts them) and never dropped silently:
 *
 * - explicit regions of a state ([dev.kuml.uml.UmlState.regions]); their vertices are not flattened into substates,
 *   that would pretend the states are sequential. Transitions that touch them are reported too.
 * - timers (`after`/`at`) of transitions, the free-text marker of a guard, and stereotype names on pseudo and final states.
 * - applied stereotypes, a non-default visibility, metadata (layout hints) of machine, states and pseudo/final states,
 *   other metadata of transitions, and the machine id when it differs from the name (the DSL sets it to the name).
 *   The protected flag of a transition is printed as `protected = true`.
 * - further state machines of the diagram and elements that are not state machines.
 * - states nested deeper than [MAX_PRINT_DEPTH] levels (the printer recurses; the limit keeps it safe on every platform).
 *
 * The script is executed by `kuml render`, so every model text goes through [quote]. In `// TODO` comments a text is quoted
 * too, and the line separators that [quote] does not escape are escaped, so a name can never end the comment.
 */
internal object StateDiagramDslPrinter {
    /** Deepest nesting of composite states that is printed. */
    const val MAX_PRINT_DEPTH = 256

    fun print(diagram: KumlDiagram): String = Run(diagram).print()

    private class Run(
        private val diagram: KumlDiagram,
    ) {
        private val sb = StringBuilder()
        private val printed = HashSet<String>()

        fun print(): String {
            val machines = diagram.elements.filterIsInstance<UmlStateMachine>()
            val machine = machines.firstOrNull()
            val name = machine?.let { it.name.ifEmpty { it.id } } ?: diagram.name.ifEmpty { "State machine" }
            sb.appendLine("stateDiagram(name = ${quote(name)}) {")
            if (machine == null) {
                todo(indent = "    ", text = "the diagram contains no state machine")
            } else {
                if (machine.name.isNotEmpty() && machine.id != machine.name) {
                    todo(
                        indent = "    ",
                        text = "the id ${quote(
                            machine.id,
                        )} of state machine ${quote(machine.name)} is not represented; the DSL sets it to the name",
                    )
                }
                elementLoss(
                    indent = "    ",
                    label = "state machine ${quote(machine.name)}",
                    visibility = machine.visibility,
                    metadataKeys = machine.metadata.keys,
                )
                machine.stereotypes.forEach { sb.appendLine("    stateMachineStereotypes += ${quote(it)}") }
                machine.vertices.forEach { vertex(vertex = it, indent = "    ", depth = 1) }
                machine.transitions.forEach { transition(machine = machine, transition = it) }
                if (machine.appliedStereotypes.isNotEmpty()) {
                    todo(indent = "    ", text = "${machine.appliedStereotypes.size} applied stereotype(s) of the machine are not printed")
                }
                machines
                    .drop(
                        1,
                    ).forEach {
                        todo(
                            indent = "    ",
                            text = "state machine ${quote(it.name)} (id = ${quote(it.id)}) is not printed; one per script",
                        )
                    }
            }
            val others = diagram.elements.count { it !is UmlStateMachine }
            if (others >
                0
            ) {
                todo(
                    indent = "    ",
                    text = "$others element(s) of the diagram that are not state machines are not printed (comments, links)",
                )
            }
            sb.appendLine("}")
            return sb.toString()
        }

        private fun todo(
            indent: String,
            text: String,
        ) {
            sb.appendLine("$indent// TODO: ${escapeLineSeparators(text)}")
        }

        private fun elementLoss(
            indent: String,
            label: String,
            visibility: Visibility,
            metadataKeys: Set<String>,
        ) {
            if (visibility != Visibility.PUBLIC && visibility != Visibility.UNSPECIFIED) {
                todo(indent = indent, text = "the visibility ${visibility.name.lowercase()} of $label is not printed")
            }
            if (metadataKeys.isNotEmpty()) {
                todo(
                    indent = indent,
                    text = "metadata (layout hints) of $label are not printed: ${metadataKeys.sorted().joinToString { quote(it) }}",
                )
            }
        }

        /** [quote] escapes `\n` and `\r`; a comment must also not be ended by NEL, LS or PS. */
        private fun escapeLineSeparators(text: String): String =
            text
                .replace("\u0085", "\\u0085")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")
                .replace("\n", "\\n")
                .replace("\r", "\\r")

        private fun vertex(
            vertex: UmlVertex,
            indent: String,
            depth: Int,
        ) {
            when (vertex) {
                is UmlState -> state(state = vertex, indent = indent, depth = depth)
                is UmlFinalState -> {
                    printed += vertex.id
                    elementLoss(
                        indent = indent,
                        label = "final state ${quote(vertex.name)}",
                        visibility = vertex.visibility,
                        metadataKeys = vertex.metadata.keys,
                    )
                    sb.appendLine("${indent}finalState(name = ${quote(vertex.name)}, id = ${quote(vertex.id)})")
                    if (vertex.stereotypes.isNotEmpty()) {
                        todo(
                            indent = indent,
                            text = "stereotype names of final state ${quote(vertex.name)} are not printed",
                        )
                    }
                }
                is UmlPseudostate -> {
                    printed += vertex.id
                    elementLoss(
                        indent = indent,
                        label = "pseudostate ${quote(vertex.name)}",
                        visibility = vertex.visibility,
                        metadataKeys = vertex.metadata.keys,
                    )
                    sb.appendLine("$indent${pseudoFunction(vertex.kind)}(name = ${quote(vertex.name)}, id = ${quote(vertex.id)})")
                    if (vertex.stereotypes.isNotEmpty()) {
                        todo(
                            indent = indent,
                            text = "stereotype names of pseudostate ${quote(vertex.name)} are not printed",
                        )
                    }
                }
            }
        }

        private fun pseudoFunction(kind: PseudostateKind): String =
            when (kind) {
                PseudostateKind.INITIAL -> "initialState"
                PseudostateKind.CHOICE -> "choice"
                PseudostateKind.FORK -> "fork"
                PseudostateKind.JOIN -> "join"
                PseudostateKind.JUNCTION -> "junction"
                PseudostateKind.SHALLOW_HISTORY -> "shallowHistory"
                PseudostateKind.DEEP_HISTORY -> "deepHistory"
            }

        private fun state(
            state: UmlState,
            indent: String,
            depth: Int,
        ) {
            printed += state.id
            elementLoss(
                indent = indent,
                label = "state ${quote(state.name)}",
                visibility = state.visibility,
                metadataKeys = state.metadata.keys,
            )
            val head = "name = ${quote(state.name)}, id = ${quote(state.id)}"
            val nestedAllowed = depth < MAX_PRINT_DEPTH
            val composite = state.substates.isNotEmpty() && nestedAllowed
            val inner = "$indent    "
            val body = ArrayList<String>()
            state.entry?.let { body += "entry = ${quote(it)}" }
            state.exit?.let { body += "exit = ${quote(it)}" }
            state.doActivity?.let { body += "doActivity = ${quote(it)}" }
            state.invariant?.let { body += "invariant = ${quote(it)}" }
            state.stereotypes.forEach { body += "stereotypes += ${quote(it)}" }
            when {
                composite -> {
                    sb.appendLine("${indent}compositeState($head) {")
                    body.forEach { sb.appendLine("$inner$it") }
                    state.substates.forEach { vertex(vertex = it, indent = inner, depth = depth + 1) }
                    sb.appendLine("$indent}")
                }
                body.isEmpty() -> sb.appendLine("${indent}state($head)")
                else -> {
                    sb.appendLine("${indent}state($head) {")
                    body.forEach { sb.appendLine("$inner$it") }
                    sb.appendLine("$indent}")
                }
            }
            if (state.substates.isNotEmpty() && !nestedAllowed) {
                todo(
                    indent = indent,
                    text = "substates of state ${quote(state.name)} are nested deeper than $MAX_PRINT_DEPTH levels and not printed",
                )
            }
            for (region in state.regions) {
                todo(
                    indent = indent,
                    text =
                        "region ${quote(region.name.orEmpty())} (id = ${quote(region.id)}, ${region.vertices.size} vertices) of state " +
                            "${quote(state.name)} is not represented: the script DSL has no explicit regions",
                )
            }
            if (state.appliedStereotypes.isNotEmpty()) {
                todo(
                    indent = indent,
                    text = "${state.appliedStereotypes.size} applied stereotype(s) of state ${quote(state.name)} are not printed",
                )
            }
        }

        private fun transition(
            machine: UmlStateMachine,
            transition: UmlTransition,
        ) {
            val indent = "    "
            if (transition.sourceId !in printed || transition.targetId !in printed) {
                todo(
                    indent = indent,
                    text =
                        "transition ${quote(transition.id)} (${quote(transition.sourceId)} -> ${quote(transition.targetId)}) of " +
                            "${quote(machine.name)} is not printed: an end is not a printed vertex",
                )
                return
            }
            when (val timer = transition.timer) {
                is UmlTimer.After ->
                    todo(
                        indent = indent,
                        text = "timer after ${timer.durationMs} ms of transition ${quote(transition.id)} is not represented",
                    )
                is UmlTimer.At ->
                    todo(
                        indent = indent,
                        text = "timer at epoch ${timer.epochMs} ms of transition ${quote(transition.id)} is not represented",
                    )
                null -> Unit
            }
            if (transition.guardIsProse) {
                todo(
                    indent = indent,
                    text = "the guard of transition ${quote(transition.id)} is free text; the marker is not represented",
                )
            }
            if (transition.appliedStereotypes.isNotEmpty()) {
                todo(
                    indent = indent,
                    text = "${transition.appliedStereotypes.size} applied stereotype(s) of transition ${quote(
                        transition.id,
                    )} are not printed",
                )
            }
            val head = "transitionByIds(sourceId = ${quote(
                transition.sourceId,
            )}, targetId = ${quote(transition.targetId)}, explicitId = ${quote(transition.id)})"
            val body = ArrayList<String>()
            transition.trigger?.let { body += "trigger = ${quote(it)}" }
            transition.guard?.let { body += "guard = ${quote(it)}" }
            transition.effect?.let { body += "effect = ${quote(it)}" }
            val protectedFlag = transition.metadata[TransitionMetadataKeys.PROTECTED] == KumlMetaValue.Flag(true)
            if (protectedFlag) body += "protected = true"
            val otherMeta = transition.metadata.keys - TransitionMetadataKeys.PROTECTED
            if (otherMeta.isNotEmpty() || (!protectedFlag && TransitionMetadataKeys.PROTECTED in transition.metadata)) {
                val keys = (if (protectedFlag) otherMeta else transition.metadata.keys).sorted().joinToString { quote(it) }
                todo(indent = indent, text = "metadata of transition ${quote(transition.id)} are not printed: $keys")
            }
            if (body.isEmpty()) {
                sb.appendLine("$indent$head")
            } else {
                sb.appendLine("$indent$head {")
                body.forEach { sb.appendLine("$indent    $it") }
                sb.appendLine("$indent}")
            }
        }
    }
}
