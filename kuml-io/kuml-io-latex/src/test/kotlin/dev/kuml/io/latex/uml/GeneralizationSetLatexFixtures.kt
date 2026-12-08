package dev.kuml.io.latex.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet

/** Hand-made class diagrams with generalization sets and the layout they are drawn with (no layout engine). */
internal object GeneralizationSetLatexFixtures {
    class Fixture(
        val diagram: KumlDiagram,
        val layout: LayoutResult,
    )

    private fun node(
        x: Float,
        y: Float,
    ) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 100f, height = 60f)))

    private fun text(value: String) = KumlMetaValue.Text(value = value)

    /**
     * `Device` on top of `Phone`, `Tablet`, `Laptop`. With [sharedTip] all three routes end in one point (a bus with
     * one stem, so a shared head can stand there), otherwise each ends at its own point on the bottom of `Device`.
     */
    fun devices(
        set: UmlGeneralizationSet.() -> UmlGeneralizationSet = { this },
        sharedTip: Boolean = false,
        sets: List<UmlGeneralizationSet>? = null,
        extra: List<KumlElement> = emptyList(),
        memberMetadata: Map<String, Map<String, KumlMetaValue>> = emptyMap(),
    ): Fixture {
        val classes =
            listOf(
                UmlClass(id = "Device", name = "Device"),
                UmlClass(id = "Phone", name = "Phone"),
                UmlClass(id = "Tablet", name = "Tablet"),
                UmlClass(id = "Laptop", name = "Laptop"),
                UmlClass(id = "Cat", name = "DeviceCategory"),
            )
        val members =
            listOf("Phone", "Tablet", "Laptop").map {
                UmlGeneralization(id = "g$it", specificId = it, generalId = "Device", metadata = memberMetadata[it].orEmpty())
            }
        val base = UmlGeneralizationSet(id = "set1", name = "category", generalizationIds = members.map { it.id })
        val allSets = sets ?: listOf(base.set())
        val diagram = KumlDiagram(name = "d", elements = classes + members + allSets + extra)
        val tipPhone = if (sharedTip) Point(x = 250f, y = 60f) else Point(x = 220f, y = 60f)
        val tipTablet = Point(x = 250f, y = 60f)
        val tipLaptop = if (sharedTip) Point(x = 250f, y = 60f) else Point(x = 280f, y = 60f)

        fun route(
            from: Point,
            tip: Point,
        ): EdgeRoute =
            if (sharedTip) {
                EdgeRoute.OrthogonalRounded(
                    source = from,
                    target = tip,
                    waypoints = if (from.x == tip.x) emptyList() else listOf(Point(x = from.x, y = 130f), Point(x = tip.x, y = 130f)),
                    cornerRadiusPx = 0f,
                )
            } else {
                EdgeRoute.Direct(source = from, target = tip)
            }
        val layout =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 600f, height = 300f),
                nodes =
                    mapOf(
                        NodeId("Device") to node(x = 200f, y = 0f),
                        NodeId("Phone") to node(x = 0f, y = 200f),
                        NodeId("Tablet") to node(x = 200f, y = 200f),
                        NodeId("Laptop") to node(x = 400f, y = 200f),
                    ),
                edges =
                    mapOf(
                        EdgeId("gPhone") to route(from = Point(x = 50f, y = 200f), tip = tipPhone),
                        EdgeId("gTablet") to route(from = Point(x = 250f, y = 200f), tip = tipTablet),
                        EdgeId("gLaptop") to route(from = Point(x = 450f, y = 200f), tip = tipLaptop),
                    ),
                groups = emptyMap(),
            )
        return Fixture(diagram = diagram, layout = layout)
    }

    /** Metadata of a set: the drawing style (`perArrow`, `firstArrow`) and the shared-head flag. */
    fun UmlGeneralizationSet.styled(
        style: String? = null,
        shared: Boolean? = null,
    ): UmlGeneralizationSet =
        copy(
            metadata =
                metadata +
                    listOfNotNull(
                        style?.let { LayoutMetaKeys.GENERALIZATION_SET_STYLE to text(it) },
                        shared?.let { LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(value = it) },
                    ),
        )

    fun ownLabel(value: String): Map<String, KumlMetaValue> = mapOf(LayoutMetaKeys.GENERALIZATION_LABEL to text(value))
}
