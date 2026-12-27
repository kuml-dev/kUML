package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateParameterKind

/**
 * Scope of an element that can declare formal template parameters (UML-0003, UML-0040, UML-0049): class, interface,
 * enumeration, component, association class and operation. A data type is a class with the stereotype «dataType».
 */
@KumlDsl
public interface UmlTemplateScope {
    /** Stores a built parameter; the builder keeps the list. */
    public fun addTemplateParameter(parameter: UmlTemplateParameter)

    /**
     * Declares a formal template parameter (UML-0003); the element is then drawn with a dashed parameter box.
     * Duplicate names are reported by validation.
     *
     * ```kotlin
     * classOf(name = "Box") { templateParameter(name = "E", type = "Comparable") }
     * ```
     *
     * @param name Parameter name.
     * @param type Optional constraining classifier, drawn as `name > type`; for the parameter's own
     *   type use [parameterType] (`name : type`).
     * @param default Optional default, shown as `name = default`.
     * @param parameterType Optional type of the parameter itself, drawn as `name : parameterType` (UML-0025).
     * @param constrainedBy Classifiers an actual must conform to (UML-0042). Their names are drawn as `name > A, B`
     *   unless [type] gives a text of its own.
     * @param allowSubstitutable `false` if an actual must be the constraining classifier itself (UML-0042).
     */
    public fun templateParameter(
        name: String,
        type: String? = null,
        default: String? = null,
        parameterType: String? = null,
        constrainedBy: List<UmlClassifier> = emptyList(),
        allowSubstitutable: Boolean = true,
    ): UmlTemplateParameter =
        templateParameter(
            name = name,
            type = type,
            default = default,
            parameterType = parameterType,
            constrainedByIds = constrainedBy.map { it.id },
            constrainedByNames = constrainedBy.map { it.name },
            allowSubstitutable = allowSubstitutable,
        )

    /** Overload with IDs, used by the DSL printer; [constrainedByNames] feeds the drawn text and may be empty. */
    public fun templateParameter(
        name: String,
        type: String? = null,
        default: String? = null,
        parameterType: String? = null,
        constrainedByIds: List<String>,
        constrainedByNames: List<String> = emptyList(),
        allowSubstitutable: Boolean = true,
    ): UmlTemplateParameter {
        val parameter =
            UmlTemplateParameter(
                name = name,
                parameterType = parameterType,
                constrainingType = type ?: constrainedByNames.filter { it.isNotBlank() }.joinToString(", ").ifEmpty { null },
                default = default,
                allowSubstitutable = allowSubstitutable,
                constrainingClassifierIds = constrainedByIds,
            )
        addTemplateParameter(parameter)
        return parameter
    }

    /**
     * Declares a template parameter that stands for an operation (UML-0049, `OperationTemplateParameter`). It has no
     * constraining classifier; the specification allows none.
     *
     * @param name Parameter name.
     * @param parameteredElementId ID of the operation the parameter stands for; without it the parameter owns its
     *   own operation of that name in the exported XMI.
     * @param default Optional default, shown as `name = default`.
     * @param parameterType Optional text after the name, drawn as `name : parameterType`; without it `name : Operation`.
     */
    public fun operationTemplateParameter(
        name: String,
        parameteredElementId: String? = null,
        default: String? = null,
        parameterType: String? = null,
    ): UmlTemplateParameter {
        val parameter =
            UmlTemplateParameter(
                name = name,
                parameterType = parameterType,
                default = default,
                kind = UmlTemplateParameterKind.OPERATION,
                parameteredElementId = parameteredElementId,
            )
        addTemplateParameter(parameter)
        return parameter
    }
}
