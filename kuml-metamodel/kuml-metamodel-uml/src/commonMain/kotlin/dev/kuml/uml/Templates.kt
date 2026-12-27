package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A formal parameter of a template class (UML-0003, UML 2.5.1 chapter 9.3).
 *
 * @property name Name of the parameter, e.g. `E`.
 * @property parameterType Type of the parameter itself, drawn `name : type` (UML-0025), e.g. `k : LiteralInteger = 10`.
 * @property constrainingType Constraining classifier an actual must conform to, drawn `name > type`;
 *   for the parameter's own type use [parameterType]. Free text.
 * @property default Name of the actual used when a binding gives none; free text.
 * @property allowSubstitutable `false` if an actual must be the constraining classifier itself and not a specialization
 *   of it (UML-0042, `ClassifierTemplateParameter.allowSubstitutable`); not drawn.
 * @property constrainingClassifierIds IDs of the classifiers an actual must conform to (UML-0042). The DSL also writes
 *   their names into [constrainingType], which is the text that is drawn; the IDs are the reference.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlTemplateParameter(
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parameterType: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val constrainingType: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val default: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val allowSubstitutable: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val constrainingClassifierIds: List<String> = emptyList(),
    /** [UmlTemplateParameterKind.CLASSIFIER] (default) or [UmlTemplateParameterKind.OPERATION] (UML-0049). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val kind: UmlTemplateParameterKind = UmlTemplateParameterKind.CLASSIFIER,
    /** ID of the operation this parameter stands for ([UmlTemplateParameterKind.OPERATION] only); checked by validation. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parameteredElementId: String? = null,
)

/** The kind of element a [UmlTemplateParameter] stands for (UML-0040, UML-0049). */
@Serializable
public enum class UmlTemplateParameterKind { CLASSIFIER, OPERATION }

/**
 * An element that can own formal template parameters (UML 2.5.1 chapter 9.3, `TemplateableElement`):
 * class, interface, data type, enumeration, component, association class and operation.
 *
 * Actor, use case and collaboration cannot be templates.
 */
public sealed interface UmlTemplateable : UmlNamedElement {
    /** The formal template parameters; an element with parameters is a template. */
    public val templateParameters: List<UmlTemplateParameter>
}

/** Replaces the formal template parameter [formal] by [actual]. Both are names. */
@Serializable
public data class UmlTemplateSubstitution(
    val formal: String,
    val actual: String,
)

/**
 * `«bind»` relationship from a bound element to a template (UML-0003), drawn as a dashed arrow
 * from [boundId] to [templateId].
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlTemplateBinding(
    override val id: String,
    val boundId: String,
    val templateId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val substitutions: List<UmlTemplateSubstitution> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : UmlRelationship

/**
 * `E`, `k : Integer`, `E > Number`, `E = Int` or `k : Integer > Number = 10`.
 * The only text function for a template parameter, shared by size provider and renderers.
 */
public fun UmlTemplateParameter.displayText(): String {
    val own =
        parameterType?.takeIf { it.isNotBlank() }?.let { " : $it" }
            ?: if (kind == UmlTemplateParameterKind.OPERATION) " : Operation" else ""
    val constraint = constrainingType?.takeIf { it.isNotBlank() }?.let { " > $it" }.orEmpty()
    val fallback = default?.takeIf { it.isNotBlank() }?.let { " = $it" }.orEmpty()
    return "$name$own$constraint$fallback"
}

/** The element name, followed by `<…>` with the template parameters if there are any. */
public fun UmlTemplateable.templateDisplayName(): String =
    if (templateParameters.isEmpty()) {
        name
    } else {
        "$name<${templateParameters.joinToString(", ") { it.displayText() }}>"
    }

/** `<T > Comparable, U>` after the name of an operation with template parameters, else empty (UML-0049). */
public fun UmlOperation.templateSuffix(): String =
    if (templateParameters.isEmpty()) "" else templateParameters.joinToString(", ", prefix = "<", postfix = ">") { it.displayText() }

/** The substitutions as `<E -> Int, K -> String>`; shared by the edge label and the bound-name title. */
public fun UmlTemplateBinding.expressionText(): String =
    substitutions.joinToString(", ", prefix = "<", postfix = ">") { "${it.formal} -> ${it.actual}" }

/** The lines of the edge label: `«bind»` and, with substitutions, `<E -> Int, K -> String>`. */
public fun UmlTemplateBinding.labelLines(): List<String> =
    if (substitutions.isEmpty()) {
        listOf("«bind»")
    } else {
        listOf("«bind»", expressionText())
    }

/** Style value of [LayoutMetaKeys.TEMPLATE_BINDING_STYLE] that draws the binding as the bound class's title (UML-0027). */
public const val TEMPLATE_BINDING_STYLE_BOUND_NAME: String = "boundName"

/** `true` if the binding is drawn as the title `Template<T -> Actual>` of the bound class instead of a `«bind»` arrow. */
public fun UmlTemplateBinding.isBoundName(): Boolean =
    (metadata[LayoutMetaKeys.TEMPLATE_BINDING_STYLE] as? KumlMetaValue.Text)?.value == TEMPLATE_BINDING_STYLE_BOUND_NAME

/**
 * Title of the bound class in the bound-name style: `Store<T -> Item>`, or `Name : Store<T -> Item>` when the bound class
 * has a name of its own (UML-0037). A blank [boundName] keeps the short form.
 */
public fun UmlTemplateBinding.boundNameTitle(
    template: UmlClass,
    boundName: String = "",
): String {
    val own =
        boundName
            .take(MAX_BOUND_NAME_CHARS)
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .trim()
    val title = "${template.name}${expressionText()}"
    return if (own.isEmpty()) title else "$own : $title"
}

/** Longest own name of a bound class that appears in its title (UML-0037). */
public const val MAX_BOUND_NAME_CHARS: Int = 120

/** `true` if the class draws its parts side by side ([LayoutMetaKeys.PARTS_LAYOUT] is `row`; UML-0034). */
public fun UmlClass.hasRowParts(): Boolean = (metadata[LayoutMetaKeys.PARTS_LAYOUT] as? KumlMetaValue.Text)?.value == PARTS_LAYOUT_ROW

/** Value of [LayoutMetaKeys.PARTS_LAYOUT] that draws the parts of a class side by side. */
public const val PARTS_LAYOUT_ROW: String = "row"
