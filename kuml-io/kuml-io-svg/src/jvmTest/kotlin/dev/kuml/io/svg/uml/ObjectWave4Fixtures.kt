package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlSlot

/** Hand-built, font-independent layouts for the object diagram tests of UML-0005 / UML-0006. */
internal object ObjectWave4Fixtures {
    fun instance(
        id: String,
        name: String = id,
        slots: List<UmlSlot> = emptyList(),
        specification: UmlInstanceValue? = null,
    ): UmlInstanceSpecification =
        UmlInstanceSpecification(
            id = id,
            name = name,
            classifierIds = listOf("Item"),
            classifierNames = listOf("Item"),
            slots = slots,
            specification = specification,
        )

    fun slot(
        feature: String,
        value: UmlInstanceValue,
    ): UmlSlot = UmlSlot(definingFeatureId = "f_$feature", featureName = feature, values = listOf(value))

    fun link(
        id: String = "l",
        from: String = "a",
        to: String = "b",
        navigable: Boolean = false,
        sourceRole: String? = null,
        targetRole: String? = null,
    ): UmlLink =
        UmlLink(
            id = id,
            associationId = "",
            sourceInstanceId = from,
            targetInstanceId = to,
            sourceRoleName = sourceRole,
            targetRoleName = targetRole,
            navigable = navigable,
        )

    fun box(
        x: Float,
        y: Float,
        width: Float = 160f,
        height: Float = 80f,
    ): Rect = Rect(origin = Point(x = x, y = y), size = Size(width = width, height = height))

    fun render(
        elements: List<KumlElement>,
        nodes: Map<String, Rect>,
        edges: Map<String, EdgeRoute> = emptyMap(),
        canvas: Size = Size(width = 500f, height = 100f),
    ): String {
        val layout =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = canvas,
                nodes = nodes.entries.associate { NodeId(it.key) to NodeLayout(bounds = it.value) },
                edges = edges.entries.associate { EdgeId(it.key) to it.value },
                groups = emptyMap(),
            )
        val diagram = KumlDiagram(name = "m", type = DiagramType.OBJECT, elements = elements)
        return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
    }

    /** The two-box diagram whose drawing was recorded before the wave (see `object-wave4/baseline-before.svgfragment`). */
    fun renderBaseline(): String =
        render(
            elements =
                listOf(
                    instance(
                        id = "a",
                        slots =
                            listOf(
                                slot(feature = "size", value = UmlInstanceValue.Literal("1")),
                                slot(feature = "next", value = UmlInstanceValue.InstanceRef("b")),
                            ),
                    ),
                    instance(id = "b"),
                    link(sourceRole = "prev", targetRole = "next"),
                ),
            nodes = mapOf("a" to box(x = 0f, y = 0f), "b" to box(x = 300f, y = 0f)),
            edges = mapOf("l" to EdgeRoute.Direct(source = Point(x = 160f, y = 40f), target = Point(x = 300f, y = 40f))),
        )
}
