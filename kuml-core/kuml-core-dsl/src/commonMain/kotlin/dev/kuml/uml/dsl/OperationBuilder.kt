package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.model.KumlElement
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterSet
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

/** Internal data collected for one parameter before the operation ID is known. */
internal data class ParameterSpec(
    val name: String,
    val type: UmlTypeRef,
    val direction: ParameterDirection,
    val defaultValue: String?,
    val appliedStereotypes: List<KumlStereotypeApplication> = emptyList(),
    val multiplicity: Multiplicity = Multiplicity(),
    val isOrdered: Boolean = false,
    val isUnique: Boolean = true,
    val effect: ParameterEffectKind? = null,
    val isException: Boolean = false,
    val isStream: Boolean = false,
)

// ── ParameterBuilder ──────────────────────────────────────────────────────────

/**
 * Builder for a single [UmlParameter] inside an [OperationBuilder] body.
 *
 * Do not instantiate directly — use the [parameter] extension function inside
 * an [OperationBuilder] block.
 */
@KumlDsl
class ParameterBuilder internal constructor(
    private val name: String,
    private val type: UmlTypeRef,
    override val container: UmlContainerScope,
) : UmlElementScope {
    override val metaclass: UmlMetaclass = UmlMetaclass.Parameter

    var direction: ParameterDirection = ParameterDirection.IN
    var defaultValue: String? = null

    /** Multiplicity of the parameter; shown in brackets when not `1..1`. */
    var multiplicity: Multiplicity = Multiplicity()

    /** Ordered values, shown as `ordered`. */
    var isOrdered: Boolean = false

    /** `false` for repeatable values, shown as `nonunique`. */
    var isUnique: Boolean = true

    /** Effect on the parameter value (UML-0050); not drawn. */
    var effect: ParameterEffectKind? = null

    /** Parameter carries an exception, shown as `exception`; checked by validation. */
    var isException: Boolean = false

    /** Stream parameter, shown as `stream`. */
    var isStream: Boolean = false

    private val appliedStereotypes = mutableListOf<KumlStereotypeApplication>()

    override fun addStereotype(app: KumlStereotypeApplication) {
        appliedStereotypes += app
    }

    internal fun build(): ParameterSpec =
        ParameterSpec(
            name = name,
            type = type,
            direction = direction,
            defaultValue = defaultValue,
            appliedStereotypes = appliedStereotypes.toList(),
            multiplicity = multiplicity,
            isOrdered = isOrdered,
            isUnique = isUnique,
            effect = effect,
            isException = isException,
            isStream = isStream,
        )
}

/**
 * Builder for a [UmlOperation].
 *
 * Do not instantiate directly — use the [operation] extension function on a
 * [UmlClassifierScope].
 */
@KumlDsl
class OperationBuilder internal constructor(
    private val name: String,
    private val ownerId: String,
    private val takenIds: MutableSet<String>,
    private val explicitId: String?,
    override val container: UmlContainerScope,
) : UmlElementScope,
    UmlTemplateScope {
    override val metaclass: UmlMetaclass = UmlMetaclass.Operation

    private val templateParameters = mutableListOf<UmlTemplateParameter>()

    override fun addTemplateParameter(parameter: UmlTemplateParameter) {
        templateParameters += parameter
    }

    var visibility: Visibility = Visibility.PUBLIC
    var returnType: UmlTypeRef? = null
    var isAbstract: Boolean = false
    var isStatic: Boolean = false

    /** The operation may not be redefined; not drawn. */
    var isLeaf: Boolean = false

    /** The operation does not change the state (UML-0048), shown as `query`. */
    var isQuery: Boolean = false

    /** Names of the exception types the operation may raise (UML-0048); not drawn. */
    var raisedExceptions: List<String> = emptyList()

    /** Names of the inherited operations this one redefines, shown as `redefines x`; free text, trimmed, none blank. */
    var redefines: List<String> = emptyList()

    /** The redefined operations as references (UML-0044); their names are drawn unless [redefines] is set. */
    var redefinesOperations: List<UmlOperation> = emptyList()

    /** Call concurrency; not drawn. */
    var concurrency: CallConcurrencyKind = CallConcurrencyKind.SEQUENTIAL

    /** IDs of the behaviors that implement the operation (UML-0048); drawn as `{method: …}` under the operation (UML-0050); checked by validation. */
    var methodIds: List<String> = emptyList()

    /** The behaviors (state machines or interactions) that implement the operation, as handles; adds to [methodIds]. */
    var method: List<KumlElement> = emptyList()

    private val parameterSets = mutableListOf<ParameterSetSpec>()

    /**
     * Declares a parameter set (UML-0050), naming its parameters. A name that no parameter of the operation carries
     * is kept as given, so validation reports it instead of the DSL failing. Drawn as `{parameterSets: …}` under the operation.
     */
    fun parameterSet(
        name: String,
        vararg parameterNames: String,
        conditions: List<String> = emptyList(),
    ) {
        parameterSets += ParameterSetSpec(name = name, parameterNames = parameterNames.toList(), conditions = conditions)
    }

    val stereotypes: MutableList<String> = mutableListOf()

    private val params = mutableListOf<ParameterSpec>()
    private val appliedStereotypeList = mutableListOf<KumlStereotypeApplication>()

    override fun addStereotype(app: KumlStereotypeApplication) {
        appliedStereotypeList += app
    }

    // ── Return type convenience ───────────────────────────────────────────────

    /** Sets the return type by name string. */
    fun returns(typeName: String) {
        returnType = typeRef(typeName)
    }

    /** Sets the return type via a classifier handle. */
    fun returns(classifier: UmlClassifier) {
        returnType = typeRef(classifier)
    }

    // ── Parameters (flat, backward-compatible) ────────────────────────────────

    /**
     * Adds a parameter to this operation.
     *
     * @param name Parameter name.
     * @param type Type reference.
     * @param direction Parameter direction (default: [ParameterDirection.IN]).
     * @param defaultValue Optional default value expression.
     */
    fun parameter(
        name: String,
        type: UmlTypeRef,
        direction: ParameterDirection = ParameterDirection.IN,
        defaultValue: String? = null,
        multiplicity: Multiplicity = Multiplicity(),
        isOrdered: Boolean = false,
        isUnique: Boolean = true,
        effect: ParameterEffectKind? = null,
        isException: Boolean = false,
        isStream: Boolean = false,
    ) {
        params +=
            ParameterSpec(
                name = name,
                type = type,
                direction = direction,
                defaultValue = defaultValue,
                multiplicity = multiplicity,
                isOrdered = isOrdered,
                isUnique = isUnique,
                effect = effect,
                isException = isException,
                isStream = isStream,
            )
    }

    /** Convenience overload — type by name string. */
    fun parameter(
        name: String,
        type: String,
        direction: ParameterDirection = ParameterDirection.IN,
        defaultValue: String? = null,
        multiplicity: Multiplicity = Multiplicity(),
        isOrdered: Boolean = false,
        isUnique: Boolean = true,
        effect: ParameterEffectKind? = null,
        isException: Boolean = false,
        isStream: Boolean = false,
    ) = parameter(
        name = name,
        type = typeRef(type),
        direction = direction,
        defaultValue = defaultValue,
        multiplicity = multiplicity,
        isOrdered = isOrdered,
        isUnique = isUnique,
        effect = effect,
        isException = isException,
        isStream = isStream,
    )

    /** Convenience overload — type by classifier handle. */
    fun parameter(
        name: String,
        type: UmlClassifier,
        direction: ParameterDirection = ParameterDirection.IN,
        defaultValue: String? = null,
        multiplicity: Multiplicity = Multiplicity(),
        isOrdered: Boolean = false,
        isUnique: Boolean = true,
        effect: ParameterEffectKind? = null,
        isException: Boolean = false,
        isStream: Boolean = false,
    ) = parameter(
        name = name,
        type = typeRef(type),
        direction = direction,
        defaultValue = defaultValue,
        multiplicity = multiplicity,
        isOrdered = isOrdered,
        isUnique = isUnique,
        effect = effect,
        isException = isException,
        isStream = isStream,
    )

    // ── Parameters (block form with stereotype support) ────────────────────────

    /**
     * Adds a parameter with a builder block — enables [stereotype] calls inside.
     *
     * ```kotlin
     * operation("findByEmail") {
     *     parameter("email", "String") {
     *         stereotype("RequestParam")
     *     }
     * }
     * ```
     */
    fun parameter(
        name: String,
        type: UmlTypeRef,
        block: ParameterBuilder.() -> Unit,
    ) {
        val builder = ParameterBuilder(name = name, type = type, container = container)
        builder.block()
        params += builder.build()
    }

    /** Block overload — type by name string. */
    fun parameter(
        name: String,
        type: String,
        block: ParameterBuilder.() -> Unit,
    ) = parameter(name = name, type = typeRef(type), block = block)

    /** Block overload — type by classifier handle. */
    fun parameter(
        name: String,
        type: UmlClassifier,
        block: ParameterBuilder.() -> Unit,
    ) = parameter(name = name, type = typeRef(type), block = block)

    // ── Build ─────────────────────────────────────────────────────────────────

    internal fun build(): UmlOperation {
        val paramTypeNames = params.map { it.type.name }
        val opId =
            explicitId
                ?: UmlIds.disambiguate(
                    candidate = UmlIds.operation(ownerId = ownerId, name = name, paramTypes = paramTypeNames),
                    taken = takenIds,
                )
        takenIds += opId

        val builtParams =
            params.map { spec ->
                val paramId =
                    UmlIds.disambiguate(
                        candidate = UmlIds.child(parentId = opId, name = spec.name),
                        taken = takenIds,
                    )
                takenIds += paramId
                UmlParameter(
                    id = paramId,
                    name = spec.name,
                    type = spec.type,
                    direction = spec.direction,
                    defaultValue = spec.defaultValue,
                    appliedStereotypes = spec.appliedStereotypes.toList<AppliedStereotype>(),
                    multiplicity = spec.multiplicity,
                    isOrdered = spec.isOrdered,
                    isUnique = spec.isUnique,
                    effect = spec.effect,
                    isException = spec.isException,
                    isStream = spec.isStream,
                )
            }

        return UmlOperation(
            id = opId,
            name = name,
            visibility = visibility,
            parameters = builtParams,
            returnType = returnType,
            isAbstract = isAbstract,
            isStatic = isStatic,
            stereotypes = stereotypes.toList(),
            appliedStereotypes = appliedStereotypeList.toList<AppliedStereotype>(),
            isLeaf = isLeaf,
            isQuery = isQuery,
            templateParameters = templateParameters.toList(),
            raisedExceptions =
                raisedExceptions.map {
                    typeRef(
                        it.trim().also { name ->
                            require(name.isNotEmpty()) { "raisedExceptions must not contain a blank name" }
                        },
                    )
                },
            redefinedOperations =
                redefines
                    .map { it.trim().also { name -> require(name.isNotEmpty()) { "redefines must not contain a blank name" } } }
                    .ifEmpty { redefinesOperations.map { it.name } },
            redefinedOperationIds = redefinesOperations.map { it.id },
            concurrency = concurrency,
            parameterSets = buildParameterSets(opId = opId, parameters = builtParams),
            methodIds = (methodIds + method.map { it.id }).distinct(),
        )
    }

    private fun buildParameterSets(
        opId: String,
        parameters: List<UmlParameter>,
    ): List<UmlParameterSet> =
        parameterSets.map { spec ->
            val setId =
                UmlIds.disambiguate(candidate = UmlIds.child(parentId = opId, name = "set-${spec.name}"), taken = takenIds)
            takenIds += setId
            UmlParameterSet(
                id = setId,
                name = spec.name,
                parameterIds = spec.parameterNames.map { n -> parameters.firstOrNull { it.name == n }?.id ?: n },
                conditions = spec.conditions,
            )
        }
}

/** Internal data collected for one parameter set before the parameter IDs are known. */
internal data class ParameterSetSpec(
    val name: String,
    val parameterNames: List<String>,
    val conditions: List<String>,
)

// ── Extension functions ───────────────────────────────────────────────────────

/**
 * Adds an operation to the enclosing classifier.
 *
 * ```kotlin
 * classOf("Order") {
 *     operation(name = "confirm") {
 *         visibility = PUBLIC
 *     }
 *     operation(name = "find") {
 *         parameter("id", type = "Long")
 *         returns("Order")
 *     }
 * }
 * ```
 *
 * @param name Operation name.
 * @param id Optional explicit ID override.
 * @return The built [UmlOperation].
 */
fun UmlClassifierScope.operation(
    name: String,
    id: String? = null,
    block: OperationBuilder.() -> Unit = {},
): UmlOperation {
    val builder =
        OperationBuilder(
            name = name,
            ownerId = ownerId,
            takenIds = takenIds,
            explicitId = id,
            container = container,
        )
    builder.block()
    val op = builder.build()
    addOperation(op)
    return op
}

/**
 * Sets the return type of this operation via a multiplicity-less shorthand.
 *
 * Equivalent to setting [OperationBuilder.returnType] directly.
 */
fun OperationBuilder.returns(
    typeName: String,
    multiplicity: Multiplicity? = null,
): Unit = run { returnType = UmlTypeRef(name = typeName) }
