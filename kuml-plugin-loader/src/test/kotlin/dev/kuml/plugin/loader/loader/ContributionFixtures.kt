package dev.kuml.plugin.loader.loader

import dev.kuml.core.model.KumlModel
import dev.kuml.layout.DiagramKind
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EdgeRouteStyle
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutCapabilities
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.renderer.RendererCapabilities
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.renderer.theme.core.KumlTheme

// Fixture contributions for names and layout engines.

const val FIXTURE_LAYOUT = "fixture.layout"

/** What a [FixtureEngine] does in `layout()`. */
enum class EngineBehaviour {
    GOOD,
    THROW,
    LINKAGE_ERROR,
    MISSING_NODE,
    NOT_A_NUMBER,
    MISSING_EDGE,
    EDGE_NOT_A_NUMBER,
    MISSING_GROUP,
    GROUP_NOT_A_NUMBER,
}

/** The class loader that was the context loader in the last `layout()`, "plugin" if it was the one of the engine. */
const val CONTEXT_LOADER_PROPERTY = "kuml.test.fixtureEngineContextLoader"

class FixtureEngine(
    private val behaviour: EngineBehaviour = EngineBehaviour.GOOD,
    override val id: LayoutEngineId = LayoutEngineId(FIXTURE_LAYOUT),
) : KumlLayoutEngine {
    override val capabilities =
        LayoutCapabilities(
            deterministic = true,
            supportedDiagramKinds = setOf(DiagramKind.UmlClass),
            supportedEdgeStyles = setOf(EdgeRouteStyle.entries.first()),
            respectsGridHints = false,
            respectsRelativeConstraints = false,
            maxRecommendedNodes = 10,
        )

    override fun layout(
        graph: LayoutGraph,
        hints: LayoutHints,
    ): LayoutResult {
        val own = Thread.currentThread().contextClassLoader === javaClass.classLoader
        System.setProperty(CONTEXT_LOADER_PROPERTY, if (own) "plugin" else "host")
        when (behaviour) {
            EngineBehaviour.THROW -> throw IllegalStateException("\u001b[2Jsecret-text")
            EngineBehaviour.LINKAGE_ERROR -> throw NoClassDefFoundError("some/Missing")
            else -> Unit
        }
        val nodes = if (behaviour == EngineBehaviour.MISSING_NODE) graph.nodes.drop(1) else graph.nodes
        val x = if (behaviour == EngineBehaviour.NOT_A_NUMBER) Float.NaN else 0f
        return LayoutResult(
            engineId = id,
            seed = null,
            canvas = Size(width = 100f, height = 100f),
            nodes = nodes.associate { it.id to NodeLayout(bounds = Rect(origin = Point(x = x, y = 0f), size = it.intrinsicSize)) },
            edges = routes(graph),
            groups = groupBounds(graph),
        )
    }

    private fun routes(graph: LayoutGraph): Map<EdgeId, EdgeRoute> {
        if (behaviour == EngineBehaviour.MISSING_EDGE) return emptyMap()
        val bend = if (behaviour == EngineBehaviour.EDGE_NOT_A_NUMBER) Float.POSITIVE_INFINITY else 1f
        return graph.edges.associate {
            it.id to
                EdgeRoute.OrthogonalRounded(
                    source = Point(x = 0f, y = 0f),
                    target = Point(x = 1f, y = 1f),
                    waypoints = listOf(Point(x = bend, y = 0f)),
                    cornerRadiusPx = 4f,
                )
        }
    }

    private fun groupBounds(graph: LayoutGraph): Map<GroupId, GroupLayout> {
        if (behaviour == EngineBehaviour.MISSING_GROUP) return emptyMap()
        val width = if (behaviour == EngineBehaviour.GROUP_NOT_A_NUMBER) Float.NaN else 50f
        val bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = width, height = 50f))
        return graph.groups.associate { it.id to GroupLayout(bounds = bounds) }
    }
}

class FixtureLayoutPlugin :
    FixturePlugin(),
    KumlLayoutPlugin {
    override fun engines(): List<KumlLayoutEngine> = listOf(FixtureEngine())
}

/** Claims the names of a built-in engine. */
class ElkNamedLayoutPlugin :
    FixturePlugin(),
    KumlLayoutPlugin {
    override fun engines(): List<KumlLayoutEngine> = listOf(FixtureEngine(id = LayoutEngineId("elk.layered")))
}

/** Claims the name of a built-in theme. */
class KumlNamedThemePlugin :
    FixturePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> = listOf(FixtureThemePlugin().themes().single().copy(name = "kuml"))
}

private const val TWO_KINDS_RUNS = "kuml.test.twoKindsPluginRuns"

fun twoKindsRuns(): Int = System.getProperty(TWO_KINDS_RUNS, "0").toInt()

class CountingThemePlugin :
    FixturePlugin(),
    KumlThemePlugin {
    init {
        System.setProperty(TWO_KINDS_RUNS, (twoKindsRuns() + 1).toString())
    }

    override fun themes(): List<KumlTheme> = FixtureThemePlugin().themes()
}

const val FIXTURE_FORMAT = "fixture-txt"

/** "plugin" if the context loader in the last `render()` was the one of the renderer. */
const val RENDERER_CONTEXT_PROPERTY = "kuml.test.fixtureRendererContextLoader"

private const val COUNTING_RENDERER_RUNS = "kuml.test.countingRendererRuns"

fun countingRendererRuns(): Int = System.getProperty(COUNTING_RENDERER_RUNS, "0").toInt()

@OptIn(ExperimentalKumlPluginApi::class)
open class FixtureRendererPlugin(
    format: String = FIXTURE_FORMAT,
) : FixturePlugin(),
    KumlRendererPlugin {
    override val renderCapabilities =
        RendererCapabilities(supportedFormats = setOf(format), supportedDiagramTypes = setOf("uml-class"))

    override fun render(
        model: KumlModel,
        format: String,
        options: Map<String, String>,
    ): ByteArray {
        val own = Thread.currentThread().contextClassLoader === javaClass.classLoader
        System.setProperty(RENDERER_CONTEXT_PROPERTY, if (own) "plugin" else "host")
        return "$format ${model.name}".toByteArray()
    }
}

class CountingRendererPlugin : FixtureRendererPlugin() {
    init {
        System.setProperty(COUNTING_RENDERER_RUNS, (countingRendererRuns() + 1).toString())
    }
}

class BadFormatRendererPlugin : FixtureRendererPlugin(format = "../x")
