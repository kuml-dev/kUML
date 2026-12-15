package dev.kuml.io.xmi

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.note.NoteKind
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.isUntyped

private const val CLASS = "uml:Class"
private const val INTERFACE = "uml:Interface"
private const val PRIMITIVE = "uml:PrimitiveType"

/**
 * Maps the static structure of a kUML model to the [XNode] tree. One instance per export.
 *
 * Order matters: all classifiers (also in packages) are indexed before any feature or relationship is mapped,
 * so that a type or an end may name a classifier declared later.
 */
internal class OmgModelBuilder(
    private val warnings: Warnings,
) {
    private val model = XNode(tag = "uml:Model", xmiType = "uml:Model", rawId = "model")

    private val classifierById = HashMap<String, XNode>()
    private val classifierByName = HashMap<String, XNode>()

    /** Everything a dependency may point to (UML `NamedElement`). */
    private val namedById = HashMap<String, XNode>()

    /** Everything a comment may annotate (UML `Element`). */
    private val elementById = HashMap<String, XNode>()

    private val seenIds = HashSet<String>()
    private val classifiers = mutableListOf<Pair<UmlClassifier, XNode>>()
    private val localPrimitives = LinkedHashMap<String, XNode>()
    private var withMetadata = 0

    fun build(source: KumlModel): XNode {
        setName(node = model, name = source.name, label = "the model")
        val elements = rootElements(source.root)

        elements.forEach { walk(element = it, parent = model, depth = 0) }
        classifiers.forEach { (classifier, node) -> fill(classifier = classifier, node = node) }
        elements.filterIsInstance<UmlAssociation>().forEach(::association)
        elements.filterIsInstance<UmlGeneralization>().forEach(::generalization)
        elements.filterIsInstance<UmlInterfaceRealization>().forEach(::interfaceRealization)
        elements.filterIsInstance<UmlDependency>().forEach(::dependency)
        comments(comments = elements.filterIsInstance<UmlComment>(), links = elements.filterIsInstance<UmlCommentLink>())

        if (model.children.isEmpty() && elements.isNotEmpty()) throw nothingToWrite(elements)

        localPrimitives.values.forEach(model::add)
        if (withMetadata > 0) warnings.warn("kUML metadata of $withMetadata element(s) is not written")
        return model
    }

    private fun rootElements(root: KumlElement): List<KumlElement> =
        when (root) {
            is KumlDiagram -> root.elements
            is UmlElement -> listOf(root)
            else -> throw OmgXmiUnsupportedModelException(message = "OMG XMI export needs a UML model.", unsupported = emptyMap())
        }

    private fun nothingToWrite(elements: List<KumlElement>): OmgXmiUnsupportedModelException {
        val types = elements.groupingBy { it::class.simpleName ?: "element" }.eachCount()
        val list = types.entries.joinToString(", ") { (kind, n) -> "$n x $kind" }
        return OmgXmiUnsupportedModelException(
            message =
                "OMG XMI export (static structure only) has nothing to write: $list. " +
                    "Export a class or package diagram, or use --xmi-dialect eclipse.",
            unsupported = types,
        )
    }

    // ── Phase 1: packages and classifier shells ────────────────────────────────

    private fun walk(
        element: KumlElement,
        parent: XNode,
        depth: Int,
    ) {
        when (element) {
            is UmlPackage -> packageNode(pkg = element, parent = parent, depth = depth + 1)
            is UmlClass -> shell(classifier = element, xmiType = CLASS, parent = parent)
            is UmlInterface -> shell(classifier = element, xmiType = INTERFACE, parent = parent)
            is UmlDataType -> shell(classifier = element, xmiType = "uml:DataType", parent = parent)
            is UmlEnumeration -> shell(classifier = element, xmiType = "uml:Enumeration", parent = parent)
            // Mapped later, from the diagram level.
            is UmlAssociation, is UmlGeneralization, is UmlInterfaceRealization, is UmlDependency,
            is UmlComment, is UmlCommentLink,
            -> if (depth > 0) warnings.leftOut(element::class.simpleName ?: "element")
            else -> warnings.leftOut(element::class.simpleName ?: "element")
        }
    }

    private fun packageNode(
        pkg: UmlPackage,
        parent: XNode,
        depth: Int,
    ) {
        if (depth > OmgXmi.MAX_PACKAGE_DEPTH) {
            throw OmgXmiUnsupportedModelException(
                message = "Packages are nested deeper than ${OmgXmi.MAX_PACKAGE_DEPTH} levels.",
                unsupported = emptyMap(),
            )
        }
        val node = XNode(tag = "packagedElement", xmiType = "uml:Package", rawId = pkg.id)
        val label = label(kind = "package", name = pkg.name)
        register(id = pkg.id, node = node)
        named(node = node, element = pkg, label = label)
        stereotypes(label = label, names = pkg.stereotypes, applied = pkg.appliedStereotypes)
        parent.add(node)
        pkg.members.forEach { walk(element = it, parent = node, depth = depth) }
    }

    private fun shell(
        classifier: UmlClassifier,
        xmiType: String,
        parent: XNode,
    ) {
        val node = XNode(tag = "packagedElement", xmiType = xmiType, rawId = classifier.id)
        val label = label(kind = xmiType.removePrefix("uml:").lowercase(), name = classifier.name)
        register(id = classifier.id, node = node)
        named(node = node, element = classifier, label = label)
        flag(node = node, name = "isAbstract", value = classifier.isAbstract)
        flag(node = node, name = "isFinalSpecialization", value = classifier.isFinalSpecialization)
        flag(node = node, name = "isLeaf", value = classifier.isLeaf)
        classifierById.putIfAbsent(classifier.id, node)
        classifierByName.putIfAbsent(classifier.name, node)
        classifiers += classifier to node
        parent.add(node)
    }

    // ── Phase 2: features ──────────────────────────────────────────────────────

    private fun fill(
        classifier: UmlClassifier,
        node: XNode,
    ) {
        val label = label(kind = node.xmiType.removePrefix("uml:").lowercase(), name = classifier.name)
        when (classifier) {
            is UmlClass -> {
                val templates = classifier.templateParameters.mapTo(HashSet()) { it.name }
                features(
                    owner = node,
                    ownerLabel = label,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    templates = templates,
                )
                classifierExtras(
                    label = label,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                    redefinedClassifierIds = classifier.redefinedClassifierIds,
                )
                stereotypes(label = label, names = classifier.stereotypes, applied = classifier.appliedStereotypes)
                notWritten(label = label, what = "parts", present = classifier.parts.isNotEmpty())
                notWritten(label = label, what = "collaboration uses", present = classifier.collaborationUses.isNotEmpty())
                notWritten(label = label, what = "representation", present = classifier.representationId != null)
            }
            is UmlInterface -> {
                val templates = classifier.templateParameters.mapTo(HashSet()) { it.name }
                features(
                    owner = node,
                    ownerLabel = label,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    templates = templates,
                )
                classifierExtras(
                    label = label,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                    redefinedClassifierIds = classifier.redefinedClassifierIds,
                )
                stereotypes(label = label, names = classifier.stereotypes, applied = classifier.appliedStereotypes)
                notWritten(label = label, what = "collaboration uses", present = classifier.collaborationUses.isNotEmpty())
                notWritten(label = label, what = "representation", present = classifier.representationId != null)
            }
            is UmlDataType -> {
                val templates = classifier.templateParameters.mapTo(HashSet()) { it.name }
                features(
                    owner = node,
                    ownerLabel = label,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    templates = templates,
                )
                classifierExtras(
                    label = label,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                    redefinedClassifierIds = classifier.redefinedClassifierIds,
                )
                stereotypes(label = label, names = classifier.stereotypes, applied = classifier.appliedStereotypes)
            }
            is UmlEnumeration -> {
                classifier.literals.forEach { literal ->
                    val child = XNode(tag = "ownedLiteral", xmiType = "uml:EnumerationLiteral", rawId = literal.id)
                    val literalLabel = label(kind = "literal", name = literal.name)
                    register(id = literal.id, node = child)
                    named(node = child, element = literal, label = literalLabel)
                    stereotypes(label = literalLabel, names = literal.stereotypes, applied = emptyList())
                    node.add(child)
                }
                notWritten(label = label, what = "template parameters", present = classifier.templateParameters.isNotEmpty())
                stereotypes(label = label, names = classifier.stereotypes, applied = classifier.appliedStereotypes)
            }
            else -> Unit
        }
    }

    private fun classifierExtras(
        label: String,
        constraints: List<UmlConstraint>,
        templateParameters: List<*>,
        redefinedClassifierIds: List<String>,
    ) {
        notWritten(label = label, what = "constraints", present = constraints.isNotEmpty())
        notWritten(label = label, what = "template parameters", present = templateParameters.isNotEmpty())
        notWritten(label = label, what = "redefined classifiers", present = redefinedClassifierIds.isNotEmpty())
    }

    private fun features(
        owner: XNode,
        ownerLabel: String,
        attributes: List<UmlProperty>,
        operations: List<UmlOperation>,
        templates: Set<String>,
    ) {
        attributes.forEach { owner.add(property(property = it, ownerLabel = ownerLabel, templates = templates)) }
        operations.forEach { owner.add(operation(operation = it, ownerLabel = ownerLabel, classifierTemplates = templates)) }
    }

    private fun property(
        property: UmlProperty,
        ownerLabel: String,
        templates: Set<String>,
    ): XNode {
        val node = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = property.id)
        val label = "attribute '${warnings.safe(property.name)}' of $ownerLabel"
        register(id = property.id, node = node)
        named(node = node, element = property, label = label)
        flag(node = node, name = "isStatic", value = property.isStatic)
        flag(node = node, name = "isReadOnly", value = property.isReadOnly)
        flag(node = node, name = "isDerived", value = property.isDerived)
        flag(node = node, name = "isDerivedUnion", value = property.isDerivedUnion)
        flag(node = node, name = "isID", value = property.isID)
        flag(node = node, name = "isOrdered", value = property.isOrdered)
        if (!property.isUnique) set(node = node, name = "isUnique", value = "false", label = label)
        flag(node = node, name = "isLeaf", value = property.isLeaf)
        type(owner = node, type = property.type, label = label, templates = templates)
        multiplicity(owner = node, multiplicity = property.multiplicity, label = label)
        property.defaultValue?.let { defaultValue(owner = node, value = it, label = label) }
        notWritten(
            label = label,
            what = "redefinition",
            present =
                property.redefinedProperty != null || property.redefinedPropertyId != null,
        )
        notWritten(label = label, what = "subsetted properties", present = property.subsettedProperties.isNotEmpty())
        stereotypes(label = label, names = property.stereotypes, applied = property.appliedStereotypes)
        return node
    }

    private fun operation(
        operation: UmlOperation,
        ownerLabel: String,
        classifierTemplates: Set<String>,
    ): XNode {
        val node = XNode(tag = "ownedOperation", xmiType = "uml:Operation", rawId = operation.id)
        val label = "operation '${warnings.safe(operation.name)}' of $ownerLabel"
        val templates = classifierTemplates + operation.templateParameters.map { it.name }
        register(id = operation.id, node = node)
        named(node = node, element = operation, label = label)
        flag(node = node, name = "isAbstract", value = operation.isAbstract)
        flag(node = node, name = "isStatic", value = operation.isStatic)
        flag(node = node, name = "isQuery", value = operation.isQuery)
        flag(node = node, name = "isLeaf", value = operation.isLeaf)
        if (operation.concurrency != CallConcurrencyKind.SEQUENTIAL) {
            set(node = node, name = "concurrency", value = operation.concurrency.name.lowercase(), label = label)
        }
        operation.parameters.forEach { node.add(parameter(parameter = it, operationLabel = label, templates = templates)) }
        returnParameter(node = node, operation = operation, label = label, templates = templates)
        notWritten(label = label, what = "raised exceptions", present = operation.raisedExceptions.isNotEmpty())
        notWritten(
            label = label,
            what = "redefinition",
            present =
                operation.redefinedOperations.isNotEmpty() || operation.redefinedOperationIds.isNotEmpty(),
        )
        notWritten(label = label, what = "template parameters", present = operation.templateParameters.isNotEmpty())
        notWritten(label = label, what = "parameter sets", present = operation.parameterSets.isNotEmpty())
        notWritten(label = label, what = "methods", present = operation.methodIds.isNotEmpty())
        stereotypes(label = label, names = operation.stereotypes, applied = operation.appliedStereotypes)
        return node
    }

    /** `returnType` becomes a `return` parameter, unless the operation declares one itself. */
    private fun returnParameter(
        node: XNode,
        operation: UmlOperation,
        label: String,
        templates: Set<String>,
    ) {
        val returnType = operation.returnType ?: return
        val declared = operation.parameters.firstOrNull { it.direction == ParameterDirection.RETURN }
        if (declared != null) {
            notWritten(label = label, what = "return type that differs from its return parameter", present = declared.type != returnType)
            return
        }
        val result = XNode(tag = "ownedParameter", xmiType = "uml:Parameter", rawId = "${operation.id}::return")
        set(node = result, name = "direction", value = "return", label = label)
        type(owner = result, type = returnType, label = "the return type of $label", templates = templates)
        node.add(result)
    }

    private fun parameter(
        parameter: UmlParameter,
        operationLabel: String,
        templates: Set<String>,
    ): XNode {
        val node = XNode(tag = "ownedParameter", xmiType = "uml:Parameter", rawId = parameter.id)
        val label = "parameter '${warnings.safe(parameter.name)}' of $operationLabel"
        register(id = parameter.id, node = node)
        setName(node = node, name = parameter.name, label = label)
        if (parameter.visibility != Visibility.PUBLIC) visibility(node = node, visibility = parameter.visibility, label = label)
        if (parameter.direction !=
            ParameterDirection.IN
        ) {
            set(node = node, name = "direction", value = parameter.direction.name.lowercase(), label = label)
        }
        parameter.effect?.let { set(node = node, name = "effect", value = it.name.lowercase(), label = label) }
        flag(node = node, name = "isException", value = parameter.isException)
        flag(node = node, name = "isStream", value = parameter.isStream)
        flag(node = node, name = "isOrdered", value = parameter.isOrdered)
        if (!parameter.isUnique) set(node = node, name = "isUnique", value = "false", label = label)
        countMetadata(parameter.metadata)
        type(owner = node, type = parameter.type, label = label, templates = templates)
        multiplicity(owner = node, multiplicity = parameter.multiplicity, label = label)
        parameter.defaultValue?.let { defaultValue(owner = node, value = it, label = label) }
        stereotypes(label = label, names = parameter.stereotypes, applied = parameter.appliedStereotypes)
        return node
    }

    /** Adds the `<type>` child: an exported classifier, a primitive type, or nothing with a warning. */
    private fun type(
        owner: XNode,
        type: UmlTypeRef,
        label: String,
        templates: Set<String>,
    ) {
        if (type.isUntyped) return
        val byId = type.referencedId?.let { classifierById[it] }
        val isTemplateParameter = byId == null && type.name in templates
        val classifier = byId ?: if (isTemplateParameter) null else classifierByName[type.name]
        when {
            classifier != null -> owner.ref(tag = "type", target = classifier)
            !isTemplateParameter && type.name in OmgXmi.STANDARD_PRIMITIVES ->
                owner.children += XChild.Href(tag = "type", xmiType = PRIMITIVE, href = OmgXmi.PRIMITIVE_TYPES + type.name)
            !isTemplateParameter && type.name in OmgXmi.LOCAL_PRIMITIVES -> owner.ref(tag = "type", target = localPrimitive(type.name))
            else ->
                warnings.warn(
                    "type '${warnings.safe(type.name)}' of $label resolves to no exported classifier; written without a type",
                )
        }
    }

    private fun localPrimitive(name: String): XNode =
        localPrimitives.getOrPut(name) {
            XNode(tag = "packagedElement", xmiType = PRIMITIVE, rawId = "primitive.$name").also { it.attributes += "name" to name }
        }

    private fun multiplicity(
        owner: XNode,
        multiplicity: Multiplicity,
        label: String,
    ) {
        val lowerSymbol = multiplicity.lowerSymbol
        val upperSymbol = multiplicity.upperSymbol
        if (lowerSymbol == null && upperSymbol == null && multiplicity.lower == 1 && multiplicity.upper == 1) return
        owner.add(
            if (lowerSymbol != null) {
                expression(tag = "lowerValue", rawId = "${owner.rawId}::lower", body = lowerSymbol, label = label)
            } else {
                literal(
                    tag = "lowerValue",
                    xmiType = "uml:LiteralInteger",
                    rawId = "${owner.rawId}::lower",
                    value = multiplicity.lower.toString(),
                    label = label,
                )
            },
        )
        owner.add(
            if (upperSymbol != null) {
                expression(tag = "upperValue", rawId = "${owner.rawId}::upper", body = upperSymbol, label = label)
            } else {
                val upper = multiplicity.upper?.toString() ?: "*"
                literal(
                    tag = "upperValue",
                    xmiType = "uml:LiteralUnlimitedNatural",
                    rawId = "${owner.rawId}::upper",
                    value = upper,
                    label = label,
                )
            },
        )
    }

    private fun literal(
        tag: String,
        xmiType: String,
        rawId: String,
        value: String,
        label: String,
    ): XNode = XNode(tag = tag, xmiType = xmiType, rawId = rawId).also { set(node = it, name = "value", value = value, label = label) }

    private fun expression(
        tag: String,
        rawId: String,
        body: String,
        label: String,
    ): XNode =
        XNode(tag = tag, xmiType = "uml:OpaqueExpression", rawId = rawId).also {
            it.children += XChild.Text(tag = "body", value = sanitize(value = body, label = label))
        }

    private fun defaultValue(
        owner: XNode,
        value: String,
        label: String,
    ) {
        owner.add(expression(tag = "defaultValue", rawId = "${owner.rawId}::default", body = value, label = label))
    }

    // ── Phase 3: relationships and comments ────────────────────────────────────

    private fun association(association: UmlAssociation) {
        val label = label(kind = "association", name = association.name ?: association.id)
        countMetadata(association.metadata)
        val ends = association.ends
        val types = ends.map { classifierById[it.typeId] ?: classifierByName[it.typeId] }
        if (ends.size < 2 || types.any { it == null }) {
            val reason = if (ends.size < 2) "it has fewer than two ends" else "an end type is no exported classifier"
            warnings.warn("$label was left out: $reason")
            return
        }
        val binary = ends.size == 2
        val node = XNode(tag = "packagedElement", xmiType = "uml:Association", rawId = association.id)
        register(id = association.id, node = node)
        association.name?.takeIf { it.isNotBlank() }?.let { setName(node = node, name = it, label = label) }
        notWritten(
            label = label,
            what = "aggregation of an n-ary association",
            present =
                !binary && association.aggregation != AggregationKind.NONE,
        )

        val memberEnds = mutableListOf<XNode>()
        val ownedEnds = mutableListOf<XNode>()
        val navigableEnds = mutableListOf<XNode>()
        ends.forEachIndexed { index, end ->
            val owner = if (binary && end.ownedByClassifier) types[1 - index] else null
            val tag = if (owner != null) "ownedAttribute" else "ownedEnd"
            val property = XNode(tag = tag, xmiType = "uml:Property", rawId = "${association.id}::end$index")
            end.role?.takeIf { it.isNotBlank() }?.let { setName(node = property, name = it, label = label) }
            // UML 2.5.1: the aggregation belongs to the property typed by the part, which is the second end.
            if (binary && index == 1 && association.aggregation != AggregationKind.NONE) {
                set(node = property, name = "aggregation", value = association.aggregation.name.lowercase(), label = label)
            }
            property.ref(tag = "type", target = checkNotNull(types[index]))
            multiplicity(owner = property, multiplicity = end.multiplicity, label = label)
            memberEnds += property
            if (owner != null) {
                property.ref(tag = "association", target = node)
                owner.add(property)
                notWritten(label = label, what = "non-navigability of an end owned by a classifier", present = !end.navigable)
            } else {
                ownedEnds += property
                if (end.navigable) navigableEnds += property
            }
            notWritten(label = label, what = "ownership of an n-ary end by a classifier", present = !binary && end.ownedByClassifier)
            notWritten(label = label, what = "qualifiers", present = end.qualifiers.isNotEmpty())
        }
        memberEnds.forEach { node.ref(tag = "memberEnd", target = it) }
        ownedEnds.forEach(node::add)
        navigableEnds.forEach { node.ref(tag = "navigableOwnedEnd", target = it) }
        stereotypes(label = label, names = association.stereotypes, applied = association.appliedStereotypes)
        model.add(node)
    }

    private fun generalization(generalization: UmlGeneralization) {
        countMetadata(generalization.metadata)
        val specific = classifierById[generalization.specificId]
        val general = classifierById[generalization.generalId]
        val label = label(kind = "generalization", name = generalization.id)
        if (specific == null || general == null) {
            warnings.warn("$label was left out: an end is no exported classifier")
            return
        }
        val node = XNode(tag = "generalization", xmiType = "uml:Generalization", rawId = generalization.id)
        register(id = generalization.id, node = node, isNamed = false)
        if (!generalization.isSubstitutable) set(node = node, name = "isSubstitutable", value = "false", label = label)
        node.ref(tag = "general", target = general)
        stereotypes(label = label, names = emptyList(), applied = generalization.appliedStereotypes)
        specific.add(node)
    }

    private fun interfaceRealization(realization: UmlInterfaceRealization) {
        countMetadata(realization.metadata)
        val implementing = classifierById[realization.implementingId]
        val contract = classifierById[realization.interfaceId]
        val label = label(kind = "interface realization", name = realization.id)
        if (implementing?.xmiType != CLASS || contract?.xmiType != INTERFACE) {
            warnings.warn("$label was left out: it needs an exported class and an exported interface")
            return
        }
        val node = XNode(tag = "interfaceRealization", xmiType = "uml:InterfaceRealization", rawId = realization.id)
        register(id = realization.id, node = node)
        node.ref(tag = "client", target = implementing)
        node.ref(tag = "supplier", target = contract)
        node.ref(tag = "contract", target = contract)
        stereotypes(label = label, names = emptyList(), applied = realization.appliedStereotypes)
        implementing.add(node)
    }

    private fun dependency(dependency: UmlDependency) {
        countMetadata(dependency.metadata)
        val client = namedById[dependency.clientId]
        val supplier = namedById[dependency.supplierId]
        val label = label(kind = "dependency", name = dependency.name ?: dependency.id)
        if (client == null || supplier == null) {
            warnings.warn("$label was left out: an end is not exported")
            return
        }
        val node = XNode(tag = "packagedElement", xmiType = "uml:Dependency", rawId = dependency.id)
        register(id = dependency.id, node = node)
        dependency.name?.takeIf { it.isNotBlank() }?.let { setName(node = node, name = it, label = label) }
        node.ref(tag = "client", target = client)
        node.ref(tag = "supplier", target = supplier)
        stereotypes(label = label, names = emptyList(), applied = dependency.appliedStereotypes)
        model.add(node)
    }

    private fun comments(
        comments: List<UmlComment>,
        links: List<UmlCommentLink>,
    ) {
        val nodes =
            comments.map { comment ->
                countMetadata(comment.metadata)
                val node = XNode(tag = "ownedComment", xmiType = "uml:Comment", rawId = comment.id)
                register(id = comment.id, node = node, isNamed = false)
                node.children +=
                    XChild.Text(tag = "body", value = sanitize(value = comment.body, label = label(kind = "comment", name = comment.id)))
                model.add(node)
                comment to node
            }
        val commentIds = comments.mapTo(HashSet()) { it.id }
        val linksByComment = links.groupBy { it.commentId }
        links.forEach { countMetadata(it.metadata) }
        links.filter { it.commentId !in commentIds }.forEach {
            warnings.warn("${label(kind = "comment link", name = it.id)} was left out: its comment does not exist")
        }
        nodes.forEach { (comment, node) ->
            linksByComment[comment.id].orEmpty().forEach { link ->
                val target = elementById[link.annotatedElementId]
                if (target != null) {
                    node.ref(tag = "annotatedElement", target = target)
                } else {
                    warnings.warn(
                        "${label(kind = "comment", name = comment.id)}: the annotated element " +
                            "'${warnings.safe(link.annotatedElementId)}' is not exported",
                    )
                }
            }
        }
        if (comments.any { it.kind != NoteKind.NOTE || it.placement != null || it.pin != null }) {
            warnings.warn("note kind and note placement are not written")
        }
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private fun register(
        id: String,
        node: XNode,
        isNamed: Boolean = true,
    ) {
        if (!seenIds.add(id)) {
            warnings.warn("duplicate id '${warnings.safe(id)}': references go to the first element with it")
            return
        }
        elementById[id] = node
        if (isNamed) namedById[id] = node
    }

    private fun label(
        kind: String,
        name: String,
    ): String = "$kind '${warnings.safe(name)}'"

    private fun named(
        node: XNode,
        element: UmlNamedElement,
        label: String,
    ) {
        setName(node = node, name = element.name, label = label)
        visibility(node = node, visibility = element.visibility, label = label)
        countMetadata(element.metadata)
    }

    private fun setName(
        node: XNode,
        name: String,
        label: String,
    ) {
        if (name.isNotEmpty()) set(node = node, name = "name", value = name, label = label)
    }

    private fun visibility(
        node: XNode,
        visibility: Visibility,
        label: String,
    ) {
        if (visibility != Visibility.UNSPECIFIED) set(node = node, name = "visibility", value = visibility.name.lowercase(), label = label)
    }

    private fun flag(
        node: XNode,
        name: String,
        value: Boolean,
    ) {
        if (value) node.attributes += name to "true"
    }

    private fun set(
        node: XNode,
        name: String,
        value: String,
        label: String,
    ) {
        node.attributes += name to sanitize(value = value, label = label)
    }

    private fun sanitize(
        value: String,
        label: String,
    ): String =
        XmlEscaping.sanitize(s = value) { count ->
            warnings.warn("$count invalid XML character(s) in $label replaced by U+FFFD")
        }

    private fun countMetadata(metadata: Map<String, *>) {
        if (metadata.isNotEmpty()) withMetadata++
    }

    private fun stereotypes(
        label: String,
        names: List<String>,
        applied: List<AppliedStereotype>,
    ) {
        notWritten(label = label, what = "stereotypes", present = names.isNotEmpty() || applied.isNotEmpty())
    }

    private fun notWritten(
        label: String,
        what: String,
        present: Boolean,
    ) {
        if (present) warnings.warn("$label: $what not written")
    }
}
