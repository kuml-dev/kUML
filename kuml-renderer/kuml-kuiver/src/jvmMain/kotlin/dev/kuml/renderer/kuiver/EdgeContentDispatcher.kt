package dev.kuml.renderer.kuiver

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import com.dk.kuiver.model.KuiverEdge
import dev.kuml.c4.model.C4Relationship
import dev.kuml.core.model.KumlElement
import dev.kuml.renderer.kuiver.c4.C4RelationshipEdge
import dev.kuml.renderer.kuiver.uml.ActivityEdge
import dev.kuml.renderer.kuiver.uml.AssociationEdge
import dev.kuml.renderer.kuiver.uml.ConnectorEdge
import dev.kuml.renderer.kuiver.uml.DependencyEdge
import dev.kuml.renderer.kuiver.uml.ExtendEdge
import dev.kuml.renderer.kuiver.uml.GeneralizationEdge
import dev.kuml.renderer.kuiver.uml.IncludeEdge
import dev.kuml.renderer.kuiver.uml.InterfaceRealizationEdge
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.labelLines

/**
 * Routes a relationship [KumlElement] to the matching edge Composable.
 *
 * Like [NodeContentDispatcher], a plain-Kotlin [dispatchKey] function is provided
 * for testing without Compose.
 *
 * The [render] function receives the resolved source/target [Offset] values from
 * `KuiverViewer`'s `edgeContent` lambda.
 *
 * Covered relationship kinds:
 * - UML: [UmlAssociation], [UmlGeneralization], [UmlInterfaceRealization],
 *   [UmlDependency], [UmlConnector], [UmlInclude], [UmlExtend], [UmlActivityEdge] (UML-0087)
 * - C4: [C4Relationship]
 *
 * Example:
 * ```kotlin
 * EdgeContentDispatcher.dispatchKey(UmlGeneralization(…)) shouldBe "UmlGeneralization"
 * ```
 */
internal object EdgeContentDispatcher {
    /**
     * Returns the simple class name of the incoming relationship — used in tests
     * without Compose runtime.
     */
    internal fun dispatchKey(element: KumlElement): String = element::class.simpleName ?: "Unknown"

    /**
     * Renders the edge Composable matching [relationship].
     *
     * [kuiverEdge] carries anchor information from Kuiver.
     * [source] and [target] are the resolved absolute screen coordinates.
     */
    @Composable
    internal fun render(
        relationship: KumlElement,
        kuiverEdge: KuiverEdge,
        source: Offset,
        target: Offset,
        theme: KumlTheme,
    ) {
        when (relationship) {
            is UmlAssociation -> AssociationEdge(relationship = relationship, source = source, target = target, theme = theme)
            is UmlGeneralization -> GeneralizationEdge(relationship = relationship, source = source, target = target, theme = theme)
            is UmlInterfaceRealization ->
                InterfaceRealizationEdge(
                    relationship = relationship,
                    source = source,
                    target = target,
                    theme = theme,
                )
            is UmlDependency -> DependencyEdge(relationship = relationship, source = source, target = target, theme = theme)
            is dev.kuml.uml.UmlRealization ->
                InterfaceRealizationEdge(
                    relationship =
                        UmlInterfaceRealization(
                            id = relationship.id,
                            implementingId = relationship.clientId,
                            interfaceId = relationship.supplierId,
                        ),
                    source = source,
                    target = target,
                    theme = theme,
                )
            is dev.kuml.uml.UmlSubstitution ->
                DependencyEdge(
                    relationship =
                        UmlDependency(
                            id = relationship.id,
                            clientId = relationship.clientId,
                            supplierId = relationship.supplierId,
                            name = "«substitute»",
                        ),
                    source = source,
                    target = target,
                    theme = theme,
                )
            is dev.kuml.uml.UmlDeploymentSpecLink ->
                DependencyEdge(
                    relationship =
                        UmlDependency(
                            id = relationship.id,
                            clientId = relationship.specId,
                            supplierId = relationship.clientId,
                            name = dev.kuml.uml.UmlDeploymentSpecification.KEYWORD,
                        ),
                    source = source,
                    target = target,
                    theme = theme,
                )
            is dev.kuml.uml.UmlManifestation ->
                DependencyEdge(
                    relationship =
                        UmlDependency(
                            id = relationship.id,
                            clientId = relationship.artifactId,
                            supplierId = relationship.utilizedElementId,
                            name = relationship.name?.takeIf { it.isNotBlank() }?.let { "«manifest» $it" } ?: "«manifest»",
                        ),
                    source = source,
                    target = target,
                    theme = theme,
                )
            is dev.kuml.uml.UmlTemplateBinding ->
                DependencyEdge(
                    relationship =
                        UmlDependency(
                            id = relationship.id,
                            clientId = relationship.boundId,
                            supplierId = relationship.templateId,
                            name = relationship.labelLines().joinToString(" "),
                        ),
                    source = source,
                    target = target,
                    theme = theme,
                )
            is UmlConnector -> ConnectorEdge(relationship = relationship, source = source, target = target, theme = theme)
            is UmlCommunicationPath ->
                ConnectorEdge(
                    relationship =
                        UmlConnector(
                            id = relationship.id,
                            end1Id = relationship.end1Id,
                            end2Id = relationship.end2Id,
                            name = relationship.name,
                        ),
                    source = source,
                    target = target,
                    theme = theme,
                )
            is UmlInclude -> IncludeEdge(relationship = relationship, source = source, target = target, theme = theme)
            is UmlExtend -> ExtendEdge(relationship = relationship, source = source, target = target, theme = theme)
            is UmlActivityEdge -> ActivityEdge(relationship = relationship, source = source, target = target, theme = theme)
            is C4Relationship -> C4RelationshipEdge(relationship = relationship, source = source, target = target, theme = theme)
            else -> GenericFallbackEdge(source = source, target = target, theme = theme)
        }
    }
}
