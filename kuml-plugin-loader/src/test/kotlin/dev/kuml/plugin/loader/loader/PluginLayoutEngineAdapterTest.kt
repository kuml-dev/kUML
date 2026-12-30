package dev.kuml.plugin.loader.loader

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutGroup
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeId
import dev.kuml.layout.Size
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.PluginExecutionException
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.support.categoryJar
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

class PluginLayoutEngineAdapterTest :
    FunSpec({
        lateinit var root: File
        val graph =
            LayoutGraph(
                nodes =
                    listOf(
                        LayoutNode(id = NodeId("a"), intrinsicSize = Size(width = 10f, height = 10f)),
                        LayoutNode(id = NodeId("b"), intrinsicSize = Size(width = 10f, height = 10f)),
                    ),
                edges =
                    listOf(
                        LayoutEdge(
                            id = EdgeId("a-b"),
                            source = EndpointRef(nodeId = NodeId("a")),
                            target = EndpointRef(nodeId = NodeId("b")),
                        ),
                        LayoutEdge(
                            id = EdgeId("a-g"),
                            source = EndpointRef(nodeId = NodeId("a")),
                            target = EndpointRef(nodeId = NodeId("g")),
                        ),
                    ),
                groups = listOf(LayoutGroup(id = GroupId("g"))),
            )

        beforeEach {
            PluginRegistry.clearForTest()
            LayoutEngineRegistry.clear()
            root = Files.createTempDirectory("kuml-adapter-test").toFile()
        }
        afterEach {
            PluginRegistry.clearForTest()
            LayoutEngineRegistry.clear()
            ThemeRegistry.clear()
            System.clearProperty(CONTEXT_LOADER_PROPERTY)
            root.deleteRecursively()
        }

        fun adapter(behaviour: EngineBehaviour) = PluginLayoutEngineAdapter(delegate = FixtureEngine(behaviour = behaviour))

        test("a plugin engine runs with its class loader as context loader, which is restored") {
            val jar = categoryJar(dir = root, id = "l", "layout" to "FixtureLayoutPlugin")
            PluginLoader.loadJar(jar = jar, runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 28), expectedSha256 = null)
            val before = Thread.currentThread().contextClassLoader

            val result = LayoutEngineRegistry.get(FIXTURE_LAYOUT)!!.layout(graph = graph)

            result.nodes.size shouldBe 2
            System.getProperty(CONTEXT_LOADER_PROPERTY) shouldBe "plugin"
            Thread.currentThread().contextClassLoader shouldBe before
        }

        test("an exception of the engine becomes a PluginExecutionException without its text") {
            val failure = shouldThrow<PluginExecutionException> { adapter(EngineBehaviour.THROW).layout(graph = graph) }

            failure.message!! shouldContain "Layout engine '$FIXTURE_LAYOUT' failed (java.lang.IllegalStateException)"
            failure.message!! shouldNotContain "secret-text"
        }

        test("a LinkageError is isolated too") {
            val failure = shouldThrow<PluginExecutionException> { adapter(EngineBehaviour.LINKAGE_ERROR).layout(graph = graph) }

            failure.message!! shouldContain "NoClassDefFoundError"
        }

        test("a result without a node or with NaN is refused") {
            shouldThrow<PluginExecutionException> { adapter(EngineBehaviour.MISSING_NODE).layout(graph = graph) }
                .message!! shouldContain "no position for a node"
            shouldThrow<PluginExecutionException> { adapter(EngineBehaviour.NOT_A_NUMBER).layout(graph = graph) }
                .message!! shouldContain "not a number"
        }

        test("a result with a missing or non-finite edge route or group is refused") {
            listOf(
                EngineBehaviour.MISSING_EDGE to "no route for an edge",
                EngineBehaviour.EDGE_NOT_A_NUMBER to "a route that is not a number",
                EngineBehaviour.MISSING_GROUP to "no bounds for a group",
                EngineBehaviour.GROUP_NOT_A_NUMBER to "group bounds that are not a number",
            ).forEach { (behaviour, text) ->
                shouldThrow<PluginExecutionException> { adapter(behaviour).layout(graph = graph) }.message!! shouldContain text
            }
        }

        test("an edge to an element outside the graph needs no route") {
            val dangling =
                LayoutEdge(id = EdgeId("a-x"), source = EndpointRef(nodeId = NodeId("a")), target = EndpointRef(nodeId = NodeId("x")))

            adapter(EngineBehaviour.MISSING_EDGE).layout(graph = graph.copy(edges = listOf(dangling))).edges shouldBe emptyMap()
        }
    })
