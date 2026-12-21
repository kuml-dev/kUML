package dev.kuml.io.xmi.reader

import dev.kuml.core.model.KumlElement
import dev.kuml.io.xmi.OmgXmi
import dev.kuml.io.xmi.Warnings
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlConstraintKind
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlRealization
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.isValidMultiplicitySymbol

private val CLASSIFIER_TYPES = setOf("Class", "Interface", "DataType", "Enumeration")

/** Elements a `type` may point to. Anything else (a package, a property) makes the feature untyped. */
private val TYPE_TARGETS =
    CLASSIFIER_TYPES +
        setOf(
            "PrimitiveType",
            "AssociationClass",
            "Component",
            "Collaboration",
            "Actor",
            "UseCase",
            "Signal",
            "Artifact",
            "Node",
            "Device",
            "ExecutionEnvironment",
            "Activity",
            "StateMachine",
            "Interaction",
            "OpaqueBehavior",
            "Stereotype",
        )

private val NAMED_ATTRIBUTES = setOf("name", "visibility")
private val CLASSIFIER_ATTRIBUTES = NAMED_ATTRIBUTES + setOf("isAbstract", "isLeaf", "isFinalSpecialization")
private val PROPERTY_ATTRIBUTES =
    NAMED_ATTRIBUTES +
        setOf(
            "isStatic",
            "isReadOnly",
            "isDerived",
            "isDerivedUnion",
            "isID",
            "isOrdered",
            "isUnique",
            "isLeaf",
            "type",
            "association",
            "aggregation",
        )
private val OPERATION_ATTRIBUTES = NAMED_ATTRIBUTES + setOf("isAbstract", "isStatic", "isQuery", "isLeaf", "concurrency")
private val PARAMETER_ATTRIBUTES =
    NAMED_ATTRIBUTES + setOf("direction", "effect", "isException", "isStream", "isOrdered", "isUnique", "type")

private class Frame(
    val element: XElement,
    val id: String,
    val queue: ArrayDeque<XElement>,
    val isModel: Boolean = false,
) {
    val members = ArrayList<UmlNamedElement>()
}

/**
 * Phase 2: maps the XML tree to kUML elements. Iterative over the package nesting, immutable results are built bottom up.
 * The kUML id of an element is its `xmi:id`; the writer maps ids to NCNames idempotently, so an export, import, export
 * round trip keeps the ids.
 */
internal class OmgImportModelBuilder(
    private val limits: OmgXmiReadLimits,
    private val warnings: Warnings,
    private val index: OmgImportIndex,
    private val profiles: OmgImportProfiles,
) {
    private val usedIds = HashSet<String>(index.byId.keys)
    private val generatedIds = HashMap<XElement, String>()
    private val nextSuffix = HashMap<String, Int>()
    private var withoutId = 0
    private var copiedCharsLeft = limits.maxCopiedChars

    private fun chargeCopied(chars: Int) {
        copiedCharsLeft -= chars
        if (copiedCharsLeft < 0) {
            throw OmgXmiImportException(
                message =
                    "more than ${limits.maxCopiedChars} characters of names copied into type references, " +
                        "generated ids or comment links",
            )
        }
    }

    private val classifierIds = HashSet<String>()

    private val stateMachines =
        OmgImportStateMachines(
            limits = limits,
            warnings = warnings,
            index = index,
            profiles = profiles,
            idOf = { element, ownerId, hint -> idOf(element = element, ownerId = ownerId, hint = hint) },
            chargeCopied = { chargeCopied(it) },
            checkAttributes = { element, known -> checkAttributes(element = element, known = known) },
            kindOf = { kindOf(it) },
            visibility = { element, label -> visibility(element = element, label = label) },
            addComment = { element, owner -> commentElements += element to owner },
        )
    private val eventElements = ArrayList<XElement>()

    private val associations = ArrayList<XElement>()
    private val dependencies = ArrayList<Pair<XElement, String>>()
    private val generalizations = ArrayList<UmlGeneralization>()
    private val realizations = ArrayList<UmlInterfaceRealization>()
    private val commentElements = ArrayList<Pair<XElement, String?>>()
    private var reconstructedMarkers = 0

    /** Class-owned association ends removed from their class: (member-end xmi:id, association xmi:id, "Class.end"). */
    private class DroppedEnd(
        val id: String?,
        val association: String?,
        val label: String,
        var claimed: Boolean = false,
    )

    private val classOwnedEnds = ArrayList<DroppedEnd>()
    private val endsById = HashMap<String, MutableList<DroppedEnd>>()
    private val endsByAssociation = HashMap<String, MutableList<DroppedEnd>>()
    private val droppedAssociationClasses = ArrayList<XElement>()

    fun build(modelElement: XElement): List<KumlElement> {
        val topMembers = walkPackages(modelElement)
        eventElements.filterNot { it in stateMachines.consumed }.forEach { warnings.leftOut(kindOf(it)) }
        val result = ArrayList<KumlElement>(topMembers)
        for (end in classOwnedEnds) {
            end.id?.let { endsById.getOrPut(it) { ArrayList() } += end }
            end.association?.let { endsByAssociation.getOrPut(it) { ArrayList() } += end }
        }
        for (element in associations) {
            val built = association(element)
            if (built != null) {
                result += built
                claimEnds(element)
            } else {
                warnDroppedEnds(element)
            }
        }
        droppedAssociationClasses.forEach { warnDroppedEnds(it) }
        warnOrphanEnds()
        result += generalizations
        result += realizations
        dependencies.mapNotNullTo(result) { (element, kind) -> dependency(element = element, kind = kind) }
        // The definitions are built first: mapping a tag collects the comments it owns.
        val definitions =
            profiles.definitions(
                idOf = { idOf(element = it, ownerId = "profile", hint = "stereotype") },
                mapTag = { tag, owner -> property(element = tag, ownerId = owner) },
            )
        comments(result)
        result += definitions
        profiles.reportUnconsumed()
        checkGeneralizationCycles()
        if (reconstructedMarkers > 0) {
            warnings.warn(
                "$reconstructedMarkers class(es) were reconstructed by the writer from instance data; the marker comment is not imported",
            )
        }
        if (withoutId > 0) warnings.warn("$withoutId element(s) without xmi:id got generated ids")
        return result
    }

    // ── packages and classifiers ───────────────────────────────────────────────

    private fun walkPackages(modelElement: XElement): List<UmlNamedElement> {
        val stack = ArrayDeque<Frame>()
        stack.addLast(Frame(element = modelElement, id = "model", queue = ArrayDeque(modelElement.children), isModel = true))
        while (true) {
            val frame = stack.last()
            val element = frame.queue.removeFirstOrNull()
            if (element == null) {
                stack.removeLast()
                if (stack.isEmpty()) return frame.members
                stack.last().members += packageOf(frame)
                continue
            }
            visit(element = element, frame = frame, stack = stack)
        }
    }

    private fun packageOf(frame: Frame): UmlPackage {
        val element = frame.element
        return UmlPackage(
            id = frame.id,
            name = element.attr(localName = "name").orEmpty(),
            visibility = visibility(element = element) { "package '${warnings.safe(element.attr(localName = "name").orEmpty())}'" },
            members = frame.members,
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
        )
    }

    private fun visit(
        element: XElement,
        frame: Frame,
        stack: ArrayDeque<Frame>,
    ) {
        if (element.nsUri.isNotEmpty()) {
            warnings.ignored(kindOf(element))
            return
        }
        when (element.localName) {
            "packagedElement", "nestedClassifier" -> packaged(element = element, frame = frame, stack = stack)
            "ownedComment" -> commentElements += element to (frame.id.takeUnless { frame.isModel })
            "profileApplication", "metaclassReference" -> Unit
            else -> warnings.leftOut(kindOf(element))
        }
    }

    private fun packaged(
        element: XElement,
        frame: Frame,
        stack: ArrayDeque<Frame>,
    ) {
        val type = element.xmiType?.takeIf { it.nsUri == OmgXmi.UML_NS }?.localName
        when (type) {
            "Package" -> {
                if (stack.size > OmgXmi.MAX_PACKAGE_DEPTH) {
                    throw OmgXmiImportException(message = "Packages are nested deeper than ${OmgXmi.MAX_PACKAGE_DEPTH} levels.")
                }
                val id = idOf(element = element, ownerId = frame.id, hint = "package")
                stack.addLast(Frame(element = element, id = id, queue = ArrayDeque(element.children)))
                checkAttributes(element = element, known = NAMED_ATTRIBUTES)
            }
            "Class", "Interface", "DataType", "Enumeration" -> frame.members += classifier(element = element, type = type, frame = frame)
            "PrimitiveType" -> primitive(element = element, frame = frame)
            "Association" -> associations += element
            "AssociationClass" -> {
                droppedAssociationClasses += element
                warnings.leftOut(kindOf(element))
            }
            "Dependency", "Usage", "Abstraction", "Realization" -> dependencies += element to type
            "StateMachine" -> frame.members += stateMachines.machine(element = element, ownerId = frame.id)
            "Signal", "SignalEvent", "TimeEvent", "CallEvent", "ChangeEvent", "AnyReceiveEvent" -> eventElements += element
            "Profile", "Extension", "ProfileApplication" -> Unit
            else -> warnings.leftOut(kindOf(element))
        }
    }

    private fun primitive(
        element: XElement,
        frame: Frame,
    ) {
        val name = element.attr(localName = "name").orEmpty()
        // The writer's own primitive types are rebuilt on export, they are not model content.
        if (name in OmgXmi.LOCAL_PRIMITIVES || name in OmgXmi.STANDARD_PRIMITIVES) return
        warnings.warn("primitive type '${warnings.safe(name)}' imported as data type")
        val id = idOf(element = element, ownerId = frame.id, hint = name.ifEmpty { "primitive" })
        classifierIds += id
        frame.members += UmlDataType(id = id, name = name, visibility = visibility(element = element) { "primitive type" })
    }

    private fun classifier(
        element: XElement,
        type: String,
        frame: Frame,
    ): UmlNamedElement {
        val name = element.attr(localName = "name").orEmpty()
        val id = idOf(element = element, ownerId = frame.id, hint = name.ifEmpty { type })
        classifierIds += id
        val label = { "${type.lowercase()} '${warnings.safe(name)}'" }
        checkAttributes(element = element, known = CLASSIFIER_ATTRIBUTES)
        val attributes = ArrayList<UmlProperty>()
        val operations = ArrayList<UmlOperation>()
        val constraints = ArrayList<UmlConstraint>()
        val literals = ArrayList<UmlEnumerationLiteral>()
        // A nestedClassifier is read like a packagedElement of the enclosing package.
        val nested = ArrayList<XElement>()
        for (child in element.children) {
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
                continue
            }
            when (child.localName) {
                "ownedAttribute" ->
                    if (!isAssociationEnd(child)) {
                        attributes += property(element = child, ownerId = id)
                    } else {
                        classOwnedEnds +=
                            DroppedEnd(
                                id = child.xmiAttr("id"),
                                association = child.childNamed("association")?.xmiAttr("idref") ?: child.attr(localName = "association"),
                                label = "${warnings.safe(name)}.${warnings.safe(child.attr(localName = "name").orEmpty())}",
                            )
                    }
                "ownedOperation" -> operations += operation(element = child, ownerId = id, constraints = constraints)
                "ownedRule" ->
                    constraints +=
                        constraint(element = child, ownerId = id, kind = UmlConstraintKind.Invariant, operationName = null)
                "ownedLiteral" ->
                    if (type ==
                        "Enumeration"
                    ) {
                        literals += literal(element = child, ownerId = id)
                    } else {
                        warnings.leftOut(kindOf(child))
                    }
                "generalization" -> generalization(element = child, specificId = id)
                "interfaceRealization" -> realization(element = child, ownerId = id)
                "ownedComment" -> commentElements += child to id
                "nestedClassifier" -> nested += child
                else -> warnings.leftOut(kindOf(child))
            }
        }
        for (i in nested.indices.reversed()) frame.queue.addFirst(nested[i])
        val visibility = visibility(element = element, label = label)
        val applied = profiles.appliedFor(element.xmiAttr("id"))
        val isAbstract = flag(element = element, name = "isAbstract")
        val isLeaf = flag(element = element, name = "isLeaf")
        val isFinal = flag(element = element, name = "isFinalSpecialization")
        return when (type) {
            "Class" ->
                UmlClass(
                    id = id,
                    name = name,
                    visibility = visibility,
                    isAbstract = isAbstract,
                    attributes = attributes,
                    operations = operations,
                    constraints = constraints,
                    appliedStereotypes = applied,
                    isFinalSpecialization = isFinal,
                    isLeaf = isLeaf,
                )
            "Interface" ->
                UmlInterface(
                    id = id,
                    name = name,
                    visibility = visibility,
                    attributes = attributes,
                    operations = operations,
                    constraints = constraints,
                    appliedStereotypes = applied,
                    isAbstract = isAbstract,
                    isFinalSpecialization = isFinal,
                    isLeaf = isLeaf,
                )
            "DataType" ->
                UmlDataType(
                    id = id,
                    name = name,
                    visibility = visibility,
                    attributes = attributes,
                    operations = operations,
                    constraints = constraints,
                    appliedStereotypes = applied,
                    isAbstract = isAbstract,
                    isFinalSpecialization = isFinal,
                    isLeaf = isLeaf,
                )
            else ->
                UmlEnumeration(
                    id = id,
                    name = name,
                    visibility = visibility,
                    literals = literals,
                    appliedStereotypes = applied,
                    isAbstract = isAbstract,
                    isFinalSpecialization = isFinal,
                    isLeaf = isLeaf,
                )
        }
    }

    private fun literal(
        element: XElement,
        ownerId: String,
    ): UmlEnumerationLiteral {
        val name = element.attr(localName = "name").orEmpty()
        checkAttributes(element = element, known = NAMED_ATTRIBUTES)
        return UmlEnumerationLiteral(
            id = idOf(element = element, ownerId = ownerId, hint = name.ifEmpty { "literal" }),
            name = name,
            visibility = visibility(element = element) { "literal '${warnings.safe(name)}'" },
        )
    }

    /** Names the class-owned ends that disappeared together with an association that is not imported. */
    private fun warnDroppedEnds(association: XElement) {
        val lost = claimEnds(association)
        if (lost.isNotEmpty()) {
            val names = lost.take(10).joinToString(", ") { "'${it.label}'" }
            warnings.warn("attribute(s) $names were not imported: they are ends of an association that was left out")
        }
    }

    /** Marks and returns the class-owned ends an association refers to; index lookups keep this linear. */
    private fun claimEnds(association: XElement): List<DroppedEnd> {
        val aid = association.xmiAttr("id")
        val memberIds = LinkedHashSet<String>()
        association.childrenNamed("memberEnd").forEach { c -> c.xmiAttr("idref")?.let { memberIds += it.trim() } }
        association
            .attr(localName = "memberEnd")
            ?.split(' ', '\t', '\n', '\r')
            ?.filter { it.isNotEmpty() }
            ?.let { memberIds += it }
        val lost = LinkedHashSet<DroppedEnd>()
        // Each index list is removed once taken, so duplicate xmi:ids never re-walk the same list.
        memberIds.forEach { id -> endsById.remove(id)?.forEach { if (!it.claimed) lost += it } }
        if (aid != null) endsByAssociation.remove(aid)?.forEach { if (!it.claimed) lost += it }
        lost.forEach { it.claimed = true }
        return lost.toList()
    }

    /** Ends whose association never reached the builder (dangling reference, foreign document, skipped container). */
    private fun warnOrphanEnds() {
        val orphans = classOwnedEnds.filter { !it.claimed }
        if (orphans.isNotEmpty()) {
            val names = orphans.take(10).joinToString(", ") { "'${it.label}'" }
            warnings.warn("attribute(s) $names were not imported: their association could not be found or was not imported")
        }
    }

    private fun isAssociationEnd(element: XElement): Boolean {
        val id = element.xmiAttr("id")
        if (id != null && id in index.memberEndIds) return true
        return element.childNamed("association") != null || element.attr(localName = "association") != null
    }

    // ── features ───────────────────────────────────────────────────────────────

    private fun property(
        element: XElement,
        ownerId: String,
    ): UmlProperty {
        val name = element.attr(localName = "name").orEmpty()
        val label = { "attribute '${warnings.safe(name)}'" }
        checkAttributes(element = element, known = PROPERTY_ATTRIBUTES)
        checkChildren(element = element, handled = setOf("type", "lowerValue", "upperValue", "defaultValue", "association", "ownedComment"))
        element.children.filter { it.localName == "ownedComment" && it.nsUri.isEmpty() }.forEach {
            commentElements +=
                it to element.xmiAttr("id")
        }
        val id = idOf(element = element, ownerId = ownerId, hint = name.ifEmpty { "attribute" })
        return UmlProperty(
            id = id,
            name = name,
            visibility = visibility(element = element, label = label),
            type = typeRef(owner = element, label = label),
            multiplicity = multiplicity(owner = element, label = label),
            defaultValue = defaultValue(element),
            isStatic = flag(element = element, name = "isStatic"),
            isReadOnly = flag(element = element, name = "isReadOnly"),
            isDerived = flag(element = element, name = "isDerived"),
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
            isDerivedUnion = flag(element = element, name = "isDerivedUnion"),
            isID = flag(element = element, name = "isID"),
            isOrdered = flag(element = element, name = "isOrdered"),
            isUnique = element.attr(localName = "isUnique") != "false",
            isLeaf = flag(element = element, name = "isLeaf"),
        )
    }

    private fun operation(
        element: XElement,
        ownerId: String,
        constraints: MutableList<UmlConstraint>,
    ): UmlOperation {
        val name = element.attr(localName = "name").orEmpty()
        val label = { "operation '${warnings.safe(name)}'" }
        checkAttributes(element = element, known = OPERATION_ATTRIBUTES)
        val id = idOf(element = element, ownerId = ownerId, hint = name.ifEmpty { "operation" })
        val parameters = ArrayList<UmlParameter>()
        var returnType: UmlTypeRef? = null
        for (child in element.children) {
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
                continue
            }
            when (child.localName) {
                "ownedParameter" -> {
                    val direction = child.attr(localName = "direction")
                    val paramName = child.attr(localName = "name").orEmpty()
                    if (direction == "return" && paramName.isEmpty()) {
                        if (returnType != null) {
                            warnings.warn("${label()}: more than one return parameter; the first one counts")
                        } else {
                            checkAttributes(element = child, known = PARAMETER_ATTRIBUTES)
                            returnType = typeRef(owner = child) { "return parameter of ${label()}" }
                        }
                    } else {
                        val parameter = parameter(element = child, ownerId = id, operationLabel = label)
                        parameters += parameter
                        if (parameter.direction == ParameterDirection.RETURN && returnType == null) returnType = parameter.type
                    }
                }
                "precondition" ->
                    constraints +=
                        constraint(element = child, ownerId = id, kind = UmlConstraintKind.Precondition, operationName = name)
                "postcondition" ->
                    constraints +=
                        constraint(element = child, ownerId = id, kind = UmlConstraintKind.Postcondition, operationName = name)
                "bodyCondition" ->
                    constraints +=
                        constraint(element = child, ownerId = id, kind = UmlConstraintKind.Body, operationName = name)
                "ownedComment" -> commentElements += child to id
                else -> warnings.leftOut(kindOf(child))
            }
        }
        val concurrency =
            when (element.attr(localName = "concurrency")) {
                "guarded" -> CallConcurrencyKind.GUARDED
                "concurrent" -> CallConcurrencyKind.CONCURRENT
                else -> CallConcurrencyKind.SEQUENTIAL
            }
        return UmlOperation(
            id = id,
            name = name,
            visibility = visibility(element = element, label = label),
            parameters = parameters,
            returnType = returnType,
            isAbstract = flag(element = element, name = "isAbstract"),
            isStatic = flag(element = element, name = "isStatic"),
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
            isLeaf = flag(element = element, name = "isLeaf"),
            isQuery = flag(element = element, name = "isQuery"),
            concurrency = concurrency,
        )
    }

    private fun parameter(
        element: XElement,
        ownerId: String,
        operationLabel: () -> String,
    ): UmlParameter {
        val name = element.attr(localName = "name").orEmpty()
        val label = { "parameter '${warnings.safe(name)}' of ${operationLabel()}" }
        checkAttributes(element = element, known = PARAMETER_ATTRIBUTES)
        checkChildren(element = element, handled = setOf("type", "lowerValue", "upperValue", "defaultValue"))
        val direction =
            when (element.attr(localName = "direction")) {
                "out" -> ParameterDirection.OUT
                "inout" -> ParameterDirection.INOUT
                "return" -> ParameterDirection.RETURN
                else -> ParameterDirection.IN
            }
        val effect =
            when (element.attr(localName = "effect")) {
                "create" -> ParameterEffectKind.CREATE
                "read" -> ParameterEffectKind.READ
                "update" -> ParameterEffectKind.UPDATE
                "delete" -> ParameterEffectKind.DELETE
                else -> null
            }
        return UmlParameter(
            id = idOf(element = element, ownerId = ownerId, hint = name.ifEmpty { "parameter" }),
            name = name,
            // The writer omits PUBLIC on a parameter, so a missing visibility means PUBLIC here (unlike elsewhere).
            visibility =
                if (element.attr(localName = "visibility") ==
                    null
                ) {
                    Visibility.PUBLIC
                } else {
                    visibility(element = element, label = label)
                },
            type = typeRef(owner = element, label = label),
            direction = direction,
            defaultValue = defaultValue(element),
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
            multiplicity = multiplicity(owner = element, label = label),
            isOrdered = flag(element = element, name = "isOrdered"),
            isUnique = element.attr(localName = "isUnique") != "false",
            effect = effect,
            isException = flag(element = element, name = "isException"),
            isStream = flag(element = element, name = "isStream"),
        )
    }

    private fun constraint(
        element: XElement,
        ownerId: String,
        kind: UmlConstraintKind,
        operationName: String?,
    ): UmlConstraint {
        val name = element.attr(localName = "name").orEmpty()
        checkAttributes(element = element, known = NAMED_ATTRIBUTES)
        val specification = element.childNamed("specification")
        val body = specification?.childNamed("body")?.text?.toString() ?: specification?.attr(localName = "value").orEmpty()
        val language =
            specification
                ?.childNamed("language")
                ?.text
                ?.toString()
                .orEmpty()
        return UmlConstraint(
            id = idOf(element = element, ownerId = ownerId, hint = name.ifEmpty { "constraint" }),
            name = name,
            visibility = visibility(element = element) { "constraint '${warnings.safe(name)}'" },
            body = body,
            language = language,
            kind = kind,
            contextOperation = operationName,
        )
    }

    // ── types, multiplicities, values ──────────────────────────────────────────

    private fun typeRef(
        owner: XElement,
        label: () -> String,
    ): UmlTypeRef =
        when (val ref = index.ref(owner = owner, feature = "type", label = label)) {
            null, is Ref.External, is Ref.Dangling -> UmlTypeRef(name = "")
            is Ref.Primitive -> UmlTypeRef(name = ref.name)
            is Ref.Metaclass -> UmlTypeRef(name = ref.name)
            is Ref.Id -> {
                val target = ref.element
                val targetType = target.xmiType?.takeIf { it.nsUri == OmgXmi.UML_NS }?.localName
                val name = target.attr(localName = "name").orEmpty()
                chargeCopied(name.length)
                when {
                    targetType == "PrimitiveType" && (name in OmgXmi.LOCAL_PRIMITIVES || name in OmgXmi.STANDARD_PRIMITIVES) ->
                        UmlTypeRef(name = name)
                    targetType != null && targetType in TYPE_TARGETS -> UmlTypeRef(name = name, referencedId = ref.id)
                    else -> {
                        warnings.warn("${label()}: type '${warnings.safe(ref.id)}' is not a classifier; imported without a type")
                        UmlTypeRef(name = "")
                    }
                }
            }
        }

    private sealed interface Bound {
        class Number(
            val value: Int?,
        ) : Bound

        class Symbol(
            val text: String,
        ) : Bound

        data object Invalid : Bound
    }

    private fun multiplicity(
        owner: XElement,
        label: () -> String,
    ): Multiplicity {
        val lowerElement = owner.childNamed("lowerValue")
        val upperElement = owner.childNamed("upperValue")
        if (lowerElement == null && upperElement == null) return Multiplicity()
        var lower = 1
        var lowerSymbol: String? = null
        var upper: Int? = 1
        var upperSymbol: String? = null
        if (lowerElement != null) {
            when (val bound = bound(lowerElement)) {
                is Bound.Number ->
                    if (bound.value !=
                        null
                    ) {
                        lower = bound.value
                    } else {
                        warnings.warn("${label()}: lower bound '*' is not valid; 1 is used")
                    }
                is Bound.Symbol -> lowerSymbol = bound.text
                Bound.Invalid -> warnings.warn("${label()}: lower bound is not readable; 1 is used")
            }
        }
        if (upperElement != null) {
            when (val bound = bound(upperElement)) {
                is Bound.Number -> upper = bound.value
                is Bound.Symbol -> upperSymbol = bound.text
                Bound.Invalid -> warnings.warn("${label()}: upper bound is not readable; 1 is used")
            }
        }
        return Multiplicity(lower = lower, upper = upper, lowerSymbol = lowerSymbol, upperSymbol = upperSymbol)
    }

    private fun bound(element: XElement): Bound {
        val type = element.xmiType?.localName
        if (type == "OpaqueExpression" || (element.attr(localName = "value") == null && element.childNamed("body") != null)) {
            val body =
                element
                    .childNamed("body")
                    ?.text
                    ?.toString()
                    ?.trim()
                    .orEmpty()
            return when {
                body == "*" -> Bound.Number(null)
                body.toIntOrNull() != null -> if (body.toInt() < 0) Bound.Number(null) else Bound.Number(body.toInt())
                isValidMultiplicitySymbol(body) -> Bound.Symbol(body)
                else -> Bound.Invalid
            }
        }
        // A literal without value is 0 (UML default; some tools leave it out).
        val value = element.attr(localName = "value")?.trim() ?: return Bound.Number(0)
        if (value == "*") return Bound.Number(null)
        val number = value.toIntOrNull() ?: return Bound.Invalid
        return if (number < 0) Bound.Number(null) else Bound.Number(number)
    }

    private fun defaultValue(owner: XElement): String? {
        val element = owner.childNamed("defaultValue") ?: return null
        return element.childNamed("body")?.text?.toString() ?: element.attr(localName = "value")
    }

    // ── relationships ──────────────────────────────────────────────────────────

    private class EndInfo(
        val element: XElement,
        val typeId: String,
        val classOwned: Boolean,
        val navigable: Boolean,
        val aggregation: AggregationKind,
    )

    private fun association(element: XElement): UmlAssociation? {
        val name = element.attr(localName = "name")
        val label = { "association '${warnings.safe(name ?: element.xmiAttr("id").orEmpty())}'" }
        checkAttributes(element = element, known = NAMED_ATTRIBUTES + setOf("isDerived", "memberEnd", "navigableOwnedEnd"))
        val id = idOf(element = element, ownerId = "model", hint = "association")
        var endRefs = index.refs(owner = element, feature = "memberEnd", label = label).filterIsInstance<Ref.Id>().distinctBy { it.id }
        if (endRefs.isEmpty()) {
            val owned = element.childrenNamed("ownedEnd").filter { it.xmiAttr("id") != null }
            if (owned.isNotEmpty()) warnings.warn("${label()}: no memberEnd; the ownedEnd order is used")
            endRefs = owned.map { Ref.Id(id = it.xmiAttr("id").orEmpty(), element = it) }
        }
        val navigable =
            index
                .refs(
                    owner = element,
                    feature = "navigableOwnedEnd",
                    label = label,
                ).filterIsInstance<Ref.Id>()
                .mapTo(HashSet()) {
                    it.id
                }
        val ends = ArrayList<EndInfo>()
        for (endRef in endRefs) {
            val end = endRef.element
            val type = index.ref(owner = end, feature = "type", label = label) as? Ref.Id
            if (type == null || type.id !in classifierIds) {
                warnings.warn("${label()} was left out: an end type is no imported classifier")
                return null
            }
            val classOwned = end.parent !== element
            checkChildren(element = end, handled = setOf("type", "lowerValue", "upperValue", "association"))
            ends +=
                EndInfo(
                    element = end,
                    typeId = type.id,
                    classOwned = classOwned,
                    navigable = classOwned || endRef.id in navigable,
                    aggregation =
                        when (end.attr(localName = "aggregation")) {
                            "shared" -> AggregationKind.SHARED
                            "composite" -> AggregationKind.COMPOSITE
                            else -> AggregationKind.NONE
                        },
                )
        }
        if (ends.size < 2) {
            warnings.warn("${label()} was left out: it has fewer than two ends")
            return null
        }
        var aggregation = AggregationKind.NONE
        var ordered: List<EndInfo> = ends
        if (ends.size == 2) {
            val first = ends[0].aggregation
            val second = ends[1].aggregation
            when {
                second != AggregationKind.NONE -> {
                    aggregation = second
                    if (first != AggregationKind.NONE) warnings.warn("${label()}: both ends carry an aggregation; the second end counts")
                }
                first != AggregationKind.NONE -> {
                    aggregation = first
                    ordered = ends.reversed()
                    warnings.warn("${label()}: the aggregation stood on the first end; the ends were swapped to keep it with the part")
                }
            }
        } else if (ends.any { it.aggregation != AggregationKind.NONE }) {
            warnings.warn("${label()}: aggregation of an n-ary association is not imported")
        }
        return UmlAssociation(
            id = id,
            name = name?.takeIf { it.isNotBlank() },
            ends =
                ordered.map { end ->
                    UmlAssociationEnd(
                        typeId = end.typeId,
                        role = end.element.attr(localName = "name")?.takeIf { it.isNotBlank() },
                        multiplicity = multiplicity(owner = end.element, label = label),
                        navigable = end.navigable,
                        ownedByClassifier = end.classOwned,
                    )
                },
            aggregation = aggregation,
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
        )
    }

    private fun generalization(
        element: XElement,
        specificId: String,
    ) {
        val label = { "generalization of '${warnings.safe(specificId)}'" }
        val general = index.ref(owner = element, feature = "general", label = label)
        if (general !is Ref.Id) {
            warnings.warn("${label()} was left out: its general classifier does not resolve")
            return
        }
        checkAttributes(element = element, known = setOf("isSubstitutable"))
        generalizations +=
            UmlGeneralization(
                id = idOf(element = element, ownerId = specificId, hint = "generalization"),
                specificId = specificId,
                generalId = general.id,
                appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
                isSubstitutable = element.attr(localName = "isSubstitutable") != "false",
            )
    }

    private fun realization(
        element: XElement,
        ownerId: String,
    ) {
        val label = { "interface realization of '${warnings.safe(ownerId)}'" }
        val client = index.ref(owner = element, feature = "client", label = label) as? Ref.Id
        val contract =
            (
                index.ref(owner = element, feature = "contract", label = label)
                    ?: index.ref(owner = element, feature = "supplier", label = label)
            ) as? Ref.Id
        if (contract == null) {
            warnings.warn("${label()} was left out: its interface does not resolve")
            return
        }
        realizations +=
            UmlInterfaceRealization(
                id = idOf(element = element, ownerId = ownerId, hint = "realization"),
                implementingId = client?.id ?: ownerId,
                interfaceId = contract.id,
                appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
            )
    }

    private fun dependency(
        element: XElement,
        kind: String,
    ): KumlElement? {
        val name = element.attr(localName = "name")
        val label = { "${kind.lowercase()} '${warnings.safe(name ?: element.xmiAttr("id").orEmpty())}'" }
        checkAttributes(element = element, known = NAMED_ATTRIBUTES)
        val clients = index.refs(owner = element, feature = "client", label = label).filterIsInstance<Ref.Id>()
        val suppliers = index.refs(owner = element, feature = "supplier", label = label).filterIsInstance<Ref.Id>()
        if (clients.isEmpty() || suppliers.isEmpty()) {
            warnings.warn("${label()} was left out: client or supplier does not resolve")
            return null
        }
        if (clients.size > 1 || suppliers.size > 1) warnings.warn("${label()}: only the first client and supplier are imported")
        val id = idOf(element = element, ownerId = "model", hint = kind.lowercase())
        if (kind == "Realization") return UmlRealization(id = id, clientId = clients[0].id, supplierId = suppliers[0].id)
        if (kind != "Dependency") warnings.warn("${label()}: imported as plain dependency")
        return UmlDependency(
            id = id,
            clientId = clients[0].id,
            supplierId = suppliers[0].id,
            name = name?.takeIf { it.isNotBlank() },
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
        )
    }

    private fun comments(into: MutableList<KumlElement>) {
        val links = ArrayList<KumlElement>()
        val commentIds = HashSet<String>()
        for ((element, ownerId) in commentElements) {
            val body = element.childNamed("body")?.text?.toString() ?: element.attr(localName = "body").orEmpty()
            if (body == OmgXmi.RECONSTRUCTED_NOTE) {
                reconstructedMarkers++
                continue
            }
            val id = idOf(element = element, ownerId = ownerId ?: "model", hint = "comment")
            // A repeated xmi:id would make the printer group every link of every twin under each of them (quadratic output).
            if (!commentIds.add(id)) {
                warnings.warn("comment '${warnings.safe(id)}' was left out: its xmi:id is already used by another comment")
                continue
            }
            into += UmlComment(id = id, body = body)
            val targets =
                index
                    .refs(
                        owner = element,
                        feature = "annotatedElement",
                    ) { "comment '${warnings.safe(id)}'" }
                    .filterIsInstance<Ref.Id>()
                    .map { it.id }
                    .distinct()
            val annotated = targets.ifEmpty { listOfNotNull(ownerId) }
            annotated.forEachIndexed { n, target ->
                links += UmlCommentLink(id = linkIdOf(commentId = id, n = n), commentId = id, annotatedElementId = target)
            }
        }
        into += links
    }

    private fun checkGeneralizationCycles() {
        val general = HashMap<String, MutableList<String>>()
        generalizations.forEach { general.getOrPut(it.specificId) { ArrayList() } += it.generalId }
        // 0 unvisited, 1 on the current path, 2 done. Iterative, linear.
        val state = HashMap<String, Int>()
        for (start in general.keys) {
            if (state[start] != null) continue
            val path = ArrayDeque<Pair<String, Iterator<String>>>()
            state[start] = 1
            path.addLast(start to general.getValue(start).iterator())
            while (path.isNotEmpty()) {
                val (node, iterator) = path.last()
                if (!iterator.hasNext()) {
                    state[node] = 2
                    path.removeLast()
                    continue
                }
                val next = iterator.next()
                when (state[next]) {
                    1 -> warnings.warn("generalization cycle through '${warnings.safe(next)}'; imported as it is")
                    null -> {
                        state[next] = 1
                        path.addLast(next to (general[next] ?: emptyList<String>()).iterator())
                    }
                    else -> Unit
                }
            }
        }
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private fun kindOf(element: XElement): String {
        val type = element.xmiType
        val text = if (type != null && element.nsUri.isEmpty()) "${prefixOf(type)}:${type.localName}" else element.localName
        return warnings.safe(text)
    }

    private fun prefixOf(type: XQName): String = if (type.nsUri == OmgXmi.UML_NS) "uml" else "xmi-type"

    private fun flag(
        element: XElement,
        name: String,
    ): Boolean = element.attr(localName = name) == "true"

    private fun visibility(
        element: XElement,
        label: () -> String,
    ): Visibility {
        val value = element.attr(localName = "visibility") ?: return Visibility.UNSPECIFIED
        return when (value) {
            "public" -> Visibility.PUBLIC
            "private" -> Visibility.PRIVATE
            "protected" -> Visibility.PROTECTED
            "package" -> Visibility.PACKAGE
            else -> {
                warnings.warn("${label()}: visibility '${warnings.safe(value)}' is unknown; left unspecified")
                Visibility.UNSPECIFIED
            }
        }
    }

    /** Unknown attributes of other namespaces or of this element kind are counted, not echoed. */
    private fun checkAttributes(
        element: XElement,
        known: Set<String>,
    ) {
        for (attribute in element.attributes) {
            if (attribute.nsUri.startsWith(XElement.XMI_NS_PREFIX)) continue
            if (attribute.nsUri.isEmpty() && attribute.localName in known) continue
            warnings.ignored("attribute ${warnings.safe(attribute.localName)}")
        }
    }

    /** Children of a feature that are neither read by the caller nor in [handled] are counted as left out. */
    private fun checkChildren(
        element: XElement,
        handled: Set<String>,
    ) {
        for (child in element.children) {
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
            } else if (child.localName !in
                handled
            ) {
                warnings.leftOut(kindOf(child))
            }
        }
    }

    /** Id of a comment link: the comment id is cut, the copy is charged before it is made, and the id stays unique. */
    private fun linkIdOf(
        commentId: String,
        n: Int,
    ): String {
        val prefixLength = minOf(commentId.length, MAX_OWNER_ID)
        chargeCopied(prefixLength + LINK_INFIX.length + n.toString().length)
        val base = "${commentId.take(MAX_OWNER_ID)}$LINK_INFIX$n"
        var candidate = base
        if (!usedIds.add(candidate)) {
            var k = nextSuffix[base] ?: 2
            candidate = "$base#$k"
            while (!usedIds.add(candidate)) candidate = "$base#${++k}"
            nextSuffix[base] = k + 1
        }
        return candidate
    }

    private fun idOf(
        element: XElement,
        ownerId: String,
        hint: String,
    ): String {
        element.xmiAttr("id")?.let { return it }
        return generatedIds.getOrPut(element) {
            withoutId++
            val base = "${ownerId.take(MAX_OWNER_ID)}::${hint.take(MAX_HINT)}"
            chargeCopied(base.length)
            var candidate = base
            if (!usedIds.add(candidate)) {
                var n = nextSuffix[base] ?: 2
                candidate = "$base$n"
                while (!usedIds.add(candidate)) candidate = "$base${++n}"
                nextSuffix[base] = n + 1
            }
            candidate
        }
    }

    private companion object {
        const val MAX_HINT = 64
        const val MAX_OWNER_ID = 128
        const val LINK_INFIX = "::link"
    }
}
