@file:Suppress("ktlint:standard:max-line-length", "RequireNamedArguments")

package dev.kuml.io.xmi.reader

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.xmi.OmgXmiExporter
import dev.kuml.io.xmi.RoundTrip
import dev.kuml.io.xmi.allElements
import dev.kuml.io.xmi.childElements
import dev.kuml.io.xmi.idref
import dev.kuml.io.xmi.parse
import dev.kuml.io.xmi.roundTrip
import dev.kuml.io.xmi.umlModel
import dev.kuml.io.xmi.xmiId
import dev.kuml.io.xmi.xmiType
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlRegion
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.UmlTransition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.w3c.dom.Document
import org.w3c.dom.Element

private fun tr(
    id: String,
    from: String,
    to: String,
    trigger: String? = null,
    guard: String? = null,
    effect: String? = null,
    timer: UmlTimer? = null,
    prose: Boolean = false,
) = UmlTransition(
    id = id,
    sourceId = from,
    targetId = to,
    trigger = trigger,
    guard = guard,
    effect = effect,
    timer = timer,
    guardIsProse = prose,
)

/** order-lifecycle.kuml.kts, rebuilt by hand (the script engine is not on this module's classpath). */
private val orderLifecycle =
    UmlStateMachine(
        id = "OrderLifecycle",
        name = "Order Lifecycle",
        vertices =
            listOf(
                UmlPseudostate(id = "init", name = "", kind = PseudostateKind.INITIAL),
                UmlState(id = "draft", name = "Draft", entry = "validate()"),
                UmlState(id = "confirmed", name = "Confirmed", entry = "reserveStock()"),
                UmlState(
                    id = "processing",
                    name = "Processing",
                    substates =
                        listOf(
                            UmlState(id = "picking", name = "Picking"),
                            UmlState(id = "packing", name = "Packing"),
                            UmlState(id = "shipping", name = "Shipping"),
                        ),
                ),
                UmlPseudostate(id = "pay", name = "PaymentOK?", kind = PseudostateKind.CHOICE),
                UmlFinalState(id = "cancelled", name = "Cancelled"),
                UmlFinalState(id = "completed", name = "Completed"),
            ),
        transitions =
            listOf(
                tr("t1", "init", "draft"),
                tr("t2", "draft", "confirmed", trigger = "confirm()", guard = "[isValid]"),
                tr("t3", "confirmed", "pay", trigger = "submitPayment()"),
                tr("t4", "pay", "processing", guard = "[paid]"),
                tr("t5", "pay", "cancelled", guard = "[failed]", effect = "refund()"),
                tr("t6", "processing", "completed", trigger = "delivered()"),
                tr("t7", "picking", "packing", trigger = "picked()"),
                tr("t8", "packing", "shipping", trigger = "packed()"),
                tr("t9", "draft", "cancelled", trigger = "cancel()"),
                tr("t10", "confirmed", "cancelled", trigger = "cancel()"),
            ),
    )

private val rich =
    UmlStateMachine(
        id = "Rich",
        name = "Rich",
        vertices =
            listOf(
                UmlPseudostate(id = "ri", name = "i", kind = PseudostateKind.INITIAL),
                UmlState(
                    id = "a",
                    name = "A",
                    entry = "enterA()",
                    exit = "exitA()",
                    doActivity = "poll()",
                    invariant = "x > 0",
                    substates =
                        listOf(
                            UmlState(id = "a1", name = "A1", substates = listOf(UmlState(id = "a11", name = "A11"))),
                            UmlPseudostate(id = "ah", name = "H", kind = PseudostateKind.SHALLOW_HISTORY),
                            UmlPseudostate(id = "adh", name = "H*", kind = PseudostateKind.DEEP_HISTORY),
                        ),
                    regions =
                        listOf(
                            UmlRegion(
                                id = "regL",
                                name = "Left",
                                vertices = listOf(UmlState(id = "l1", name = "L1"), UmlFinalState(id = "lf", name = "LF")),
                            ),
                            UmlRegion(id = "regR", name = null, vertices = listOf(UmlState(id = "r1", name = "R1"))),
                        ),
                ),
                UmlPseudostate(id = "fk", name = "fork", kind = PseudostateKind.FORK),
                UmlPseudostate(id = "jn", name = "join", kind = PseudostateKind.JOIN),
                UmlPseudostate(id = "jc", name = "junction", kind = PseudostateKind.JUNCTION),
                UmlState(id = "b", name = "B"),
                UmlFinalState(id = "end", name = "End"),
            ),
        transitions =
            listOf(
                tr("r1t", "ri", "a"),
                tr("r2t", "a", "fk", trigger = "go()"),
                tr("r3t", "fk", "jn"),
                tr("r4t", "jn", "jc", timer = UmlTimer.After(5000)),
                tr("r5t", "jc", "b", timer = UmlTimer.At(1_700_000_000_000L)),
                tr("r6t", "b", "b", trigger = "retry()", guard = "free text guard", prose = true),
                tr("r7t", "a11", "end", trigger = "stop(reason)"),
                tr("r8t", "a1", "ah", trigger = "go()"),
                tr("r9t", "l1", "lf", effect = "finish()"),
            ),
    )

private val inPackage =
    UmlStateMachine(
        id = "PkgMachine",
        name = "Packaged",
        vertices =
            listOf(
                UmlPseudostate(id = "pi", name = "", kind = PseudostateKind.INITIAL),
                UmlState(id = "pa", name = "Pa"),
                UmlFinalState(id = "pz", name = "Pz"),
            ),
        transitions = listOf(tr("pt1", "pi", "pa"), tr("pt2", "pa", "pz", trigger = "done()")),
    )

private fun machinesOf(elements: List<dev.kuml.core.model.KumlElement>): List<UmlStateMachine> =
    elements.flatMap {
        when (it) {
            is UmlStateMachine -> listOf(it)
            is UmlPackage -> machinesOf(it.members)
            else -> emptyList()
        }
    }

private fun importedElements(trip: RoundTrip) = (trip.imported.model.root as KumlDiagram).elements

private fun normalised(
    element: Element,
    byId: Map<String, Element>,
): String {
    val attrs =
        (0 until element.attributes.length)
            .map { element.attributes.item(it) }
            .filter { !it.nodeName.startsWith("xmlns") }
            .sortedBy { it.nodeName }
            .joinToString(",") { "${it.nodeName}=${it.nodeValue}" }
    val children =
        element.childElements().joinToString("") { child ->
            val target = child.idref().takeIf { it.isNotEmpty() }?.let { byId[it] }
            if (child.tagName == "event" && target != null) {
                when (target.xmiType()) {
                    "uml:SignalEvent" -> "<event signal:${target.getAttribute("name")}/>"
                    "uml:TimeEvent" -> "<event time:${target.getElementsByTagName(
                        "body",
                    ).item(0)?.textContent},${target.getAttribute("isRelative")}/>"
                    else -> "<event ?/>"
                }
            } else {
                normalised(child, byId)
            }
        }
    val text = if (element.childElements().isEmpty()) element.textContent else ""
    return "<${element.tagName} $attrs>$text$children</${element.tagName}>"
}

private fun machineDumps(xml: String): Map<String, String> {
    val doc: Document = parse(xml)
    val byId = doc.allElements().filter { it.xmiId().isNotEmpty() }.associateBy { it.xmiId() }
    return doc
        .allElements()
        .filter { it.xmiType() == "uml:StateMachine" }
        .associate { it.xmiId() to normalised(it, byId) }
}

private fun eventNames(xml: String): Set<String> {
    val doc = parse(xml)
    return doc
        .allElements()
        .filter { it.xmiType() in setOf("uml:Signal", "uml:SignalEvent", "uml:TimeEvent") }
        .map { e ->
            "${e.xmiType()}:${e.getAttribute(
                "name",
            )}:${e.getAttribute("isRelative")}:${e.getElementsByTagName("body").item(0)?.textContent.orEmpty()}"
        }.toSet()
}

class OmgXmiStateMachineRoundTripTest :
    FunSpec({
        val model =
            umlModel(
                diagram =
                    KumlDiagram(
                        name = "sm",
                        type = DiagramType.STATE,
                        elements =
                            listOf(
                                UmlClass(id = "Order", name = "Order"),
                                orderLifecycle,
                                rich,
                                UmlPackage(id = "pkg", name = "pkg", members = listOf(inPackage)),
                            ),
                    ),
                name = "sm",
            )
        val trip = roundTrip(model)

        test("export, import, export keeps every state machine subtree (events normalised)") {
            val first = machineDumps(trip.first.xml)
            val second = machineDumps(trip.second.xml)
            first.size shouldBe 3
            second shouldBe first
            eventNames(trip.second.xml) shouldBe eventNames(trip.first.xml)
        }

        test("the imported machines equal the originals, transitions compared by id") {
            val imported = machinesOf(importedElements(trip)).associateBy { it.id }
            for (original in listOf(orderLifecycle, rich, inPackage)) {
                val back = imported.getValue(original.id)
                back.name shouldBe original.name
                back.vertices shouldBe original.vertices
                back.transitions.sortedBy { it.id } shouldBe original.transitions.sortedBy { it.id }
            }
        }

        test("a machine in a package stays in the package") {
            val pkg = importedElements(trip).filterIsInstance<UmlPackage>().single()
            pkg.members
                .filterIsInstance<UmlStateMachine>()
                .single()
                .id shouldBe "PkgMachine"
        }

        test("nothing of the covered machines is named as left out") {
            val summary = trip.imported.warnings.filter { it.startsWith("OMG XMI import (") }
            summary shouldBe emptyList()
            trip.imported.warnings.filter { "state" in it || "trigger" in it || "region" in it } shouldBe emptyList()
        }

        test("a single unnamed explicit region of a foreign tool becomes the substates of the state") {
            val machine =
                UmlStateMachine(
                    id = "N",
                    name = "N",
                    vertices =
                        listOf(
                            UmlState(
                                id = "p",
                                name = "P",
                                regions = listOf(UmlRegion(id = "only", name = null, vertices = listOf(UmlState(id = "c", name = "C")))),
                            ),
                        ),
                )
            val back = machinesOf(importedElements(roundTrip(umlModel(KumlDiagram(name = "n", elements = listOf(machine)))))).single()
            val state = back.vertices.single() as UmlState
            state.regions shouldBe emptyList()
            state.substates.map { it.id } shouldBe listOf("c")
        }

        test("the export of an imported model can be written again with the same writer") {
            OmgXmiExporter().export(trip.imported.model).xml shouldBe trip.second.xml
        }
    })
