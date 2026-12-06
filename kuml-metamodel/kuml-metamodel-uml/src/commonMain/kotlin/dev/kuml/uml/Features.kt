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
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class UmlProperty(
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
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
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
 */
@Serializable
data class UmlOperation(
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
) : UmlNamedElement,
    Stereotypable

// ── Parameter ─────────────────────────────────────────────────────────────────

/** Direction of a [UmlParameter]. */
enum class ParameterDirection { IN, OUT, INOUT, RETURN }

/**
 * A parameter of a [UmlOperation].
 *
 * @property type Type of this parameter.
 * @property direction In/out direction (default: [ParameterDirection.IN]).
 * @property defaultValue Default value expression as a string, if any.
 */
@Serializable
data class UmlParameter(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val type: UmlTypeRef,
    val direction: ParameterDirection = ParameterDirection.IN,
    val defaultValue: String? = null,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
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
enum class UmlConstraintKind { Invariant, Definition, Precondition, Postcondition, Body }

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
data class UmlConstraint(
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
fun Visibility.displaySymbol(): String =
    when (this) {
        Visibility.PUBLIC -> "+"
        Visibility.PRIVATE -> "-"
        Visibility.PROTECTED -> "#"
        Visibility.PACKAGE -> "~"
        Visibility.UNSPECIFIED -> ""
    }

/**
 * The single-line display form of a property:
 * `[vis ][/]name[: Type][ [mult]][ = default][ {readOnly, redefines x}]`.
 *
 * - the visibility symbol is omitted when [showVisibility] is `false`;
 * - `: Type` is omitted when the type name is blank;
 * - the multiplicity is omitted when it is exactly `1..1`;
 * - the default is rendered verbatim (no quoting, no truncation);
 * - a derived property has `/` before its name;
 * - `readOnly` and `redefines x` share one pair of braces.
 *
 * Static properties are shown underlined by the renderers via [UmlProperty.isStatic];
 * the text itself is unchanged.
 *
 * All renderers and the box-width estimator MUST use this function so that the
 * measured width and the drawn text cannot drift apart.
 */
fun UmlProperty.displayLine(showVisibility: Boolean = true): String =
    buildString {
        if (showVisibility) visibility.displaySymbol().takeIf { it.isNotEmpty() }?.let { append(it).append(' ') }
        if (isDerived) append('/')
        append(name)
        if (type.name.isNotBlank()) append(": ").append(type.name)
        multiplicityLabel(multiplicity = multiplicity, explicit = false)?.let { append(" [").append(it).append(']') }
        if (defaultValue != null) append(" = ").append(defaultValue)
        val modifiers = listOfNotNull("readOnly".takeIf { isReadOnly }, redefinedProperty?.let { "redefines $it" })
        if (modifiers.isNotEmpty()) modifiers.joinTo(this, separator = ", ", prefix = " {", postfix = "}")
    }

/**
 * The single-line display form of an operation: `[vis ]name(p1, p2)[: Return]`.
 * Parameters with direction [ParameterDirection.RETURN] are not listed; a blank
 * return type name is omitted. [formatParameter] lets a renderer decorate each
 * parameter (e.g. with stereotype prefixes).
 */
fun UmlOperation.displayLine(
    showVisibility: Boolean = true,
    formatParameter: (UmlParameter) -> String = UmlParameter::displayLine,
): String =
    buildString {
        if (showVisibility) visibility.displaySymbol().takeIf { it.isNotEmpty() }?.let { append(it).append(' ') }
        append(name)
        parameters
            .filter { it.direction != ParameterDirection.RETURN }
            .joinTo(this, separator = ", ", prefix = "(", postfix = ")") { formatParameter(it) }
        returnType?.name?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
    }

/** The display form of a parameter: `name[: Type]`. */
fun UmlParameter.displayLine(): String = if (type.name.isNotBlank()) "$name: ${type.name}" else name
