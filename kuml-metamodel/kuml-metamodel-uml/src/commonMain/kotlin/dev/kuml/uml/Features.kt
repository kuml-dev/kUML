package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

// ── Property (Attribute) ──────────────────────────────────────────────────────

/**
 * A UML property — structural feature of a [UmlClassifier].
 *
 * Used for attributes of classes, interfaces, and association ends.
 *
 * @property type Type reference for this property.
 * @property multiplicity Multiplicity of this property (default: exactly one).
 * @property defaultValue String representation of the default value expression, if any.
 * @property isStatic `true` if this is a class-scope (static) feature.
 * @property isReadOnly `true` if the property value may not be changed after initialisation.
 * @property isDerived `true` if the value is derived from other information; shown as `/name`.
 * @property redefinedProperty Name of the inherited property this one redefines; free text, not resolved.
 *   Shown as `{redefines x}`.
 * @property isDerivedUnion `true` for a derived union (UML-0052); requires [isDerived] and [isReadOnly]. Shown as `union`.
 * @property isID `true` if the property is part of the identity of its owner. Shown as `id`.
 * @property isOrdered `true` if the values are ordered. Shown as `ordered`.
 * @property isUnique `false` if the values may repeat. Shown as `nonunique`.
 * @property subsettedProperties Names of the properties this one subsets; free text, not resolved. Shown as `subsets x`.
 * @property isLeaf `true` if the property may not be redefined; not drawn.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlProperty(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PRIVATE,
    val type: UmlTypeRef,
    val multiplicity: Multiplicity = Multiplicity(),
    val defaultValue: String? = null,
    val isStatic: Boolean = false,
    val isReadOnly: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDerived: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedProperty: String? = null,
    /** ID of the redefined property (UML-0044); [redefinedProperty] stays the drawn text. Checked by validation. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedPropertyId: String? = null,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDerivedUnion: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isID: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isOrdered: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isUnique: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val subsettedProperties: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isLeaf: Boolean = false,
) : UmlNamedElement,
    Stereotypable

// ── Operation ─────────────────────────────────────────────────────────────────

/**
 * A UML operation — behavioural feature of a [UmlClassifier].
 *
 * @property parameters Owned parameters (including the return parameter if present).
 *   Use [ParameterDirection.RETURN] for the return value.
 * @property returnType Convenience shorthand for the return type.
 *   Takes precedence over a [ParameterDirection.RETURN] parameter for display purposes.
 * @property isAbstract `true` if this operation has no implementation.
 * @property isStatic `true` if this is a class-scope (static) operation.
 * @property isLeaf `true` if the operation may not be redefined; not drawn.
 * @property isQuery `true` if the operation does not change the state (UML-0048). Shown as `query`.
 * @property raisedExceptions Types of the exceptions the operation may raise.
 * @property redefinedOperations Names of the inherited operations this one redefines; free text, not resolved.
 *   Shown as `redefines x`.
 * @property concurrency Call concurrency kind; not drawn.
 * @property parameterSets Groups of parameters that are used together (UML-0050); drawn as `{parameterSets: …}` under the operation.
 * @property methodIds IDs of the behaviors (state machines or interactions) that implement the operation
 *   (UML-0048); drawn as `{method: …}` under the operation (UML-0050). Checked by validation.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlOperation(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val parameters: List<UmlParameter> = emptyList(),
    val returnType: UmlTypeRef? = null,
    val isAbstract: Boolean = false,
    val isStatic: Boolean = false,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isLeaf: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isQuery: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val raisedExceptions: List<UmlTypeRef> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedOperations: List<String> = emptyList(),
    /** IDs of the redefined operations (UML-0044); [redefinedOperations] stays the drawn text. Checked by validation. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedOperationIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val concurrency: CallConcurrencyKind = CallConcurrencyKind.SEQUENTIAL,
    /** Formal template parameters of the operation (UML-0049); drawn as `name<T > Comparable>(...)`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val templateParameters: List<UmlTemplateParameter> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parameterSets: List<UmlParameterSet> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val methodIds: List<String> = emptyList(),
) : UmlNamedElement,
    UmlTemplateable,
    Stereotypable

/**
 * A set of parameters of one [UmlOperation] that are used together (UML-0050). Drawn by the operation that owns it, see [operationDetailLines].
 *
 * @property parameterIds IDs of the parameters of the owning operation that belong to the set.
 * @property conditions Conditions on the set as free text (OCL or natural language); never evaluated.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlParameterSet(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val parameterIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val conditions: List<String> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable

// ── Parameter ─────────────────────────────────────────────────────────────────

/** Direction of a [UmlParameter]. */
public enum class ParameterDirection { IN, OUT, INOUT, RETURN }

/** Call concurrency of a [UmlOperation] (UML-0048). */
public enum class CallConcurrencyKind { SEQUENTIAL, GUARDED, CONCURRENT }

/** Effect of an operation on the value of a [UmlParameter] (UML-0050). */
public enum class ParameterEffectKind { CREATE, READ, UPDATE, DELETE }

/**
 * A parameter of a [UmlOperation].
 *
 * @property type Type of this parameter.
 * @property direction In/out direction (default: [ParameterDirection.IN]).
 * @property defaultValue Default value expression as a string, if any.
 * @property multiplicity Multiplicity of the parameter (default: exactly one); shown when not `1..1`.
 * @property isOrdered `true` if the values are ordered. Shown as `ordered`.
 * @property isUnique `false` if the values may repeat. Shown as `nonunique`.
 * @property effect Effect on the parameter value (UML-0050); not drawn.
 * @property isException `true` if the parameter carries an exception. Shown as `exception`.
 * @property isStream `true` if the parameter is a stream. Shown as `stream`.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlParameter(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val type: UmlTypeRef,
    val direction: ParameterDirection = ParameterDirection.IN,
    val defaultValue: String? = null,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val multiplicity: Multiplicity = Multiplicity(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isOrdered: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isUnique: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val effect: ParameterEffectKind? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isException: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isStream: Boolean = false,
) : UmlNamedElement,
    Stereotypable

// ── Constraint ────────────────────────────────────────────────────────────────

/**
 * The OCL contextual constraint stereotype (V3.2.22) — mirrors the standard
 * OCL keywords `inv:`/`def:`/`pre:`/`post:`/`body:` that precede a constraint
 * body in concrete OCL syntax.
 *
 * @property Invariant `inv:` — a classifier-scoped invariant (the pre-V3.2.22
 *   default; must hold for every instance of the classifier at all times).
 * @property Definition `def:` — a reusable named helper (attribute/operation)
 *   declared in the classifier scope and referenceable from later constraints,
 *   rather than an assertion in itself.
 * @property Precondition `pre:` — an operation entry condition. Requires
 *   [UmlConstraint.contextOperation] to name the constrained operation.
 * @property Postcondition `post:` — an operation exit condition. May reference
 *   `result` (the operation's return value) and `expr@pre` (pre-state
 *   snapshots). Requires [UmlConstraint.contextOperation].
 * @property Body `body:` — a full operation definition via its return-value
 *   expression (`result = ...`). May reference `result`. Requires
 *   [UmlConstraint.contextOperation].
 */
@Serializable
public enum class UmlConstraintKind { Invariant, Definition, Precondition, Postcondition, Body }

/**
 * A structural placeholder for a UML constraint (OCL or other language).
 *
 * Interpretation of the constraint [body] is deferred to Phase 2
 * (`kuml-core-ocl`). In Phase 1 the body is stored as a raw string.
 *
 * @property body The constraint expression (e.g. an OCL invariant).
 * @property language Constraint language identifier (default: `"OCL"`).
 * @property kind The OCL contextual stereotype (V3.2.22); defaults to
 *   [UmlConstraintKind.Invariant] to preserve pre-V3.2.22 semantics for
 *   existing constraints.
 * @property contextOperation Name of the [UmlOperation] this constraint is
 *   scoped to, required for [UmlConstraintKind.Precondition],
 *   [UmlConstraintKind.Postcondition], and [UmlConstraintKind.Body] (validated
 *   by `kuml-core-ocl`'s `OclValidator`); `null` for
 *   [UmlConstraintKind.Invariant] and [UmlConstraintKind.Definition], which
 *   are classifier-scoped rather than operation-scoped.
 */
@Serializable
public data class UmlConstraint(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val body: String,
    val language: String = "OCL",
    val kind: UmlConstraintKind = UmlConstraintKind.Invariant,
    val contextOperation: String? = null,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : UmlNamedElement

// ── Display formatting (shared by all renderers + size estimation) ────────────

/** UML visibility symbol: `+` public, `-` private, `#` protected, `~` package, empty for unspecified. */
public fun Visibility.displaySymbol(): String =
    when (this) {
        Visibility.PUBLIC -> "+"
        Visibility.PRIVATE -> "-"
        Visibility.PROTECTED -> "#"
        Visibility.PACKAGE -> "~"
        Visibility.UNSPECIFIED -> ""
    }

/**
 * The single-line display form of a property:
 * `[vis ][/]name[: Type][ [mult]][ = default][ {readOnly, union, subsets a, redefines x, ordered, nonunique, id}]`.
 *
 * - the visibility symbol is omitted when [showVisibility] is `false`;
 * - `: Type` is omitted when the type name is blank;
 * - the multiplicity is omitted when it is exactly `1..1`;
 * - the default is rendered verbatim (no quoting, no truncation);
 * - a derived property has `/` before its name;
 * - the modifiers `readOnly`, `union`, `subsets a`, `redefines x`, `ordered`, `nonunique` and `id` share one pair of braces.
 *
 * Static properties are shown underlined by the renderers via [UmlProperty.isStatic];
 * the text itself is unchanged.
 *
 * All renderers and the box-width estimator MUST use this function so that the
 * measured width and the drawn text cannot drift apart.
 */
public fun UmlProperty.displayLine(showVisibility: Boolean = true): String =
    buildString {
        if (showVisibility) visibility.displaySymbol().takeIf { it.isNotEmpty() }?.let { append(it).append(' ') }
        if (isDerived) append('/')
        append(name)
        if (type.name.isNotBlank()) append(": ").append(type.name)
        multiplicityLabel(multiplicity = multiplicity, explicit = false)?.let { append(" [").append(it).append(']') }
        if (defaultValue != null) append(" = ").append(defaultValue)
        val modifiers =
            listOfNotNull("readOnly".takeIf { isReadOnly }, "union".takeIf { isDerivedUnion }) +
                subsettedProperties.map { "subsets $it" } +
                listOfNotNull(
                    redefinedProperty?.let { "redefines $it" },
                    "ordered".takeIf { isOrdered },
                    "nonunique".takeIf { !isUnique },
                    "id".takeIf { isID },
                )
        if (modifiers.isNotEmpty()) modifiers.joinTo(this, separator = ", ", prefix = " {", postfix = "}")
    }

/**
 * The single-line display form of an operation: `[vis ]name(p1, p2)[: Return][ {query, redefines x}]`.
 * Parameters with direction [ParameterDirection.RETURN] are not listed; a blank
 * return type name is omitted. [formatParameter] lets a renderer decorate each
 * parameter (e.g. with stereotype prefixes); the default is [signatureLine], which writes the direction `out`/`inout`.
 */
public fun UmlOperation.displayLine(
    showVisibility: Boolean = true,
    formatParameter: (UmlParameter) -> String = UmlParameter::signatureLine,
): String =
    buildString {
        if (showVisibility) visibility.displaySymbol().takeIf { it.isNotEmpty() }?.let { append(it).append(' ') }
        append(name)
        append(templateSuffix())
        parameters
            .filter { it.direction != ParameterDirection.RETURN }
            .joinTo(this, separator = ", ", prefix = "(", postfix = ")") { formatParameter(it) }
        returnType?.name?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
        val modifiers = listOfNotNull("query".takeIf { isQuery }) + redefinedOperations.map { "redefines $it" }
        if (modifiers.isNotEmpty()) modifiers.joinTo(this, separator = ", ", prefix = " {", postfix = "}")
    }

/** The most parameter sets [operationDetailLines] lists before it cuts the line with `… (+n)`. */
public const val MAX_DETAIL_PARAMETER_SETS: Int = 8

/**
 * The extra lines a class box shows under an operation (UML-0050): `{parameterSets: a(x, y) | b(z)}` when the
 * operation has parameter sets, then `{method: A, B}` when behaviors implement it. Plain text; the renderer picks the
 * look. Parameter names come from [UmlOperation.parameters] (the id when no parameter carries it); conditions are
 * not shown. At most [MAX_DETAIL_PARAMETER_SETS] sets are listed, the rest is `… (+n)`; methods are never cut.
 *
 * @param behaviorName Resolves a behavior id to its name; `null` keeps the id.
 */
public fun UmlOperation.operationDetailLines(behaviorName: (String) -> String? = { null }): List<String> {
    val lines = mutableListOf<String>()
    if (parameterSets.isNotEmpty()) {
        val nameOf = parameters.associate { it.id to it.name }
        val shown =
            parameterSets.take(MAX_DETAIL_PARAMETER_SETS).joinToString(" | ") { set ->
                set.name + set.parameterIds.joinToString(", ", prefix = "(", postfix = ")") { nameOf[it] ?: it }
            }
        val rest = parameterSets.size - MAX_DETAIL_PARAMETER_SETS
        lines += "{parameterSets: $shown${if (rest > 0) " | … (+$rest)" else ""}}"
    }
    if (methodIds.isNotEmpty()) {
        lines += "{method: ${methodIds.joinToString(", ") { behaviorName(it)?.takeIf(String::isNotBlank) ?: it }}}"
    }
    return lines
}

/**
 * Resolves the id of a behavior to its name from [elements] (the elements of a diagram, one level deep), for
 * [operationDetailLines]. An id nothing carries resolves to `null`, so the caller keeps the id.
 */
public fun behaviorNameResolver(elements: Iterable<Any>): (String) -> String? {
    val names = elements.filterIsInstance<UmlNamedElement>().filter { it.name.isNotBlank() }.associate { it.id to it.name }
    return { id -> names[id] }
}

/** The display form of a parameter: `name[: Type][ [mult]][ = default][ {ordered, nonunique, stream, exception}]`. */
public fun UmlParameter.displayLine(): String =
    buildString {
        append(name)
        if (type.name.isNotBlank()) append(": ").append(type.name)
        multiplicityLabel(multiplicity = multiplicity, explicit = false)?.let { append(" [").append(it).append(']') }
        if (defaultValue != null) append(" = ").append(defaultValue)
        val modifiers =
            listOfNotNull(
                "ordered".takeIf { isOrdered },
                "nonunique".takeIf { !isUnique },
                "stream".takeIf { isStream },
                "exception".takeIf { isException },
            )
        if (modifiers.isNotEmpty()) modifiers.joinTo(this, separator = ", ", prefix = " {", postfix = "}")
    }

/**
 * The form of a parameter inside an operation signature: [displayLine] with `out ` or `inout ` before the name
 * (UML 2.5.1 9.6.4). The direction `in` is the default and is not written.
 */
public fun UmlParameter.signatureLine(): String =
    when (direction) {
        ParameterDirection.OUT -> "out " + displayLine()
        ParameterDirection.INOUT -> "inout " + displayLine()
        ParameterDirection.IN, ParameterDirection.RETURN -> displayLine()
    }
