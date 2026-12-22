package dev.kuml.ui.layout

import dev.kuml.ui.Device
import dev.kuml.ui.UiModel
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.ui

internal fun UiLayoutNode.flatten(): List<UiLayoutNode> = listOf(this) + children.flatMap { it.flatten() }

internal fun UiScreenLayout.all(): List<UiLayoutNode> = frame.flatten() + dialogs.flatMap { it.flatten() }

internal fun UiLayoutResult.all(): List<UiLayoutNode> = screens.flatMap { it.all() }

internal fun UiLayoutResult.node(id: String): UiLayoutNode =
    all().firstOrNull { it.id == id } ?: throw AssertionError("No layout node $id in ${all().map { it.id }}")

internal fun UiLayoutResult.has(id: String): Boolean = all().any { it.id == id }

internal fun UiLayoutResult.codes(): List<String> = warnings.map { it.code }

internal fun contentModelOf(
    device: Device = Device.Desktop,
    lang: String = "en",
    block: ContentScope.() -> Unit,
): UiModel = ui(name = "m", lang = lang) { screen(title = "S", device = device, block = block) }

internal fun layoutOf(
    device: Device = Device.Desktop,
    lang: String = "en",
    block: ContentScope.() -> Unit,
): UiLayoutResult = UiLayout.layout(model = contentModelOf(device = device, lang = lang, block = block))

internal val UiLayoutNode.x get() = rect.x
internal val UiLayoutNode.y get() = rect.y
internal val UiLayoutNode.w get() = rect.width
internal val UiLayoutNode.h get() = rect.height
