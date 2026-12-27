package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsBuilder
import dev.kuml.core.dsl.layout.LayoutHintsScope
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPort
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for a [UmlComponent].
 *
 * Do not instantiate directly — use the [component] extension function on a
 * [UmlContainerScope] or another [UmlComponentScope] (for nesting).
 */
@KumlDsl
public class ComponentBuilder internal constructor(
    private val name: String,
    private val parentId: String?,
    override val takenIds: MutableSet<String>,
    explicitId: String?,
    override val container: UmlContainerScope,
) : UmlComponentScope,
    UmlElementScope,
    UmlTemplateScope,
    UmlCollaborationUseScope,
    LayoutHintsScope {
    override val layoutHintsBuilder: LayoutHintsBuilder = LayoutHintsBuilder()
    override val collaborationUseCollector: CollaborationUseCollector = CollaborationUseCollector()

    private val templateParameters = mutableListOf<UmlTemplateParameter>()

    override fun addTemplateParameter(parameter: UmlTemplateParameter) {
        templateParameters += parameter
    }

    /** The computed or explicitly provided ID for this component. */
    public val id: String =
        run {
            val candidate = explicitId ?: UmlIds.child(parentId = parentId, name = name)
            val resolved = UmlIds.disambiguate(candidate = candidate, taken = takenIds)
            takenIds += resolved
            resolved
        }

    override val ownerId: String get() = id
    override val metaclass: UmlMetaclass = UmlMetaclass.Component

    public var visibility: Visibility = Visibility.PUBLIC
    public var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public var isFinalSpecialization: Boolean = false

    /** The classifier may not be redefined (UML-0043); not drawn. */
    public var isLeaf: Boolean = false
    public val stereotypes: MutableList<String> = mutableListOf()

    private val ports = mutableListOf<UmlPort>()
    private val nestedComponents = mutableListOf<UmlComponent>()
    private val providedInterfaceIds = mutableListOf<String>()
    private val requiredInterfaceIds = mutableListOf<String>()
    private val attributes = mutableListOf<UmlProperty>()
    private val operations = mutableListOf<UmlOperation>()
    private val stereotypeApplications = mutableListOf<KumlStereotypeApplication>()

    override fun addPort(port: UmlPort) {
        ports += port
    }

    override fun addNestedComponent(component: UmlComponent) {
        nestedComponents += component
    }

    override fun addProvidedInterface(interfaceId: String) {
        providedInterfaceIds += interfaceId
    }

    override fun addRequiredInterface(interfaceId: String) {
        requiredInterfaceIds += interfaceId
    }

    override fun addStereotype(app: KumlStereotypeApplication) {
        stereotypeApplications += app
    }

    /** V1.1.3 — registers an attribute on this component (`attribute("name", "Type") { ... }`). */
    internal fun addAttribute(property: UmlProperty) {
        attributes += property
    }

    /** V1.1.3 — registers an operation on this component (`operation("name") { ... }`). */
    internal fun addOperation(op: UmlOperation) {
        operations += op
    }

    internal fun buildComponent(): UmlComponent {
        val (uses, representation) =
            collaborationUseCollector.build(
                ownerId = id,
                takenIds = takenIds,
                features = ports.map { it.name to it.id } + attributes.map { it.name to it.id },
            )
        return UmlComponent(
            id = id,
            name = name,
            visibility = visibility,
            isFinalSpecialization = isFinalSpecialization,
            isLeaf = isLeaf,
            isAbstract = isAbstract,
            ports = ports.toList(),
            providedInterfaceIds = providedInterfaceIds.toList(),
            requiredInterfaceIds = requiredInterfaceIds.toList(),
            nestedComponents = nestedComponents.toList(),
            attributes = attributes.toList(),
            operations = operations.toList(),
            stereotypes = stereotypes.toList(),
            metadata = layoutHintsBuilder.toMetadata(),
            appliedStereotypes = stereotypeApplications.toList<AppliedStereotype>(),
            templateParameters = templateParameters.toList(),
            collaborationUses = uses,
            representationId = representation,
        )
    }
}
