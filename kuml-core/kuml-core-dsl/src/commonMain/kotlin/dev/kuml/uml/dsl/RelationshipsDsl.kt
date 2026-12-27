package dev.kuml.uml.dsl

import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.uml.TEMPLATE_BINDING_STYLE_BOUND_NAME
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.ids.UmlIds

// ── Generalization ────────────────────────────────────────────────────────────

/**
 * Adds a [UmlGeneralization] (inheritance arrow) to this diagram or model root.
 *
 * ```kotlin
 * val animal = classOf("Animal") { isAbstract = true }
 * val dog = classOf("Dog") {}
 * generalization(specific = dog, general = animal)
 * ```
 *
 * @param specificId Qualified ID of the more specific (child) classifier.
 * @param generalId Qualified ID of the more general (parent) classifier.
 * @param label Optional text drawn at the arrow; blank text is ignored.
 * @param isSubstitutable `false` if the specific classifier is not substitutable for the general one; not drawn.
 */
public fun UmlModelScope.generalization(
    specificId: String,
    generalId: String,
    id: String? = null,
    label: String? = null,
    isSubstitutable: Boolean = true,
): UmlGeneralization {
    val relId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.generalization(specificId = specificId, generalId = generalId),
                taken = takenIds,
            )
    takenIds += relId
    val gen =
        UmlGeneralization(
            id = relId,
            specificId = specificId,
            generalId = generalId,
            isSubstitutable = isSubstitutable,
            metadata =
                if (label.isNullOrBlank()) {
                    emptyMap()
                } else {
                    mapOf(LayoutMetaKeys.GENERALIZATION_LABEL to KumlMetaValue.Text(label))
                },
        )
    addRelationship(gen)
    return gen
}

/** Overload — classifiers via builder handles. */
public fun UmlModelScope.generalization(
    specific: UmlClassifier,
    general: UmlClassifier,
    id: String? = null,
    label: String? = null,
    isSubstitutable: Boolean = true,
): UmlGeneralization =
    generalization(specificId = specific.id, generalId = general.id, id = id, label = label, isSubstitutable = isSubstitutable)

// ── Interface Realization ─────────────────────────────────────────────────────

/**
 * Adds a [UmlInterfaceRealization] to this diagram or model root.
 *
 * ```kotlin
 * val iOrderSvc = interfaceOf("IOrderSvc") { … }
 * val orderSvc = classOf("OrderSvc") { … }
 * realization(implementing = orderSvc, iface = iOrderSvc)
 * ```
 *
 * @param implementingId Qualified ID of the implementing class.
 * @param interfaceId Qualified ID of the realized interface.
 */
public fun UmlModelScope.realization(
    implementingId: String,
    interfaceId: String,
    id: String? = null,
): UmlInterfaceRealization {
    val relId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.realization(implementingId = implementingId, interfaceId = interfaceId),
                taken = takenIds,
            )
    takenIds += relId
    val real = UmlInterfaceRealization(id = relId, implementingId = implementingId, interfaceId = interfaceId)
    addRelationship(real)
    return real
}

/** Overload — classifiers via builder handles. */
public fun UmlModelScope.realization(
    implementing: UmlClassifier,
    iface: UmlInterface,
    id: String? = null,
): UmlInterfaceRealization = realization(implementingId = implementing.id, interfaceId = iface.id, id = id)

/**
 * Adds a general [dev.kuml.uml.UmlRealization] between any two elements (UML-0046), for example a component and the
 * class that implements it. A class realizing an interface keeps using the more specific overload above.
 *
 * ```kotlin
 * realization(client = orderClass, supplier = orderComponent)
 * ```
 */
public fun UmlModelScope.realization(
    client: UmlNamedElement,
    supplier: UmlNamedElement,
    id: String? = null,
): dev.kuml.uml.UmlRealization = realizationBetween(clientId = client.id, supplierId = supplier.id, id = id)

/** The general realization of [realization] (client, supplier) with element IDs; used by the DSL printer. */
public fun UmlModelScope.realizationBetween(
    clientId: String,
    supplierId: String,
    id: String? = null,
): dev.kuml.uml.UmlRealization {
    require(clientId != supplierId) { "realization client and supplier must differ" }
    val relId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.generalRealization(clientId = clientId, supplierId = supplierId),
                taken = takenIds,
            )
    takenIds += relId
    val real = dev.kuml.uml.UmlRealization(id = relId, clientId = clientId, supplierId = supplierId)
    addRelationship(real)
    return real
}

// ── Dependency ────────────────────────────────────────────────────────────────

/**
 * Adds a [UmlDependency] to this diagram or model root.
 *
 * ```kotlin
 * dependency(clientId = "Order", supplierId = "OrderStatus")
 * ```
 *
 * @param clientId Qualified ID of the dependent (client) element.
 * @param supplierId Qualified ID of the supplier element.
 * @param name Optional stereotype label (e.g. `"<<use>>"`).
 */
public fun UmlModelScope.dependency(
    clientId: String,
    supplierId: String,
    name: String? = null,
    id: String? = null,
): UmlDependency {
    val depId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.dependency(clientId = clientId, supplierId = supplierId),
                taken = takenIds,
            )
    takenIds += depId
    val dep = UmlDependency(id = depId, clientId = clientId, supplierId = supplierId, name = name)
    addRelationship(dep)
    return dep
}

/** Overload — classifiers via builder handles. */
public fun UmlModelScope.dependency(
    client: UmlClassifier,
    supplier: UmlClassifier,
    name: String? = null,
    id: String? = null,
): UmlDependency = dependency(clientId = client.id, supplierId = supplier.id, name = name, id = id)

// ── Template binding (UML-0003) ───────────────────────────────────────────────

/**
 * Adds a `«bind»` relationship from a bound element to a template class.
 *
 * ```kotlin
 * templateBinding(boundId = "IntBox", templateId = "Box", substitutions = listOf("E" to "Int"))
 * ```
 *
 * @param boundId Qualified ID of the bound element.
 * @param templateId Qualified ID of the template class.
 * @param substitutions Pairs of formal parameter name and actual type name.
 * @param id Optional explicit ID override.
 * @param style [TemplateBindingStyle.ARROW] (default) draws a `«bind»` arrow; [TemplateBindingStyle.BOUND_NAME]
 *   draws no arrow and titles the bound class `Template<T -> Actual>` instead (UML-0027). It needs substitutions
 *   and at most one such binding per bound class; the model keeps the binding either way.
 */
public fun UmlModelScope.templateBinding(
    boundId: String,
    templateId: String,
    substitutions: List<Pair<String, String>> = emptyList(),
    id: String? = null,
    style: TemplateBindingStyle = TemplateBindingStyle.ARROW,
): UmlTemplateBinding {
    val bindingId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.templateBinding(boundId = boundId, templateId = templateId),
                taken = takenIds,
            )
    takenIds += bindingId
    val binding =
        UmlTemplateBinding(
            id = bindingId,
            boundId = boundId,
            templateId = templateId,
            substitutions = substitutions.map { UmlTemplateSubstitution(formal = it.first, actual = it.second) },
            metadata =
                if (style == TemplateBindingStyle.BOUND_NAME) {
                    mapOf(LayoutMetaKeys.TEMPLATE_BINDING_STYLE to KumlMetaValue.Text(TEMPLATE_BINDING_STYLE_BOUND_NAME))
                } else {
                    emptyMap()
                },
        )
    addRelationship(binding)
    return binding
}

/** Overload — classifiers via builder handles. */
public fun UmlModelScope.templateBinding(
    bound: UmlClassifier,
    template: UmlClassifier,
    vararg substitutions: Pair<String, String>,
    id: String? = null,
    style: TemplateBindingStyle = TemplateBindingStyle.ARROW,
): UmlTemplateBinding =
    templateBinding(
        boundId = bound.id,
        templateId = template.id,
        substitutions = substitutions.toList(),
        id = id,
        style = style,
    )

/** How a template binding is drawn (UML-0027). */
public enum class TemplateBindingStyle {
    /** A dashed `«bind»` arrow from the bound class to the template (the default). */
    ARROW,

    /** No arrow: the bound class is titled `Template<T -> Actual>`; its own name is not drawn. */
    BOUND_NAME,
}

/**
 * Adds a substitution (UML-0017): [clientId] can be used wherever [supplierId] is expected. Drawn as a
 * dashed line with an open arrowhead from client to supplier, labelled `«substitute»`.
 *
 * ```kotlin
 * substitution(client = resizableWindow, supplier = window)
 * ```
 *
 * @throws IllegalArgumentException if client and supplier are the same element.
 */
public fun UmlModelScope.substitution(
    clientId: String,
    supplierId: String,
    id: String? = null,
): UmlSubstitution {
    require(clientId != supplierId) { "substitution client and supplier must differ" }
    val substitutionId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.substitution(clientId = clientId, supplierId = supplierId),
                taken = takenIds,
            )
    takenIds += substitutionId
    val substitution = UmlSubstitution(id = substitutionId, clientId = clientId, supplierId = supplierId)
    addRelationship(substitution)
    return substitution
}

/** Overload — classifiers via builder handles. */
public fun UmlModelScope.substitution(
    client: UmlClassifier,
    supplier: UmlClassifier,
    id: String? = null,
): UmlSubstitution = substitution(clientId = client.id, supplierId = supplier.id, id = id)
