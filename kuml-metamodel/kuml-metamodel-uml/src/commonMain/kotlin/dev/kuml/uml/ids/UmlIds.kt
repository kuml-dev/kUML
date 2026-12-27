package dev.kuml.uml.ids

/**
 * Pure functions for deriving deterministic, path-based IDs for UML elements.
 *
 * ## ID strategy
 *
 * IDs are derived from the qualified namespace path of an element, using `::` as
 * separator (UML convention). This makes IDs readable, reproducible, and diff-friendly
 * without any runtime state.
 *
 * | Element                  | Example ID                              |
 * |--------------------------|-----------------------------------------|
 * | Root-level class         | `Order`                                 |
 * | Packaged class           | `domain::Order`                         |
 * | Attribute                | `domain::Order::id`                     |
 * | Operation (no overload)  | `domain::Order::confirm()`              |
 * | Operation (overloaded)   | `domain::Order::find(Long,String)`      |
 * | Enum literal             | `domain::OrderStatus::DRAFT`            |
 * | Interaction lifeline     | `PlaceOrder::ll::Customer`              |
 * | Interaction message      | `PlaceOrder::msg::1`                    |
 * | Combined fragment        | `PlaceOrder::frag::1`                   |
 * | State machine state      | `OrderSM::CONFIRMED`                    |
 * | Transition               | `OrderSM::t::DRAFT->CONFIRMED`          |
 * | Association              | `assoc::domain::Order-->domain::Item`   |
 * | Generalization           | `gen::Animal-|>LivingBeing`             |
 * | Interface realization    | `real::OrderSvc..|>IOrderSvc`           |
 * | Dependency               | `dep::Order..>OrderStatus`              |
 * | Template binding         | `bind::IntBox-->Box`                    |
 * | Generalization set       | `gset::Device::category`                |
 * | Include                  | `include::Checkout..>ValidateCart`      |
 * | Extend                   | `extend::Checkout..>ApplyDiscount`      |
 * | Connector                | `conn::portA--portB`                    |
 * | Comment (note)           | `note::1`                                |
 * | Comment link (anchor)    | `noteanchor::note::1--Order`            |
 *
 * ## User override
 *
 * If the DSL supplies an explicit `id = "…"` the caller must pass that value
 * through directly — none of these functions are invoked in that case.
 *
 * ## Collision handling
 *
 * Duplicate qualified names are illegal in UML (a later validator will report
 * them as `KUML-E-xxx`). As a safety net [disambiguate] appends `~2`, `~3`, …
 * when a derived candidate already exists in the taken set.
 *
 * ## Cross-language reuse
 *
 * The separator constant and [child] / [disambiguate] helpers are good
 * candidates for promotion to `kuml-core-model` once C4 introduces its own
 * ID strategy.
 * TODO(core): promote SEP, child(), disambiguate() to kuml-core-model once C4 follows.
 */
public object UmlIds {
    /** Separator used in all qualified-name IDs. */
    public const val SEP: String = "::"

    // ── Namespace / child ────────────────────────────────────────────────────

    /**
     * Returns the qualified ID of a child element inside an optional parent namespace.
     *
     * ```
     * child(null,       "Order")  // → "Order"
     * child("",         "Order")  // → "Order"
     * child("domain",   "Order")  // → "domain::Order"
     * child("a::b",     "C")      // → "a::b::C"
     * ```
     */
    public fun child(
        parentId: String?,
        name: String,
    ): String = if (parentId.isNullOrEmpty()) name else "$parentId$SEP$name"

    // ── Features ─────────────────────────────────────────────────────────────

    /**
     * ID for an operation, including parameter types for overload disambiguation.
     *
     * ```
     * operation("domain::Order", "confirm", emptyList())     // → "domain::Order::confirm()"
     * operation("domain::Order", "find",    listOf("Long"))  // → "domain::Order::find(Long)"
     * ```
     *
     * @param ownerId Qualified ID of the owning classifier.
     * @param name Operation name.
     * @param paramTypes Simple type names of the parameters, in declaration order.
     */
    public fun operation(
        ownerId: String,
        name: String,
        paramTypes: List<String> = emptyList(),
    ): String = "$ownerId$SEP$name(${paramTypes.joinToString(",")})"

    // ── Relationships ─────────────────────────────────────────────────────────

    /**
     * ID for a [dev.kuml.uml.UmlAssociation].
     *
     * ```
     * association("domain::Order", "domain::Item", "contains")
     * // → "assoc::domain::Order-->domain::Item::contains"
     *
     * association("Order", "Item", null)
     * // → "assoc::Order-->Item"
     * ```
     */
    public fun association(
        sourceId: String,
        targetId: String,
        name: String?,
    ): String = "assoc$SEP$sourceId-->$targetId" + (name?.let { "$SEP$it" } ?: "")

    /**
     * ID for a [dev.kuml.uml.UmlGeneralization].
     *
     * `"gen::Animal-|>LivingBeing"`
     */
    public fun generalization(
        specificId: String,
        generalId: String,
    ): String = "gen$SEP$specificId-|>$generalId"

    /**
     * ID for a [dev.kuml.uml.UmlInterfaceRealization].
     *
     * `"real::OrderSvc..|>IOrderSvc"`
     */
    public fun realization(
        implementingId: String,
        interfaceId: String,
    ): String = "real$SEP$implementingId..|>$interfaceId"

    /**
     * ID for a [dev.kuml.uml.UmlDependency].
     *
     * `"dep::Order..>OrderStatus"`
     */
    public fun dependency(
        clientId: String,
        supplierId: String,
    ): String = "dep$SEP$clientId..>$supplierId"

    /**
     * ID for a [dev.kuml.uml.UmlTemplateBinding].
     *
     * `"bind::IntBox-->Box"`
     */
    public fun templateBinding(
        boundId: String,
        templateId: String,
    ): String = "bind$SEP$boundId-->$templateId"

    /**
     * ID for a general [dev.kuml.uml.UmlRealization] (UML-0046); the prefix differs from [realization], so the two never collide.
     *
     * `"realize::A..|>B"`
     */
    public fun generalRealization(
        clientId: String,
        supplierId: String,
    ): String = "realize$SEP$clientId..|>$supplierId"

    /**
     * ID for a [dev.kuml.uml.UmlSubstitution].
     *
     * `"subst::A..>B"`
     */
    public fun substitution(
        clientId: String,
        supplierId: String,
    ): String = "subst$SEP$clientId..>$supplierId"

    /**
     * ID for a [dev.kuml.uml.UmlManifestation].
     *
     * `"manifest::Jar-->Component"`
     */
    public fun manifestation(
        artifactId: String,
        elementId: String,
    ): String = "manifest$SEP$artifactId-->$elementId"

    /**
     * ID for a [dev.kuml.uml.UmlDeploymentSpecification].
     *
     * `"deploySpec::deploy::a-->n::order.xml"`
     */
    public fun deploymentSpec(
        deploymentId: String,
        name: String,
    ): String = "deploySpec$SEP$deploymentId$SEP$name"

    /**
     * ID for a [dev.kuml.uml.UmlDeploymentSpecLink].
     *
     * `"specLink::spec-->artifact"`
     */
    public fun deploymentSpecLink(
        specId: String,
        clientId: String,
    ): String = "specLink$SEP$specId-->$clientId"

    /**
     * ID for a [dev.kuml.uml.UmlInclude] relationship.
     *
     * `"include::Checkout..>ValidateCart"`
     */
    public fun include(
        baseId: String,
        additionId: String,
    ): String = "include$SEP$baseId..>$additionId"

    /**
     * ID for a [dev.kuml.uml.UmlExtend] relationship.
     *
     * `"extend::Checkout..>ApplyDiscount"`
     */
    public fun extend(
        baseId: String,
        extensionId: String,
    ): String = "extend$SEP$baseId..>$extensionId"

    /**
     * ID for a [dev.kuml.uml.UmlConnector].
     *
     * `"conn::portA--portB"`
     */
    public fun connector(
        end1Id: String,
        end2Id: String,
    ): String = "conn$SEP$end1Id--$end2Id"

    /**
     * ID for a [dev.kuml.uml.UmlGeneralizationSet]; [discriminator] is its name, or a 1-based index when unnamed.
     *
     * `"gset::Device::category"`
     */
    public fun generalizationSet(
        generalId: String?,
        discriminator: String,
    ): String = "gset$SEP${generalId ?: "_"}$SEP$discriminator"

    // ── Interaction elements ──────────────────────────────────────────────────

    /**
     * ID for a [dev.kuml.uml.UmlLifeline] inside an interaction.
     *
     * `"PlaceOrder::ll::Customer"`
     */
    public fun lifeline(
        interactionId: String,
        name: String,
    ): String = "$interactionId${SEP}ll$SEP$name"

    /**
     * ID for a [dev.kuml.uml.UmlMessage] inside an interaction.
     *
     * Message labels can repeat, so the 1-based [sequence] index is used
     * instead of the label text.
     *
     * `"PlaceOrder::msg::3"`
     */
    public fun message(
        interactionId: String,
        sequence: Int,
    ): String = "$interactionId${SEP}msg$SEP$sequence"

    /**
     * ID for a [dev.kuml.uml.UmlCombinedFragment] inside an interaction.
     *
     * `"PlaceOrder::frag::1"`
     */
    public fun fragment(
        interactionId: String,
        index: Int,
    ): String = "$interactionId${SEP}frag$SEP$index"

    // ── State machine elements ────────────────────────────────────────────────

    /**
     * ID for a [dev.kuml.uml.UmlVertex] (state, pseudostate, or final state).
     *
     * `"OrderSM::CONFIRMED"`
     */
    public fun vertex(
        stateMachineId: String,
        name: String,
    ): String = "$stateMachineId$SEP$name"

    /**
     * ID for a [dev.kuml.uml.UmlTransition].
     *
     * The optional [disambiguationIndex] is appended (starting at 2) when
     * multiple transitions share the same source → target pair.
     *
     * ```
     * transition("OrderSM", "DRAFT", "CONFIRMED")     // → "OrderSM::t::DRAFT->CONFIRMED"
     * transition("OrderSM", "DRAFT", "CANCELLED", 2)  // → "OrderSM::t::DRAFT->CANCELLED#2"
     * ```
     */
    public fun transition(
        stateMachineId: String,
        sourceName: String,
        targetName: String,
        disambiguationIndex: Int? = null,
    ): String {
        val base = "$stateMachineId${SEP}t$SEP$sourceName->$targetName"
        return if (disambiguationIndex != null) "$base#$disambiguationIndex" else base
    }

    // ── Comments ──────────────────────────────────────────────────────────────

    /**
     * ID for a [dev.kuml.uml.UmlComment].
     *
     * Comments have no qualified name to derive an ID from (no `name`
     * property), so a 1-based [index] within the enclosing diagram is used
     * instead — analogous to [message] and [fragment] for interactions.
     *
     * `note("ClassDiagram", 1)` → `"ClassDiagram::note::1"`
     */
    public fun comment(
        diagramId: String,
        index: Int,
    ): String = "$diagramId${SEP}note$SEP$index"

    /**
     * ID for a [dev.kuml.uml.UmlCommentLink].
     *
     * `commentLink("ClassDiagram::note::1", "Order")`
     * // → "noteanchor::ClassDiagram::note::1--Order"
     */
    public fun commentLink(
        commentId: String,
        annotatedElementId: String,
    ): String = "noteanchor$SEP$commentId--$annotatedElementId"

    // ── Collision handling ────────────────────────────────────────────────────

    /**
     * Returns [candidate] unchanged if it is not in [taken]; otherwise appends
     * `~2`, `~3`, … until a unique string is found.
     *
     * Duplicate qualified names are illegal in UML; this is a last-resort safety
     * net. The validator in `kuml-core-ocl` (Phase 2) will report such duplicates
     * as structured errors.
     *
     * ```
     * disambiguate("domain::Order", emptySet())            // → "domain::Order"
     * disambiguate("domain::Order", setOf("domain::Order")) // → "domain::Order~2"
     * ```
     */
    public fun disambiguate(
        candidate: String,
        taken: Set<String>,
    ): String =
        if (candidate !in taken) {
            candidate
        } else {
            generateSequence(2) { it + 1 }
                .map { "$candidate~$it" }
                .first { it !in taken }
        }
}
