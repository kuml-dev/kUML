package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateInheritance
import dev.kuml.uml.UmlTemplateParameterKind
import dev.kuml.uml.UmlTemplateable
import dev.kuml.uml.isBoundName

/**
 * Checks added by UML conformance waves 24 and 27 (UML-0040, UML-0049, UML-0041): template parameters on all classifiers and operations.
 * Codes: `KUML-UML-E013` (operation template parameter), `W011` (shadowed parameter), `W012` (binding between different
 * kinds of element), `W013` (bound-name style between non-classes), `W014` (parameters on a nested component),
 * `W015` (own parameter redefines an inherited one), `W016` (same parameter name inherited from different classifiers).
 * A generalization cycle is already reported by the structural check for circular inheritance, so wave 27 adds no code of its own.
 * Takes the ROOT elements of a diagram. Messages name IDs only.
 */
public object TemplateChecks {
    public const val INVALID_OPERATION_TEMPLATE_PARAMETER: String = "KUML-UML-E013"
    public const val TEMPLATE_PARAMETER_SHADOWED: String = "KUML-UML-W011"
    public const val TEMPLATE_BINDING_KIND_MISMATCH: String = "KUML-UML-W012"
    public const val BOUND_NAME_NOT_BETWEEN_CLASSES: String = "KUML-UML-W013"
    public const val TEMPLATE_NOT_DRAWN_ON_NESTED_COMPONENT: String = "KUML-UML-W014"

    public const val TEMPLATE_PARAMETER_REDEFINES_INHERITED: String = "KUML-UML-W015"
    public const val INHERITED_TEMPLATE_PARAMETER_CONFLICT: String = "KUML-UML-W016"

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> =
        operationParameterFindings(elements) +
            shadowedFindings(elements) +
            specializationFindings(elements) +
            bindingFindings(elements) +
            nestedComponentFindings(elements)

    /** E013: an operation template parameter has no constraint, is substitutable, and names an operation of the model. */
    public fun operationParameterFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val operationIds = UmlModelWalk.operationsOf(elements).mapTo(mutableSetOf()) { it.second.id }
        val out = mutableListOf<UmlReferenceFinding>()
        for (owner in UmlModelWalk.templateablesOf(elements)) {
            for (parameter in owner.templateParameters) {
                val problem =
                    when {
                        parameter.kind == UmlTemplateParameterKind.OPERATION && parameter.constrainingClassifierIds.isNotEmpty() ->
                            "an operation template parameter cannot be constrained by a classifier"
                        parameter.kind == UmlTemplateParameterKind.OPERATION && !parameter.allowSubstitutable ->
                            "an operation template parameter is always substitutable"
                        parameter.kind == UmlTemplateParameterKind.OPERATION &&
                            parameter.parameteredElementId != null &&
                            parameter.parameteredElementId !in operationIds ->
                            "'${parameter.parameteredElementId}' is no operation of the model"
                        parameter.kind == UmlTemplateParameterKind.CLASSIFIER && parameter.parameteredElementId != null ->
                            "only an operation template parameter names a parametered element"
                        else -> null
                    } ?: continue
                out +=
                    UmlReferenceFinding(
                        code = INVALID_OPERATION_TEMPLATE_PARAMETER,
                        subjectId = owner.id,
                        message = "Template parameter '${parameter.name}' of '${owner.id}': $problem.",
                        isError = true,
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = out, code = INVALID_OPERATION_TEMPLATE_PARAMETER)
    }

    /** W011: a template parameter of an operation has the name of a parameter of its owner and hides it. */
    public fun shadowedFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val out = mutableListOf<UmlReferenceFinding>()
        val inheritance by lazy { UmlTemplateInheritance(UmlModelWalk.flatten(elements)) }
        for ((owner, operation) in UmlModelWalk.operationsOf(elements)) {
            val template = owner as? UmlTemplateable
            val ownerNames =
                template?.templateParameters?.mapTo(mutableSetOf()) { it.name }.orEmpty() +
                    template?.let { inheritance.of(it.id).inherited.map { p -> p.parameter.name } }.orEmpty()
            if (ownerNames.isEmpty()) continue
            for (parameter in operation.templateParameters.filter { it.name in ownerNames }) {
                out +=
                    UmlReferenceFinding(
                        code = TEMPLATE_PARAMETER_SHADOWED,
                        subjectId = operation.id,
                        message =
                            "Template parameter '${parameter.name}' of operation '${operation.id}' hides the parameter " +
                                "of the same name of '${owner.id}'.",
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = out, code = TEMPLATE_PARAMETER_SHADOWED)
    }

    /**
     * W015: an own parameter has the name of an inherited one and redefines it; W016: two different classifiers pass on a
     * parameter of the same name and nothing redefines it (UML-0041). Takes ROOT elements; messages name IDs only.
     */
    public fun specializationFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val flat = UmlModelWalk.flatten(elements)
        val inheritance = UmlTemplateInheritance(flat)
        val redefines = mutableListOf<UmlReferenceFinding>()
        val conflicts = mutableListOf<UmlReferenceFinding>()
        for (template in flat.filterIsInstance<UmlTemplateable>().filterNot { it is UmlOperation }) {
            val result = inheritance.of(template.id)
            for (name in result.redefined) {
                redefines +=
                    UmlReferenceFinding(
                        code = TEMPLATE_PARAMETER_REDEFINES_INHERITED,
                        subjectId = template.id,
                        message = "Template parameter '$name' of '${template.id}' redefines the inherited parameter of the same name.",
                    )
            }
            for (name in result.conflicts) {
                val sources =
                    result.inherited
                        .filter { it.parameter.name == name }
                        .map { it.declaredById }
                        .distinct()
                conflicts +=
                    UmlReferenceFinding(
                        code = INHERITED_TEMPLATE_PARAMETER_CONFLICT,
                        subjectId = template.id,
                        message =
                            "'${template.id}' inherits the template parameter '$name' from different classifiers " +
                                "(${sources.joinToString(", ") { "'$it'" }}); redefine it to resolve the conflict.",
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = redefines, code = TEMPLATE_PARAMETER_REDEFINES_INHERITED) +
            UmlReferenceChecks.capped(findings = conflicts, code = INHERITED_TEMPLATE_PARAMETER_CONFLICT)
    }

    /** W012: a binding joins elements of different kinds; W013: the bound-name style is drawn between two classes only. */
    public fun bindingFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val byId = all.associateBy { it.id }
        val mismatch = mutableListOf<UmlReferenceFinding>()
        val style = mutableListOf<UmlReferenceFinding>()
        for (binding in all.filterIsInstance<UmlTemplateBinding>()) {
            val bound = byId[binding.boundId] ?: continue
            val template = byId[binding.templateId] ?: continue
            if (bound::class != template::class) {
                mismatch +=
                    UmlReferenceFinding(
                        code = TEMPLATE_BINDING_KIND_MISMATCH,
                        subjectId = binding.id,
                        message = "Binding '${binding.id}' joins '${bound.id}' and '${template.id}', which are different kinds of element.",
                    )
            }
            if (binding.isBoundName() && !(bound is UmlClass && template is UmlClass)) {
                style +=
                    UmlReferenceFinding(
                        code = BOUND_NAME_NOT_BETWEEN_CLASSES,
                        subjectId = binding.id,
                        message =
                            "Binding '${binding.id}' uses the bound-name style, which is drawn between two classes only; " +
                                "it is drawn as a «bind» arrow.",
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = mismatch, code = TEMPLATE_BINDING_KIND_MISMATCH) +
            UmlReferenceChecks.capped(findings = style, code = BOUND_NAME_NOT_BETWEEN_CLASSES)
    }

    /** W014: template parameters of a component nested in another component are kept but not drawn. */
    public fun nestedComponentFindings(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val components = UmlModelWalk.flatten(elements).filterIsInstance<UmlComponent>()
        val nestedIds = mutableSetOf<String>()
        for (component in components) component.nestedComponents.mapTo(nestedIds) { it.id }
        val out =
            components
                .filter { it.id in nestedIds && it.templateParameters.isNotEmpty() }
                .map {
                    UmlReferenceFinding(
                        code = TEMPLATE_NOT_DRAWN_ON_NESTED_COMPONENT,
                        subjectId = it.id,
                        message = "Component '${it.id}' is nested; its template parameters are not drawn.",
                    )
                }
        return UmlReferenceChecks.capped(findings = out, code = TEMPLATE_NOT_DRAWN_ON_NESTED_COMPONENT)
    }
}
