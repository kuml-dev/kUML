package dev.kuml.renderer.kuiver

import androidx.compose.runtime.Composable
import dev.kuml.c4.model.C4Component
import dev.kuml.c4.model.C4Container
import dev.kuml.c4.model.C4Person
import dev.kuml.c4.model.C4SoftwareSystem
import dev.kuml.core.model.KumlElement
import dev.kuml.renderer.kuiver.c4.C4ComponentNode
import dev.kuml.renderer.kuiver.c4.C4ContainerNode
import dev.kuml.renderer.kuiver.c4.C4PersonNode
import dev.kuml.renderer.kuiver.c4.C4SoftwareSystemNode
import dev.kuml.renderer.kuiver.uml.UmlActivityNodeContent
import dev.kuml.renderer.kuiver.uml.UmlActivityParameterNode
import dev.kuml.renderer.kuiver.uml.UmlActorNode
import dev.kuml.renderer.kuiver.uml.UmlClassNode
import dev.kuml.renderer.kuiver.uml.UmlComponentNode
import dev.kuml.renderer.kuiver.uml.UmlDataTypeNode
import dev.kuml.renderer.kuiver.uml.UmlEnumNode
import dev.kuml.renderer.kuiver.uml.UmlInterfaceNode
import dev.kuml.renderer.kuiver.uml.UmlStateNode
import dev.kuml.renderer.kuiver.uml.UmlUseCaseNode
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActor
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlUseCase
import dev.kuml.uml.displayName
import dev.kuml.uml.partitionLine
import dev.kuml.uml.partitionNameResolver

/**
 * Routes a [KumlElement] to the matching node Composable.
 *
 * Two entry points are provided:
 * - [render] — Compose-Composable; used by the live renderer.
 * - [dispatchKey] — plain-Kotlin; returns the `simpleName` of the expected
 *   Composable. This is the testable surface used by `NodeContentDispatcherTest`.
 *
 * Example:
 * ```kotlin
 * // In a @Composable context:
 * NodeContentDispatcher.render(element, PlainTheme)
 *
 * // In a plain test:
 * NodeContentDispatcher.dispatchKey(UmlClass(…)) shouldBe "UmlClass"
 * ```
 */
internal object NodeContentDispatcher {
    /**
     * Returns the simple class name of the incoming element — used in tests to
     * verify that every element type has a dispatch path without running Compose.
     */
    internal fun dispatchKey(element: KumlElement): String = element::class.simpleName ?: "Unknown"

    /** Renders the appropriate node Composable for [element]. */
    @Composable
    internal fun render(
        element: KumlElement,
        theme: KumlTheme,
        showVisibility: Boolean = true,
        inherited: UmlInheritedMembers? = null,
        operationDetails: (dev.kuml.uml.UmlOperation) -> List<String> = { emptyList() },
        parameters: Map<String, UmlParameter> = emptyMap(),
        activitiesById: Map<String, dev.kuml.uml.UmlActivity> = emptyMap(),
    ) {
        when (element) {
            is UmlClass ->
                UmlClassNode(
                    element = element,
                    theme = theme,
                    showVisibility = showVisibility,
                    inherited = inherited,
                    operationDetails = operationDetails,
                )
            is UmlDataType ->
                UmlDataTypeNode(
                    element = element,
                    theme = theme,
                    showVisibility = showVisibility,
                    inherited = inherited,
                    operationDetails = operationDetails,
                )
            is UmlInterface ->
                UmlInterfaceNode(
                    element = element,
                    theme = theme,
                    showVisibility = showVisibility,
                    inherited = inherited,
                    operationDetails = operationDetails,
                )
            is UmlEnumeration -> UmlEnumNode(element = element, theme = theme)
            is UmlComponent -> UmlComponentNode(element = element, theme = theme)
            is UmlActor -> UmlActorNode(element = element, theme = theme)
            is UmlUseCase -> UmlUseCaseNode(element = element, theme = theme)
            is UmlState -> UmlStateNode(element = element, theme = theme)
            // UML-0081: parameter nodes sit on the activity frame; UML-0087: all other activity nodes have their own drawing.
            is UmlActivityNode ->
                if (element.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER) {
                    UmlActivityParameterNode(
                        element = element,
                        description = KuiverActivityFrames.parameterDescription(node = element, parameters = parameters),
                        theme = theme,
                    )
                } else {
                    UmlActivityNodeContent(
                        element = element,
                        description = KuiverActivityNodes.description(node = element, activitiesById = activitiesById),
                        displayName = element.displayName(activitiesById),
                        partitionLine = element.partitionLine(partitionNameResolver(activitiesById.values)),
                        theme = theme,
                    )
                }
            is C4Person -> C4PersonNode(element = element, theme = theme)
            is C4SoftwareSystem -> C4SoftwareSystemNode(element = element, theme = theme)
            is C4Container -> C4ContainerNode(element = element, theme = theme)
            is C4Component -> C4ComponentNode(element = element, theme = theme)
            else -> GenericFallbackNode(element = element, theme = theme)
        }
    }
}
