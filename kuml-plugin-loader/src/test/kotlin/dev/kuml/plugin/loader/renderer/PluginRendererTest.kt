package dev.kuml.plugin.loader.renderer

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.renderer.RendererCapabilities
import dev.kuml.plugin.loader.error.PluginExecutionException
import dev.kuml.plugin.loader.loader.IncompatibleContributionException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeSameInstanceAs

@OptIn(ExperimentalKumlPluginApi::class)
private class StubRenderer(
    formats: Set<String> = setOf("txt"),
    types: Set<String> = setOf("*"),
    private val body: (KumlModel, Map<String, String>) -> ByteArray = { _, _ -> byteArrayOf(1, 2, 3) },
) : KumlRendererPlugin {
    override val descriptor: PluginDescriptor get() = error("not used")

    var reads = 0
        private set

    private val declared = RendererCapabilities(supportedFormats = formats, supportedDiagramTypes = types)

    override val renderCapabilities: RendererCapabilities
        get() {
            reads++
            return declared
        }

    override fun render(
        model: KumlModel,
        format: String,
        options: Map<String, String>,
    ): ByteArray = body(model, options)
}

private fun renderer(
    plugin: StubRenderer,
    maxBytes: Int = MAX_OUTPUT_BYTES,
) = PluginRenderer(
    delegate = plugin,
    format = "txt",
    capabilities = RendererCapabilities(supportedFormats = setOf("txt"), supportedDiagramTypes = setOf("*")),
    maxBytes = maxBytes,
)

class PluginRendererTest :
    FunSpec({
        val diagram = KumlDiagram(name = "Orders")

        test("the plugin gets the diagram as a UML PIM model without options, and the bytes are a copy") {
            val bytes = byteArrayOf(1, 2, 3)
            var seen: KumlModel? = null
            var seenOptions: Map<String, String>? = null
            val plugin =
                StubRenderer { model, options ->
                    seen = model
                    seenOptions = options
                    bytes
                }

            val result = renderer(plugin = plugin).render(diagram)
            bytes[0] = 9

            result.toList() shouldBe listOf<Byte>(1, 2, 3)
            val model = checkNotNull(seen)
            model.root shouldBeSameInstanceAs diagram
            model.language shouldBe ModelingLanguage.UML
            model.level shouldBe ModelLevel.PIM
            model.name shouldBe "Orders"
            seenOptions!!.shouldBeEmpty()
        }

        test("failures of the plugin become PluginExecutionException without plugin text") {
            listOf(
                IllegalStateException("\u001b[2Jsecret-text"),
                IllegalArgumentException("secret-text"),
                NoClassDefFoundError("some/Missing"),
            ).forEach { thrown ->
                val failure =
                    shouldThrow<PluginExecutionException> { renderer(plugin = StubRenderer { _, _ -> throw thrown }).render(diagram) }

                failure.message!! shouldContain "Renderer for format 'txt' failed (${thrown.javaClass.name}"
                failure.message!! shouldNotContain "secret-text"
                failure.message!! shouldNotContain "\u001b"
            }
        }

        test("a VirtualMachineError stays fatal") {
            shouldThrow<StackOverflowError> { renderer(plugin = StubRenderer { _, _ -> throw StackOverflowError() }).render(diagram) }
        }

        test("empty and too large output are refused") {
            shouldThrow<PluginExecutionException> { renderer(plugin = StubRenderer { _, _ -> byteArrayOf() }).render(diagram) }
                .message shouldBe "Renderer for format 'txt' returned no data"
            shouldThrow<PluginExecutionException> { renderer(plugin = StubRenderer(), maxBytes = 2).render(diagram) }
                .message shouldBe "Renderer for format 'txt' returned more than 2 bytes"
            renderer(plugin = StubRenderer(), maxBytes = 3).render(diagram).size shouldBe 3
        }

        test("adapt reads the capabilities once and gives one renderer per format") {
            val plugin = StubRenderer(formats = setOf("3mf", "c4-json"), types = setOf("uml-class", "uml-use-case"))

            val renderers = PluginRenderers.adapt(plugin)
            renderers.forEach { it.supports(DiagramType.CLASS) shouldBe true }

            renderers.map { it.format } shouldContainExactly listOf("3mf", "c4-json")
            renderers.first().diagramTypes shouldBe listOf("uml-class", "uml-use-case")
            plugin.reads shouldBe 1
        }

        test("supports() matches the exact key or '*', never a non-UML type") {
            val exact = PluginRenderers.adapt(StubRenderer(types = setOf("uml-use-case"))).single()
            exact.supports(DiagramType.USE_CASE) shouldBe true
            exact.supports(DiagramType.CLASS) shouldBe false

            val all = PluginRenderers.adapt(StubRenderer()).single()
            all.supports(DiagramType.CLASS) shouldBe true
            all.supports(DiagramType.BPMN_PROCESS) shouldBe false
        }

        test("the keys of all diagram types") {
            DiagramType.entries.associateWith { RendererDiagramTypes.keyOf(it) } shouldBe
                mapOf(
                    DiagramType.CLASS to "uml-class",
                    DiagramType.SEQUENCE to "uml-sequence",
                    DiagramType.STATE to "uml-state",
                    DiagramType.COMPONENT to "uml-component",
                    DiagramType.USE_CASE to "uml-use-case",
                    DiagramType.OBJECT to "uml-object",
                    DiagramType.COMPOSITE_STRUCTURE to "uml-composite-structure",
                    DiagramType.PACKAGE to "uml-package",
                    DiagramType.DEPLOYMENT to "uml-deployment",
                    DiagramType.PROFILE to "uml-profile",
                    DiagramType.ACTIVITY to "uml-activity",
                    DiagramType.COMMUNICATION to "uml-communication",
                    DiagramType.TIMING to "uml-timing",
                    DiagramType.INTERACTION_OVERVIEW to "uml-interaction-overview",
                    DiagramType.BPMN_PROCESS to null,
                    DiagramType.BPMN_COLLABORATION to null,
                    DiagramType.BPMN_CHOREOGRAPHY to null,
                    DiagramType.BPMN_CONVERSATION to null,
                    DiagramType.JOURNEY to null,
                    DiagramType.BLUEPRINT to null,
                )
        }

        test("invalid format names are refused") {
            listOf("PDF", "a/b", "..", "", "a".repeat(33), "a--b", "-a", "a-", "a.b", "a\n").forEach { format ->
                val failure =
                    shouldThrow<IncompatibleContributionException> { PluginRenderers.adapt(StubRenderer(formats = setOf(format))) }

                failure.message!! shouldContain "invalid output format"
                failure.message!! shouldNotContain "\n"
            }
            listOf("3mf", "c4-json", "a".repeat(32)).forEach {
                PluginRenderers.adapt(StubRenderer(formats = setOf(it))).single().format shouldBe it
            }
        }
    })
