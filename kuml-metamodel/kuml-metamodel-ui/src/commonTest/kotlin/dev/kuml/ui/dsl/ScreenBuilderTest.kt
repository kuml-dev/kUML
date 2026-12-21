package dev.kuml.ui.dsl

import dev.kuml.ui.A11yRole
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.Device
import dev.kuml.ui.MainArrange
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiDefaults
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiText
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ScreenBuilderTest {
    private val v1 = UiDefaults.forVersion(schemaVersion = 1)

    private fun draft(block: UiModelScope.() -> Unit) = buildUiDraft(name = "m", lang = "en", schemaVersion = 1, block = block)

    @Test
    fun defaults() {
        val screen = ui(name = "m", lang = "en") { screen(title = "S") { } }.screens.single()
        screen.title shouldBe "S"
        screen.device shouldBe Device.Desktop
        screen.showTitle shouldBe true
        screen.state shouldBe UiState.Default
        screen.dialogs shouldBe emptyList()
    }

    @Test
    fun explicitValues() {
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S", device = Device.Phone, showTitle = false, id = "home") { }
            }.screens.single()
        screen.device shouldBe Device.Phone
        screen.showTitle shouldBe false
        screen.id shouldBe "home"
    }

    @Test
    fun handleCarriesScreenId() {
        lateinit var explicit: dev.kuml.ui.ScreenRef
        lateinit var provisional: dev.kuml.ui.ScreenRef
        val d =
            draft {
                explicit = screen(title = "A", id = "a") { }
                provisional = screen(title = "B") { }
            }
        // Handles carry the build key, also for an explicit id; the draft keeps the explicit id aside.
        explicit.id shouldBe d.model.screens[0].id
        provisional.id shouldBe d.model.screens[1].id
        explicit.id.startsWith("~") shouldBe true
        d.explicitIds[explicit.id] shouldBe "a"
        d.explicitIds[provisional.id] shouldBe null
    }

    @Test
    fun a11yOverrideLandsInTheDraft() {
        val override = a11y(role = A11yRole.Region, label = "Start")
        val d =
            draft {
                screen(title = "S", id = "home", a11y = override) {
                    text(content = "t", id = "greeting", a11y = a11y(focusable = false))
                }
            }
        val screenKey =
            d.model.screens
                .single()
                .id
        val textKey =
            d.model.screens
                .single()
                .regions
                .single()
                .children
                .single()
                .id
        d.a11yOverrides[screenKey] shouldBe override
        d.a11yOverrides[textKey] shouldBe a11y(focusable = false)
        d.a11yOverrides.size shouldBe 2
        d.explicitIds[screenKey] shouldBe "home"
        d.explicitIds[textKey] shouldBe "greeting"
    }

    @Test
    fun shortFormBecomesImplicitContentRegion() {
        val screen = ui(name = "m", lang = "en") { screen(title = "S") { text(content = "hi") } }.screens.single()
        val region = screen.regions.single()
        region.kind shouldBe RegionKind.Content
        region.label shouldBe null
        region.align shouldBe v1.alignRegion
        region.arrange shouldBe v1.arrange
        region.spacing shouldBe Spacing.M
        region.padding shouldBe Spacing.M
        region.width shouldBe UiSize.Hug
        region.state shouldBe UiState.Default
        region.children.size shouldBe 1
    }

    @Test
    fun emptyScreenGetsEmptyContentRegion() {
        val screen = ui(name = "m", lang = "en") { screen(title = "S") { } }.screens.single()
        screen.regions.map { it.kind } shouldBe listOf(RegionKind.Content)
        screen.regions.single().children shouldBe emptyList()
    }

    @Test
    fun onlyHeaderAndFooterGetsContentAdded() {
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = RegionKind.Footer) { text(content = "f") }
                    region(kind = RegionKind.Header) { text(content = "h") }
                }
            }.screens.single()
        screen.regions.map { it.kind } shouldBe listOf(RegionKind.Header, RegionKind.Content, RegionKind.Footer)
        screen.regions[1].children shouldBe emptyList()
    }

    @Test
    fun regionsAreSortedCanonically() {
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = RegionKind.Footer) { }
                    region(kind = RegionKind.Content) { }
                    region(kind = RegionKind.Navigation, label = "first") { }
                    region(kind = RegionKind.Header) { }
                    region(kind = RegionKind.Navigation, label = "second") { }
                }
            }.screens.single()
        screen.regions.map { it.kind } shouldBe
            listOf(RegionKind.Header, RegionKind.Navigation, RegionKind.Navigation, RegionKind.Content, RegionKind.Footer)
        screen.regions.filter { it.kind == RegionKind.Navigation }.map { it.label } shouldBe listOf("first", "second")
    }

    @Test
    fun duplicateRegionsAreNotRejected() {
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = RegionKind.Header) { }
                    region(kind = RegionKind.Header) { }
                    region(kind = RegionKind.Content) { }
                    region(kind = RegionKind.Content) { }
                }
            }.screens.single()
        screen.regions.map { it.kind } shouldBe
            listOf(RegionKind.Header, RegionKind.Header, RegionKind.Content, RegionKind.Content)
    }

    @Test
    fun shortFormNextToExplicitRegionIsRejected() {
        val e =
            expectRule(ruleId = "UI-STR-002") {
                ui(name = "m", lang = "en") {
                    screen(title = "S") {
                        text(content = "loose")
                        region(kind = RegionKind.Header) { }
                    }
                }
            }
        e.message!!.contains("region(RegionKind.Content)") shouldBe true
        e.message!!.startsWith("UI-STR-002: ") shouldBe true
    }

    @Test
    fun dialogsAreNotShortFormContent() {
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = RegionKind.Content) { text(content = "c") }
                    dialog(title = "D", returnFocusTo = dev.kuml.ui.FocusTarget.ScreenStart) { }
                }
            }.screens.single()
        screen.regions.size shouldBe 1
        screen.dialogs.size shouldBe 1
    }

    @Test
    fun regionDefaultsPerKind() {
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = RegionKind.Header) { }
                    region(kind = RegionKind.Navigation) { }
                    region(kind = RegionKind.Content) { }
                    region(kind = RegionKind.Footer) { }
                }
            }.screens.single()
        for (region in screen.regions) {
            val expected = v1.spacingPadding.getValue(v1.contextFor(kind = region.kind))
            region.spacing shouldBe expected.spacing
            region.padding shouldBe expected.padding
            region.align shouldBe CrossAlign.Stretch
            region.arrange shouldBe MainArrange.Start
        }
        screen.regions.map { it.padding } shouldBe listOf(Spacing.S, Spacing.S, Spacing.M, Spacing.S)
    }

    @Test
    fun regionExplicitValues() {
        val region =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(
                        kind = RegionKind.Navigation,
                        label = "Main",
                        align = CrossAlign.Center,
                        arrange = MainArrange.SpaceBetween,
                        spacing = Spacing.L,
                        padding = Spacing.Xs,
                        id = "nav",
                        width = UiSize.Fill(weight = 2),
                        height = UiSize.FixedDp(dp = 40),
                        state = UiState.Loading,
                    ) { }
                }
            }.screens.single().regions.first()
        region.label shouldBe "Main"
        region.align shouldBe CrossAlign.Center
        region.arrange shouldBe MainArrange.SpaceBetween
        region.spacing shouldBe Spacing.L
        region.padding shouldBe Spacing.Xs
        region.id shouldBe "nav"
        region.width shouldBe UiSize.Fill(weight = 2)
        region.height shouldBe UiSize.FixedDp(dp = 40)
        region.state shouldBe UiState.Loading
    }

    @Test
    fun regionHandleIsTheRegionId() {
        lateinit var ref: dev.kuml.ui.ElementRef
        val screen =
            ui(name = "m", lang = "en") {
                screen(title = "S") { ref = region(kind = RegionKind.Content, id = "main") { } }
            }.screens.single()
        ref.id.startsWith("~") shouldBe true
        screen.regions.single().id shouldBe "main"
    }

    @Test
    fun contentChildrenKeepDeclarationOrder() {
        val children =
            contentOf {
                text(content = "a")
                text(content = "b")
                text(content = "c")
            }
        children.map { (it as UiText).content } shouldBe listOf("a", "b", "c")
    }

    @Test
    fun contextTableCoversAllRegionContexts() {
        for (kind in RegionKind.entries) {
            v1.spacingPadding.containsKey(v1.contextFor(kind = kind)) shouldBe true
        }
        UiModel.DEFAULT_SCHEMA_VERSION shouldBe 1
        DefaultsContext.entries.isNotEmpty() shouldBe true
    }
}
