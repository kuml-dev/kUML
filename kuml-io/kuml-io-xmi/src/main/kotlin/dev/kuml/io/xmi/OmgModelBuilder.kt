package dev.kuml.io.xmi

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.note.NoteKind
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.Stereotypable
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlConstraintKind
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateParameterKind
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.isUntyped
import dev.kuml.uml.resolveEnd

private const val CLASS = "uml:Class"
private const val INTERFACE = "uml:Interface"
private const val COMPONENT = "uml:Component"
private const val PRIMITIVE = "uml:PrimitiveType"
private const val ASSOCIATION_CLASS = "uml:AssociationClass"
private const val MAX_STUB_ID_CHARS = 96
private const val INSTANCE = "uml:InstanceSpecification"
private const val RECONSTRUCTED_NOTE = "Reconstructed by kUML from instance data; not declared in the diagram."

/**
 * Maps the static structure and the instances of a kUML model to the [XNode] tree. One instance per export.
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

    /** Owner id to its template signature node, and to the formal parameters of that signature by name. */
    private val signatureByOwnerId = HashMap<String, XNode>()
    private val formalsByOwnerId = HashMap<String, Map<String, XNode>>()
    private val generalizationNodeById = HashMap<String, XNode>()
    private val associationClasses = mutableListOf<Pair<UmlAssociationClass, XNode>>()
    private val instances = mutableListOf<Pair<UmlInstanceSpecification, XNode>>()
    private val instanceById = HashMap<String, XNode>()

    /** Association id to its member end properties, each with the node of its type. */
    private val endsByAssociationId = HashMap<String, List<Pair<XNode, XNode>>>()

    private val seenIds = HashSet<String>()
    private val classifiers = mutableListOf<Pair<UmlClassifier, XNode>>()
    private val stateMachines = mutableListOf<Triple<UmlStateMachine, XNode, Int>>()
    private val activities = mutableListOf<OmgActivityBuilder.Shell>()
    private val activityNodes = mutableListOf<UmlActivityNode>()
    private val activityEdges = mutableListOf<UmlActivityEdge>()
    private val interactions = mutableListOf<OmgInteractionBuilder.Shell>()
    private val localPrimitives = LinkedHashMap<String, XNode>()
    private var withMetadata = 0
    private var componentCount = 0

    /** Nested component id to the id of the component that holds it (first one wins). */
    private val componentParents = HashMap<String, String>()
    private val components =
        OmgComponentBuilder(
            warnings = warnings,
            registerNode = { id, node, isNamed -> register(id = id, node = node, isNamed = isNamed) },
            nameNode = { node, element, label -> named(node = node, element = element, label = label) },
            applyStereotypes = { label, names, applied, node, metaclass ->
                stereotypes(label = label, names = names, applied = applied, node = node, metaclass = metaclass)
            },
            countMetadata = ::countMetadata,
            setAttribute = { node, name, value, label -> set(node = node, name = name, value = value, label = label) },
            typeNode = { owner, type, label -> type(owner = owner, type = type, label = label, templates = emptyMap()) },
            multiplicityNode = { owner, multiplicity, label -> multiplicity(owner = owner, multiplicity = multiplicity, label = label) },
            classifierNodeOf = { classifierById[it] },
            elementNodeOf = { elementById[it] },
        )

    private val deployment =
        OmgDeploymentBuilder(
            warnings = warnings,
            model = model,
            registerNode = { id, node, isNamed -> register(id = id, node = node, isNamed = isNamed) },
            nameNode = { node, element, label -> named(node = node, element = element, label = label) },
            applyStereotypes = { label, names, applied, node, metaclass ->
                stereotypes(label = label, names = names, applied = applied, node = node, metaclass = metaclass)
            },
            countMetadata = ::countMetadata,
            setAttribute = { node, name, value, label -> set(node = node, name = name, value = value, label = label) },
            elementNodeOf = { elementById[it] },
            nestedClassifier = ::nestedClassifier,
        )

    /** Classes rebuilt from instance data, by classifier id or, without an id, by name (UML-0086). */
    private val synthesizedClassifiers = LinkedHashMap<String, XNode>()

    /** Associations rebuilt for links whose association is not declared, by their two classes, role names and navigability. */
    private val linkAssociationCache = HashMap<LinkAssociationKey, XNode>()
    private var linkAssociationCounter = 0

    private data class LinkAssociationKey(
        val source: XNode,
        val target: XNode,
        val sourceRole: String?,
        val targetRole: String?,
        val navigable: Boolean,
    )

    /** Stereotype definitions and the applications on mapped elements, collected while mapping (UML-0086, profiles). */
    private val stereotypeDefinitions = mutableListOf<UmlStereotype>()
    private val pendingApplications = mutableListOf<PendingApplication>()

    fun build(source: KumlModel): OmgDocument {
        setName(node = model, name = source.name, label = "the model")
        val elements = rootElements(source.root)

        components.explicitRealizations =
            elements.filterIsInstance<UmlInterfaceRealization>().mapTo(HashSet()) { it.implementingId to it.interfaceId }
        elements.forEach { walk(element = it, parent = model, depth = 0) }
        classifiers.forEach { (classifier, node) -> fill(classifier = classifier, node = node) }
        val machineBuilder =
            OmgStateMachineBuilder(
                warnings = warnings,
                registerNode = { id, node, isNamed -> register(id = id, node = node, isNamed = isNamed) },
                nameNode = { node, element, label -> named(node = node, element = element, label = label) },
                sanitizeText = ::sanitize,
                applyStereotypes = { label, names, applied, node, metaclass ->
                    stereotypes(label = label, names = names, applied = applied, node = node, metaclass = metaclass)
                },
                countMetadata = ::countMetadata,
                setAttribute = { node, name, value, label -> set(node = node, name = name, value = value, label = label) },
            )
        stateMachines.forEach { (machine, node, depth) -> machineBuilder.fill(machine = machine, node = node, depth = depth) }
        machineBuilder.events.forEach(model::add)
        val activityBuilder =
            OmgActivityBuilder(
                warnings = warnings,
                registerNode = { id, node, isNamed -> register(id = id, node = node, isNamed = isNamed) },
                nameNode = { node, element, label -> named(node = node, element = element, label = label) },
                sanitizeText = ::sanitize,
                applyStereotypes = { label, names, applied, node, metaclass ->
                    stereotypes(label = label, names = names, applied = applied, node = node, metaclass = metaclass)
                },
                countMetadata = ::countMetadata,
                setAttribute = { node, name, value, label -> set(node = node, name = name, value = value, label = label) },
                parameterNode = {
                    parameter,
                    ownerLabel,
                    ->
                    parameter(parameter = parameter, operationLabel = ownerLabel, templates = emptyMap())
                },
                typeByName = { owner, typeName, label ->
                    type(owner = owner, type = UmlTypeRef(name = typeName), label = label, templates = emptyMap())
                },
                multiplicityNode = {
                    owner,
                    multiplicity,
                    label,
                    ->
                    multiplicity(owner = owner, multiplicity = multiplicity, label = label)
                },
                signalNode = { name, label -> machineBuilder.signal(name = name, label = label) },
                signalEventNode = { name, label -> machineBuilder.signalEvent(text = name, label = label) },
                timeEventNode = { id, text, label -> machineBuilder.textTimeEvent(id = id, text = text, label = label) },
                exceptionTypeNode = { handlerId, index, name -> exceptionType(handlerId = handlerId, index = index, name = name) },
                featureNode = {
                    className,
                    featureName,
                    ->
                    classifierByName[className]?.let { findAttribute(classifier = it, name = featureName) }
                },
            )
        // Wave 79: signals and events created by the activity export go after those of the state machines.
        val machineEventCount = machineBuilder.events.size
        if (activities.isEmpty()) {
            activityNodes.forEach { _ -> warnings.leftOut("UmlActivityNode") }
            activityEdges.forEach { _ -> warnings.leftOut("UmlActivityEdge") }
        } else {
            activityBuilder.fill(
                shells = activities,
                nodes = activityNodes,
                edges = activityEdges,
                grouped = ActivityFrames.mode(elements) == ActivityFrames.Mode.GROUPED,
            )
        }
        machineBuilder.events.drop(machineEventCount).forEach(model::add)
        // Wave D1: stub classes of exception types that match no exported class.
        exceptionStubs.forEach(model::add)
        val interactionBuilder =
            OmgInteractionBuilder(
                warnings = warnings,
                registerNode = { id, node, isNamed -> register(id = id, node = node, isNamed = isNamed) },
                nameNode = { node, element, label -> named(node = node, element = element, label = label) },
                sanitizeText = ::sanitize,
                applyStereotypes = { label, names, applied, node, metaclass ->
                    stereotypes(label = label, names = names, applied = applied, node = node, metaclass = metaclass)
                },
                countMetadata = ::countMetadata,
                setAttribute = { node, name, value, label -> set(node = node, name = name, value = value, label = label) },
                classifierOf = { ref -> ref.referencedId?.let(classifierById::get) ?: classifierByName[ref.name] },
            )
        interactions.forEach(interactionBuilder::fill)
        components.finish(elements.filterIsInstance<UmlConnector>())
        components.modelChildren.forEach(model::add)
        elements.filterIsInstance<UmlAssociation>().forEach(::association)
        associationClasses.forEach { (associationClass, node) -> associationClass(associationClass = associationClass, node = node) }
        elements.filterIsInstance<UmlGeneralization>().forEach(::generalization)
        GeneralizationSets.setsOf(elements).forEach(::generalizationSet)
        elements.filterIsInstance<UmlInterfaceRealization>().forEach(::interfaceRealization)
        elements.filterIsInstance<UmlDependency>().forEach(::dependency)
        elements.filterIsInstance<UmlManifestation>().forEach(deployment::manifestation)
        elements.filterIsInstance<UmlCommunicationPath>().forEach(deployment::communicationPath)
        deployment.finish()
        deployment.finishSpecifications()
        elements.filterIsInstance<UmlTemplateBinding>().forEach(::templateBinding)
        reconstructInstanceClassifiers()
        instances.forEach { (instance, node) -> fillInstance(instance = instance, node = node) }
        elements.filterIsInstance<UmlLink>().forEach(::link)
        comments(comments = elements.filterIsInstance<UmlComment>(), links = elements.filterIsInstance<UmlCommentLink>())
        activityBuilder.resolveRepresents { elementById[it] }
        resolveAssociationActions(activityBuilder = activityBuilder, elements = elements)
        val profiles =
            OmgProfileBuilder(
                warnings = warnings,
                modelName = source.name,
                writeTag = { tag, label -> property(property = tag, ownerLabel = label, templates = emptyMap()) },
                sanitize = ::sanitize,
            ).build(definitions = stereotypeDefinitions, pending = pendingApplications)
        profiles.modelChildren.forEach(model::add)

        if (model.children.isEmpty() && elements.isNotEmpty()) throw nothingToWrite(elements)

        localPrimitives.values.forEach(model::add)
        if (withMetadata > 0) warnings.warn("kUML metadata of $withMetadata element(s) is not written")
        return OmgDocument(model = model, applications = profiles.applications, namespaces = profiles.namespaces)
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
                "OMG XMI export (${OmgXmi.SCOPE_TEXT}) has nothing to write: $list. " +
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
            is UmlAssociationClass ->
                associationClasses +=
                    element to shell(classifier = element, xmiType = ASSOCIATION_CLASS, parent = parent)
            is UmlInstanceSpecification -> instanceShell(instance = element, parent = parent)
            is UmlStereotype -> stereotypeDefinitions += element
            is UmlStateMachine -> stateMachineShell(machine = element, parent = parent, depth = depth)
            is UmlActivity -> activityShell(activity = element, parent = parent)
            is UmlActivityNode -> activityNodes += element
            is UmlActivityEdge -> activityEdges += element
            is UmlInteraction -> interactionShell(interaction = element, parent = parent)
            is UmlComponent -> componentShell(component = element, parent = parent, depth = depth + 1, parentId = null)
            is UmlCollaboration -> shell(classifier = element, xmiType = "uml:Collaboration", parent = parent)
            is UmlNode -> deployment.nodeShell(root = element, parent = parent)
            is UmlArtifact -> deployment.artifactShell(artifact = element, parent = parent)
            is UmlDeploymentSpecification -> deployment.specification(spec = element, parent = parent)
            // Derived from the specification's deployment; nothing is lost.
            is UmlDeploymentSpecLink -> Unit
            // Found by GeneralizationSets.setsOf, also inside packages.
            is UmlGeneralizationSet -> Unit
            // Mapped later, from the diagram level.
            is UmlAssociation, is UmlGeneralization, is UmlInterfaceRealization, is UmlDependency,
            is UmlComment, is UmlCommentLink, is UmlTemplateBinding, is UmlLink, is UmlConnector,
            is UmlManifestation, is UmlCommunicationPath,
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
        stereotypes(label = label, names = pkg.stereotypes, applied = pkg.appliedStereotypes, node = node, metaclass = "Package")
        parent.add(node)
        pkg.members.forEach { walk(element = it, parent = node, depth = depth) }
    }

    private fun stateMachineShell(
        machine: UmlStateMachine,
        parent: XNode,
        depth: Int,
    ) {
        val node = XNode(tag = "packagedElement", xmiType = "uml:StateMachine", rawId = machine.id)
        val label = label(kind = "state machine", name = machine.name)
        register(id = machine.id, node = node)
        named(node = node, element = machine, label = label)
        stereotypes(
            label = label,
            names = machine.stereotypes,
            applied = machine.appliedStereotypes,
            node = node,
            metaclass = "StateMachine",
        )
        parent.add(node)
        stateMachines += Triple(machine, node, depth + 1)
    }

    private fun activityShell(
        activity: UmlActivity,
        parent: XNode,
    ) {
        val node = XNode(tag = "packagedElement", xmiType = "uml:Activity", rawId = activity.id)
        val label = label(kind = "activity", name = activity.name)
        register(id = activity.id, node = node)
        named(node = node, element = activity, label = label)
        stereotypes(label = label, names = activity.stereotypes, applied = activity.appliedStereotypes, node = node, metaclass = "Activity")
        parent.add(node)
        activities += OmgActivityBuilder.Shell(activity = activity, node = node, parent = parent)
    }

    private fun interactionShell(
        interaction: UmlInteraction,
        parent: XNode,
    ) {
        val node = XNode(tag = "packagedElement", xmiType = "uml:Interaction", rawId = interaction.id)
        val label = label(kind = "interaction", name = interaction.name)
        register(id = interaction.id, node = node)
        named(node = node, element = interaction, label = label)
        stereotypes(label = label, names = interaction.stereotypes, applied = emptyList(), node = node, metaclass = "Interaction")
        parent.add(node)
        interactions += OmgInteractionBuilder.Shell(interaction = interaction, node = node, parent = parent)
    }

    private fun componentShell(
        component: UmlComponent,
        parent: XNode,
        depth: Int,
        parentId: String?,
    ) {
        if (depth > OmgXmi.MAX_PACKAGE_DEPTH) {
            throw OmgXmiUnsupportedModelException(
                message = "Components are nested deeper than ${OmgXmi.MAX_PACKAGE_DEPTH} levels.",
                unsupported = emptyMap(),
            )
        }
        if (componentCount >= OmgComponentBuilder.MAX_COMPONENTS) {
            if (componentCount == OmgComponentBuilder.MAX_COMPONENTS) {
                warnings.warn("more than ${OmgComponentBuilder.MAX_COMPONENTS} components; the rest is left out")
            }
            componentCount++
            warnings.leftOut("UmlComponent")
            return
        }
        componentCount++
        val node = shell(classifier = component, xmiType = "uml:Component", parent = parent)
        if (parentId != null) componentParents.putIfAbsent(component.id, parentId)
        component.nestedComponents.forEach { componentShell(component = it, parent = node, depth = depth + 1, parentId = component.id) }
    }

    private fun shell(
        classifier: UmlClassifier,
        xmiType: String,
        parent: XNode,
    ): XNode {
        val node = XNode(tag = "packagedElement", xmiType = xmiType, rawId = classifier.id)
        val label = classifierLabel(node = node, name = classifier.name)
        register(id = classifier.id, node = node)
        named(node = node, element = classifier, label = label)
        flag(node = node, name = "isAbstract", value = classifier.isAbstract)
        flag(node = node, name = "isFinalSpecialization", value = classifier.isFinalSpecialization)
        flag(node = node, name = "isLeaf", value = classifier.isLeaf)
        classifierById.putIfAbsent(classifier.id, node)
        classifierByName.putIfAbsent(classifier.name, node)
        classifiers += classifier to node
        parent.add(node)
        return node
    }

    private fun metaclassOf(classifier: UmlClassifier): String? =
        when (classifier) {
            is UmlAssociationClass -> "AssociationClass"
            is UmlClass -> "Class"
            is UmlComponent -> "Component"
            is UmlCollaboration -> "Collaboration"
            is UmlInterface -> "Interface"
            is UmlDataType -> "DataType"
            is UmlEnumeration -> "Enumeration"
            else -> null
        }

    private fun classifierLabel(
        node: XNode,
        name: String,
    ): String =
        label(
            kind =
                if (node.xmiType ==
                    ASSOCIATION_CLASS
                ) {
                    "association class"
                } else {
                    node.xmiType.removePrefix("uml:").lowercase()
                },
            name = name,
        )

    // ── Phase 2: features ──────────────────────────────────────────────────────

    private fun fill(
        classifier: UmlClassifier,
        node: XNode,
    ) {
        val label = classifierLabel(node = node, name = classifier.name)
        when (classifier) {
            is UmlClass -> {
                structured(
                    node = node,
                    label = label,
                    classifier = classifier,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                )
                notWritten(label = label, what = "redefined classifiers", present = classifier.redefinedClassifierIds.isNotEmpty())
                components.fillParts(owner = classifier, node = node, ownerLabel = label)
                components.queueUses(owner = classifier, node = node, label = label)
            }
            is UmlComponent -> {
                structured(
                    node = node,
                    label = label,
                    classifier = classifier,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    constraints = emptyList(),
                    templateParameters = classifier.templateParameters,
                )
                components.fillComponent(component = classifier, node = node, parentId = componentParents[classifier.id])
                components.queueUses(owner = classifier, node = node, label = label)
            }
            is UmlCollaboration -> {
                components.fillCollaboration(collaboration = classifier, node = node)
                components.queueUses(owner = classifier, node = node, label = label)
            }
            is UmlInterface -> {
                structured(
                    node = node,
                    label = label,
                    classifier = classifier,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                )
                notWritten(label = label, what = "redefined classifiers", present = classifier.redefinedClassifierIds.isNotEmpty())
                components.queueUses(owner = classifier, node = node, label = label)
            }
            is UmlDataType -> {
                structured(
                    node = node,
                    label = label,
                    classifier = classifier,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                )
                notWritten(label = label, what = "redefined classifiers", present = classifier.redefinedClassifierIds.isNotEmpty())
            }
            is UmlAssociationClass ->
                structured(
                    node = node,
                    label = label,
                    classifier = classifier,
                    attributes = classifier.attributes,
                    operations = classifier.operations,
                    constraints = classifier.constraints,
                    templateParameters = classifier.templateParameters,
                )
            is UmlEnumeration -> {
                templateSignature(
                    owner = node,
                    ownerId = classifier.id,
                    params = classifier.templateParameters,
                    operation = false,
                    label = label,
                )
                classifier.literals.forEach { literal ->
                    val child = XNode(tag = "ownedLiteral", xmiType = "uml:EnumerationLiteral", rawId = literal.id)
                    val literalLabel = label(kind = "literal", name = literal.name)
                    register(id = literal.id, node = child)
                    named(node = child, element = literal, label = literalLabel)
                    stereotypes(label = literalLabel, names = literal.stereotypes, applied = emptyList())
                    node.add(child)
                }
                stereotypes(
                    label = label,
                    names = classifier.stereotypes,
                    applied = classifier.appliedStereotypes,
                    node = node,
                    metaclass = "Enumeration",
                )
            }
            else -> Unit
        }
    }

    /** Template signature, features, constraints and stereotype warning of a class, interface, data type or association class. */
    private fun structured(
        node: XNode,
        label: String,
        classifier: UmlClassifier,
        attributes: List<UmlProperty>,
        operations: List<UmlOperation>,
        constraints: List<UmlConstraint>,
        templateParameters: List<UmlTemplateParameter>,
    ) {
        val templates =
            templateSignature(owner = node, ownerId = classifier.id, params = templateParameters, operation = false, label = label)
        val operationNodes =
            features(owner = node, ownerLabel = label, attributes = attributes, operations = operations, templates = templates)
        constraints(owner = node, ownerLabel = label, constraints = constraints, operationNodes = operationNodes)
        stereotypes(
            label = label,
            names = classifier.stereotypes,
            applied = (classifier as? Stereotypable)?.appliedStereotypes.orEmpty(),
            node = node,
            metaclass = metaclassOf(classifier),
        )
    }

    /**
     * Writes `ownedTemplateSignature` with one `ownedParameter` per template parameter. Returns the parameter names;
     * a classifier parameter maps to its `ownedParameteredElement`, so that a type can point to it.
     */
    private fun templateSignature(
        owner: XNode,
        ownerId: String,
        params: List<UmlTemplateParameter>,
        operation: Boolean,
        label: String,
    ): Map<String, XNode?> {
        if (params.isEmpty()) return emptyMap()
        val signatureType = if (operation) "uml:TemplateSignature" else "uml:RedefinableTemplateSignature"
        val signature = XNode(tag = "ownedTemplateSignature", xmiType = signatureType, rawId = "$ownerId::signature")
        val elements = LinkedHashMap<String, XNode?>()
        val formals = LinkedHashMap<String, XNode>()
        params.forEachIndexed { index, param ->
            val paramLabel = "template parameter '${warnings.safe(param.name)}' of $label"
            val isOperation = param.kind == UmlTemplateParameterKind.OPERATION
            val parameter =
                XNode(
                    tag = "ownedParameter",
                    xmiType = if (isOperation) "uml:OperationTemplateParameter" else "uml:ClassifierTemplateParameter",
                    rawId = "$ownerId::tp$index",
                )
            var element: XNode? = null
            if (isOperation) {
                val target = param.parameteredElementId?.let { elementById[it] }
                if (target != null && target.xmiType == "uml:Operation") {
                    parameter.ref(tag = "parameteredElement", target = target)
                } else {
                    warnings.warn("$paramLabel names no exported operation; written without a parametered element")
                }
            } else {
                if (!param.allowSubstitutable) parameter.attributes += "allowSubstitutable" to "false"
                element = XNode(tag = "ownedParameteredElement", xmiType = CLASS, rawId = "$ownerId::tp$index.element")
                setName(node = element, name = param.name, label = paramLabel)
                parameter.add(element)
                param.constrainingClassifierIds.forEach { id ->
                    val target = classifierById[id]
                    if (target != null) {
                        parameter.ref(tag = "constrainingClassifier", target = target)
                    } else {
                        warnings.warn("$paramLabel: constraining classifier '${warnings.safe(id)}' is not exported")
                    }
                }
                notWritten(
                    label = paramLabel,
                    what = "constraining type",
                    present = !param.constrainingType.isNullOrBlank() && param.constrainingClassifierIds.isEmpty(),
                )
            }
            param.default?.takeIf { it.isNotBlank() }?.let { default ->
                val target = classifierByName[default]
                if (target != null) {
                    parameter.ref(tag = "default", target = target)
                } else {
                    warnings.warn("default '${warnings.safe(default)}' of $paramLabel is no exported classifier; not written")
                }
            }
            notWritten(label = paramLabel, what = "parameter type", present = !param.parameterType.isNullOrBlank())
            if (param.name !in elements) {
                elements[param.name] = element
                formals[param.name] = parameter
            }
            signature.add(parameter)
        }
        signatureByOwnerId.putIfAbsent(ownerId, signature)
        formalsByOwnerId.putIfAbsent(ownerId, formals)
        owner.add(signature)
        return elements
    }

    /** Returns the operation nodes by name (first one wins). */
    private fun features(
        owner: XNode,
        ownerLabel: String,
        attributes: List<UmlProperty>,
        operations: List<UmlOperation>,
        templates: Map<String, XNode?>,
    ): Map<String, XNode> {
        attributes.forEach { owner.add(property(property = it, ownerLabel = ownerLabel, templates = templates)) }
        val operationNodes = LinkedHashMap<String, XNode>()
        operations.forEach {
            val node = operation(operation = it, ownerLabel = ownerLabel, classifierTemplates = templates)
            owner.add(node)
            operationNodes.putIfAbsent(it.name, node)
        }
        return operationNodes
    }

    private fun constraints(
        owner: XNode,
        ownerLabel: String,
        constraints: List<UmlConstraint>,
        operationNodes: Map<String, XNode>,
    ) {
        val bodyTaken = HashSet<XNode>()
        constraints.forEach { constraint ->
            val label = "constraint '${warnings.safe(constraint.name)}' of $ownerLabel"
            var context = owner
            var tag = "ownedRule"
            val operationKind =
                constraint.kind == UmlConstraintKind.Precondition ||
                    constraint.kind == UmlConstraintKind.Postcondition ||
                    constraint.kind == UmlConstraintKind.Body
            if (operationKind) {
                val operationNode = constraint.contextOperation?.let { operationNodes[it] }
                when {
                    operationNode == null ->
                        warnings.warn("$label: its operation is not found; written as an owned rule of the owner")
                    constraint.kind == UmlConstraintKind.Body && !bodyTaken.add(operationNode) ->
                        warnings.warn("$label: the operation already has a body condition; written as an owned rule of the owner")
                    else -> {
                        context = operationNode
                        tag =
                            when (constraint.kind) {
                                UmlConstraintKind.Precondition -> "precondition"
                                UmlConstraintKind.Postcondition -> "postcondition"
                                else -> "bodyCondition"
                            }
                    }
                }
            }
            notWritten(label = label, what = "kind 'Definition'", present = constraint.kind == UmlConstraintKind.Definition)
            val node = XNode(tag = tag, xmiType = "uml:Constraint", rawId = constraint.id)
            register(id = constraint.id, node = node)
            named(node = node, element = constraint, label = label)
            stereotypes(label = label, names = constraint.stereotypes, applied = emptyList())
            node.ref(tag = "constrainedElement", target = context)
            val specification = XNode(tag = "specification", xmiType = "uml:OpaqueExpression", rawId = "${constraint.id}::specification")
            if (constraint.language.isNotBlank()) {
                specification.children += XChild.Text(tag = "language", value = sanitize(value = constraint.language, label = label))
            }
            specification.children += XChild.Text(tag = "body", value = sanitize(value = constraint.body, label = label))
            node.add(specification)
            context.add(node)
        }
    }

    private fun property(
        property: UmlProperty,
        ownerLabel: String,
        templates: Map<String, XNode?>,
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
        stereotypes(label = label, names = property.stereotypes, applied = property.appliedStereotypes, node = node, metaclass = "Property")
        return node
    }

    private fun operation(
        operation: UmlOperation,
        ownerLabel: String,
        classifierTemplates: Map<String, XNode?>,
    ): XNode {
        val node = XNode(tag = "ownedOperation", xmiType = "uml:Operation", rawId = operation.id)
        val label = "operation '${warnings.safe(operation.name)}' of $ownerLabel"
        register(id = operation.id, node = node)
        named(node = node, element = operation, label = label)
        val templates =
            classifierTemplates +
                templateSignature(
                    owner = node,
                    ownerId = operation.id,
                    params = operation.templateParameters,
                    operation = true,
                    label = label,
                )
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
        notWritten(label = label, what = "parameter sets", present = operation.parameterSets.isNotEmpty())
        notWritten(label = label, what = "methods", present = operation.methodIds.isNotEmpty())
        stereotypes(
            label = label,
            names = operation.stereotypes,
            applied = operation.appliedStereotypes,
            node = node,
            metaclass = "Operation",
        )
        return node
    }

    /** `returnType` becomes a `return` parameter, unless the operation declares one itself. */
    private fun returnParameter(
        node: XNode,
        operation: UmlOperation,
        label: String,
        templates: Map<String, XNode?>,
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
        templates: Map<String, XNode?>,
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
        stereotypes(
            label = label,
            names = parameter.stereotypes,
            applied = parameter.appliedStereotypes,
            node = node,
            metaclass = "Parameter",
        )
        return node
    }

    /** Adds the `<type>` child: an exported classifier, a primitive type, or nothing with a warning. */
    private fun type(
        owner: XNode,
        type: UmlTypeRef,
        label: String,
        templates: Map<String, XNode?>,
    ) {
        if (type.isUntyped) return
        val byId = type.referencedId?.let { classifierById[it] }
        val isTemplateParameter = byId == null && type.name in templates
        val classifier = byId ?: if (isTemplateParameter) null else classifierByName[type.name]
        val parameterElement = if (isTemplateParameter) templates[type.name] else null
        when {
            classifier != null -> owner.ref(tag = "type", target = classifier)
            parameterElement != null -> owner.ref(tag = "type", target = parameterElement)
            !isTemplateParameter && type.name in OmgXmi.STANDARD_PRIMITIVES ->
                owner.children += XChild.Href(tag = "type", xmiType = PRIMITIVE, href = OmgXmi.PRIMITIVE_TYPES + type.name)
            !isTemplateParameter && type.name in OmgXmi.LOCAL_PRIMITIVES -> owner.ref(tag = "type", target = localPrimitive(type.name))
            else ->
                warnings.warn(
                    "type '${warnings.safe(type.name)}' of $label resolves to no exported classifier; written without a type",
                )
        }
    }

    private val exceptionStubs = mutableListOf<XNode>()

    /**
     * The classifier of an exception type name: the exported class of that name, else a stub `uml:Class` whose id is
     * built from the handler id and the 1-based type index (every character outside `[A-Za-z0-9_]` becomes `_`), so the
     * output is deterministic and no model text reaches an id unsanitised.
     */
    private fun exceptionType(
        handlerId: String,
        index: Int,
        name: String,
    ): XNode {
        classifierByName[name]?.let { return it }
        val safe = handlerId.take(MAX_STUB_ID_CHARS).replace(Regex("[^A-Za-z0-9_]"), "_")
        val stub = XNode(tag = "packagedElement", xmiType = "uml:Class", rawId = "${safe}_type_$index")
        set(node = stub, name = "name", value = name, label = "exception type '${warnings.safe(name)}'")
        exceptionStubs += stub
        return stub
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

    /**
     * Wave D6: the exported association of the name and its member end properties for the link and clear association actions.
     * An association is found only if its name is unique in the model; an end by role, else by the name of its classifier.
     */
    private fun resolveAssociationActions(
        activityBuilder: OmgActivityBuilder,
        elements: List<KumlElement>,
    ) {
        val byName = elements.filterIsInstance<UmlAssociation>().filter { !it.name.isNullOrBlank() }.groupBy { it.name }
        val classifierNames = elements.filterIsInstance<UmlClassifier>().associate { it.id to it.name }
        activityBuilder.resolveAssociations(
            associationNode = { name -> byName[name]?.singleOrNull()?.let { namedById[it.id] } },
            endNode = { name, end ->
                val association = byName[name]?.singleOrNull()
                val member = association?.resolveEnd(endName = end, classifierNamesById = classifierNames)
                val index = association?.ends?.indexOfFirst { it === member } ?: -1
                if (association == null || member == null) null else endsByAssociationId[association.id]?.getOrNull(index)?.first
            },
        )
    }

    private fun association(association: UmlAssociation) {
        val label = label(kind = "association", name = association.name ?: association.id)
        countMetadata(association.metadata)
        val ends = association.ends
        val types = endTypes(ends)
        if (ends.size < 2 || types.any { it == null }) {
            val reason = if (ends.size < 2) "it has fewer than two ends" else "an end type is no exported classifier"
            warnings.warn("$label was left out: $reason")
            return
        }
        val node = XNode(tag = "packagedElement", xmiType = "uml:Association", rawId = association.id)
        register(id = association.id, node = node)
        association.name?.takeIf { it.isNotBlank() }?.let { setName(node = node, name = it, label = label) }
        writeEnds(node = node, assocId = association.id, ends = ends, types = types, aggregation = association.aggregation, label = label)
        stereotypes(
            label = label,
            names = association.stereotypes,
            applied = association.appliedStereotypes,
            node = node,
            metaclass = "Association",
        )
        model.add(node)
    }

    private fun endTypes(ends: List<UmlAssociationEnd>): List<XNode?> =
        ends.map { classifierById[it.typeId] ?: classifierByName[it.typeId] }

    /** Member ends, owned ends and navigable ends of an association or an association class. */
    private fun writeEnds(
        node: XNode,
        assocId: String,
        ends: List<UmlAssociationEnd>,
        types: List<XNode?>,
        aggregation: AggregationKind,
        label: String,
    ) {
        val binary = ends.size == 2
        notWritten(label = label, what = "aggregation of an n-ary association", present = !binary && aggregation != AggregationKind.NONE)

        val memberEnds = mutableListOf<XNode>()
        val ownedEnds = mutableListOf<XNode>()
        val navigableEnds = mutableListOf<XNode>()
        ends.forEachIndexed { index, end ->
            val owner = if (binary && end.ownedByClassifier) types[1 - index] else null
            val tag = if (owner != null) "ownedAttribute" else "ownedEnd"
            val property = XNode(tag = tag, xmiType = "uml:Property", rawId = "$assocId::end$index")
            end.role?.takeIf { it.isNotBlank() }?.let { setName(node = property, name = it, label = label) }
            // UML 2.5.1: the aggregation belongs to the property typed by the part, which is the second end.
            if (binary && index == 1 && aggregation != AggregationKind.NONE) {
                set(node = property, name = "aggregation", value = aggregation.name.lowercase(), label = label)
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
        endsByAssociationId[assocId] = memberEnds.zip(types.map { checkNotNull(it) })
        memberEnds.forEach { node.ref(tag = "memberEnd", target = it) }
        ownedEnds.forEach(node::add)
        navigableEnds.forEach { node.ref(tag = "navigableOwnedEnd", target = it) }
    }

    /** The ends of an association class; without two resolvable ends it is written as a plain class. */
    private fun associationClass(
        associationClass: UmlAssociationClass,
        node: XNode,
    ) {
        val label = classifierLabel(node = node, name = associationClass.name)
        val ends = associationClass.ends
        val types = endTypes(ends)
        if (ends.size < 2 || types.any { it == null }) {
            val reason = if (ends.size < 2) "it has fewer than two ends" else "an end type is no exported classifier"
            warnings.warn("$label was written as a class: $reason")
            node.xmiType = CLASS
            return
        }
        writeEnds(
            node = node,
            assocId = associationClass.id,
            ends = ends,
            types = types,
            aggregation = associationClass.aggregation,
            label = label,
        )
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
        stereotypes(
            label = label,
            names = emptyList(),
            applied = generalization.appliedStereotypes,
            node = node,
            metaclass = "Generalization",
        )
        generalizationNodeById[generalization.id] = node
        specific.add(node)
    }

    private fun generalizationSet(set: UmlGeneralizationSet) {
        val label = label(kind = "generalization set", name = set.name.ifEmpty { set.id })
        val node = XNode(tag = "packagedElement", xmiType = "uml:GeneralizationSet", rawId = set.id)
        register(id = set.id, node = node)
        named(node = node, element = set, label = label)
        flag(node = node, name = "isCovering", value = set.isCovering)
        flag(node = node, name = "isDisjoint", value = set.isDisjoint)
        stereotypes(label = label, names = set.stereotypes, applied = emptyList())
        set.generalizationIds.forEach { id ->
            val member = generalizationNodeById[id]
            if (member != null) {
                node.ref(tag = "generalization", target = member)
            } else {
                warnings.warn("$label: generalization '${warnings.safe(id)}' is not exported")
            }
        }
        set.powertypeId?.let { id ->
            val powertype = classifierById[id]
            if (powertype != null) {
                node.ref(tag = "powertype", target = powertype)
            } else {
                warnings.warn("$label: powertype '${warnings.safe(id)}' is not exported")
            }
        }
        model.add(node)
    }

    private fun templateBinding(binding: UmlTemplateBinding) {
        countMetadata(binding.metadata)
        val label = label(kind = "template binding", name = binding.id)
        val bound = classifierById[binding.boundId]
        val signature = signatureByOwnerId[binding.templateId]
        if (bound == null || signature == null) {
            warnings.warn("$label was left out: the bound element or the template signature is not exported")
            return
        }
        val node = XNode(tag = "templateBinding", xmiType = "uml:TemplateBinding", rawId = binding.id)
        register(id = binding.id, node = node, isNamed = false)
        node.ref(tag = "signature", target = signature)
        val formals = formalsByOwnerId[binding.templateId].orEmpty()
        binding.substitutions.forEachIndexed { index, substitution ->
            val formal = formals[substitution.formal]
            if (formal == null) {
                warnings.warn("$label: '${warnings.safe(substitution.formal)}' is no parameter of the template; substitution left out")
                return@forEachIndexed
            }
            val actual = substitution.actual
            val substitutionNode =
                XNode(tag = "parameterSubstitution", xmiType = "uml:TemplateParameterSubstitution", rawId = "${binding.id}::sub$index")
            substitutionNode.ref(tag = "formal", target = formal)
            val actualNode = classifierByName[actual] ?: classifierById[actual]
            when {
                actualNode != null -> substitutionNode.ref(tag = "actual", target = actualNode)
                actual in OmgXmi.STANDARD_PRIMITIVES ->
                    substitutionNode.children += XChild.Href(tag = "actual", xmiType = PRIMITIVE, href = OmgXmi.PRIMITIVE_TYPES + actual)
                actual in OmgXmi.LOCAL_PRIMITIVES -> substitutionNode.ref(tag = "actual", target = localPrimitive(actual))
                else -> {
                    warnings.warn("$label: actual '${warnings.safe(actual)}' resolves to no exported classifier; substitution left out")
                    return@forEachIndexed
                }
            }
            node.add(substitutionNode)
        }
        bound.add(node)
    }

    private fun interfaceRealization(realization: UmlInterfaceRealization) {
        countMetadata(realization.metadata)
        val implementing = classifierById[realization.implementingId]
        val contract = classifierById[realization.interfaceId]
        val label = label(kind = "interface realization", name = realization.id)
        if ((implementing?.xmiType != CLASS && implementing?.xmiType != COMPONENT) || contract?.xmiType != INTERFACE) {
            warnings.warn("$label was left out: it needs an exported class or component and an exported interface")
            return
        }
        val node = XNode(tag = "interfaceRealization", xmiType = "uml:InterfaceRealization", rawId = realization.id)
        register(id = realization.id, node = node)
        node.ref(tag = "client", target = implementing)
        node.ref(tag = "supplier", target = contract)
        node.ref(tag = "contract", target = contract)
        stereotypes(
            label = label,
            names = emptyList(),
            applied = realization.appliedStereotypes,
            node = node,
            metaclass = "InterfaceRealization",
        )
        implementing.add(node)
    }

    /** A class or component nested in a node: written as `nestedClassifier` of the node instead of `packagedElement`. */
    private fun nestedClassifier(
        element: UmlClassifier,
        owner: XNode,
    ) {
        val before = owner.children.size
        walk(element = element, parent = owner, depth = 0)
        for (index in before until owner.children.size) {
            val child = owner.children[index]
            if (child is XChild.Element && child.node.tag == "packagedElement") child.node.tag = "nestedClassifier"
        }
    }

    private fun dependency(dependency: UmlDependency) {
        if (deployment.dependency(dependency)) return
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
        stereotypes(label = label, names = emptyList(), applied = dependency.appliedStereotypes, node = node, metaclass = "Dependency")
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

    // ── Instances and links ────────────────────────────────────────────────────

    private fun instanceShell(
        instance: UmlInstanceSpecification,
        parent: XNode,
    ) {
        val node = XNode(tag = "packagedElement", xmiType = INSTANCE, rawId = instance.id)
        val label = label(kind = "instance", name = instance.name.ifBlank { instance.id })
        register(id = instance.id, node = node)
        named(node = node, element = instance, label = label)
        instanceById.putIfAbsent(instance.id, node)
        stereotypes(
            label = label,
            names = instance.stereotypes,
            applied = instance.appliedStereotypes,
            node = node,
            metaclass = "InstanceSpecification",
        )
        notWritten(
            label = label,
            what = "deployment kind and deployed instances",
            present = instance.deploymentKind != null || instance.deployedInstances.isNotEmpty(),
        )
        instances += instance to node
        parent.add(node)
    }

    private fun fillInstance(
        instance: UmlInstanceSpecification,
        node: XNode,
    ) {
        val label = label(kind = "instance", name = instance.name.ifBlank { instance.id })
        val classifierNodes = mutableListOf<XNode>()
        val count = maxOf(instance.classifierIds.size, instance.classifierNames.size)
        for (i in 0 until count) {
            val id = instance.classifierIds.getOrNull(i).orEmpty()
            val name = instance.classifierNames.getOrNull(i).orEmpty()
            if (id.isBlank() && name.isBlank()) continue
            val target = classifierById[id] ?: classifierByName[name]
            if (target == null) {
                warnings.warn("classifier '${warnings.safe(name.ifBlank { id })}' of $label is not exported; written without it")
            } else if (target !in classifierNodes) {
                classifierNodes += target
                node.ref(tag = "classifier", target = target)
            }
        }
        var droppedSlots = 0
        instance.slots.forEachIndexed { index, slot ->
            val feature =
                elementById[slot.definingFeatureId]?.takeIf { it.xmiType == "uml:Property" }
                    ?: classifierNodes.firstNotNullOfOrNull { findAttribute(classifier = it, name = slot.featureName) }
            val slotNode = XNode(tag = "slot", xmiType = "uml:Slot", rawId = "${instance.id}::slot$index")
            val values =
                slot.values.mapIndexedNotNull { v, value ->
                    valueNode(
                        tag = "value",
                        rawId = "${instance.id}::slot$index::value$v",
                        value = value,
                        featureType = slot.featureType,
                        label = label,
                    )
                }
            if (feature == null || values.isEmpty()) {
                droppedSlots++
                return@forEachIndexed
            }
            slotNode.ref(tag = "definingFeature", target = feature)
            values.forEach(slotNode::add)
            node.add(slotNode)
        }
        if (droppedSlots > 0) {
            warnings.warn("$droppedSlots slot(s) of $label left out: no exported defining attribute or no value")
        }
        instance.specification?.let { spec ->
            valueNode(tag = "specification", rawId = "${instance.id}::specification", value = spec, featureType = null, label = label)
                ?.let(node::add)
        }
    }

    /** An `ownedAttribute` of the classifier node with this name; inherited attributes are not searched. */
    private fun findAttribute(
        classifier: XNode,
        name: String,
    ): XNode? =
        if (name.isBlank()) {
            null
        } else {
            classifier.children
                .filterIsInstance<XChild.Element>()
                .map { it.node }
                .firstOrNull { it.tag == "ownedAttribute" && it.attributes.any { (k, v) -> k == "name" && v == name } }
        }

    private fun valueNode(
        tag: String,
        rawId: String,
        value: UmlInstanceValue,
        featureType: String?,
        label: String,
    ): XNode? =
        when (value) {
            is UmlInstanceValue.Literal -> {
                val integer = value.text.toIntOrNull()?.takeIf { it.toString() == value.text }
                when {
                    featureType in OmgXmi.INTEGER_TYPES && integer != null ->
                        literal(tag = tag, xmiType = "uml:LiteralInteger", rawId = rawId, value = value.text, label = label)
                    featureType in OmgXmi.BOOLEAN_TYPES && (value.text == "true" || value.text == "false") ->
                        literal(tag = tag, xmiType = "uml:LiteralBoolean", rawId = rawId, value = value.text, label = label)
                    else -> literal(tag = tag, xmiType = "uml:LiteralString", rawId = rawId, value = value.text, label = label)
                }
            }
            UmlInstanceValue.Null -> XNode(tag = tag, xmiType = "uml:LiteralNull", rawId = rawId)
            is UmlInstanceValue.InstanceRef -> {
                val target = instanceById[value.instanceId]
                if (target == null) {
                    warnings.warn("$label refers to unknown instance '${warnings.safe(value.instanceId)}'; value left out")
                    null
                } else {
                    XNode(tag = tag, xmiType = "uml:InstanceValue", rawId = rawId).also { it.ref(tag = "instance", target = target) }
                }
            }
        }

    /** UML 2.5.1 has no link element: a link is an instance specification of the association with one slot per end. */
    private fun link(link: UmlLink) {
        countMetadata(link.metadata)
        val label = label(kind = "link", name = link.id)
        val source = instanceById[link.sourceInstanceId]
        val target = instanceById[link.targetInstanceId]
        if (source == null || target == null) {
            warnings.warn("$label was left out: an end is not an exported instance")
            return
        }
        var association = elementById[link.associationId]
        var ends = endsByAssociationId[link.associationId]
        var reconstructed = false
        if (association == null) {
            val sourceClass = firstClassifierOf(source)
            val targetClass = firstClassifierOf(target)
            if (sourceClass != null && targetClass != null) {
                association = linkAssociation(link = link, sourceClass = sourceClass, targetClass = targetClass)
                ends = endsByAssociationId[association.rawId]
                reconstructed = true
            }
        }
        if (association == null || ends == null || ends.size < 2) {
            warnings.warn("$label was left out: its association is not exported")
            return
        }
        val sourceTypes = classifierNodesOf(source)
        val targetTypes = classifierNodesOf(target)
        val sourceEnd = ends.firstOrNull { it.second in sourceTypes } ?: ends[0]
        val targetEnd = ends.firstOrNull { it !== sourceEnd && it.second in targetTypes } ?: ends.first { it !== sourceEnd }
        val node = XNode(tag = "packagedElement", xmiType = INSTANCE, rawId = link.id)
        register(id = link.id, node = node, isNamed = false)
        node.ref(tag = "classifier", target = association)
        listOf(sourceEnd to source, targetEnd to target).forEachIndexed { index, (end, instance) ->
            val slot = XNode(tag = "slot", xmiType = "uml:Slot", rawId = "${link.id}::slot$index")
            slot.ref(tag = "definingFeature", target = end.first)
            val value = XNode(tag = "value", xmiType = "uml:InstanceValue", rawId = "${link.id}::slot$index::value")
            value.ref(tag = "instance", target = instance)
            slot.add(value)
            node.add(slot)
        }
        notWritten(
            label = label,
            what = "role names and navigability (they belong to the association)",
            present = !reconstructed && (!link.sourceRoleName.isNullOrBlank() || !link.targetRoleName.isNullOrBlank() || link.navigable),
        )
        model.add(node)
    }

    // ── Reconstruction of classifiers and associations from instance data (UML-0086) ──

    private fun resolveClassifier(
        id: String,
        name: String,
    ): XNode? = classifierById[id] ?: classifierByName[name]

    /**
     * An instance may name a classifier that the diagram does not declare (a pure object diagram). Such a classifier
     * becomes a `uml:Class` carrying a note that it was reconstructed, with one attribute per slot that has no declared
     * defining attribute. Declared classifiers always win, so nothing is duplicated.
     */
    private fun reconstructInstanceClassifiers() {
        instances.forEach { (instance, _) ->
            val count = maxOf(instance.classifierIds.size, instance.classifierNames.size)
            for (i in 0 until count) {
                val id = instance.classifierIds.getOrNull(i).orEmpty()
                val name = instance.classifierNames.getOrNull(i).orEmpty()
                if (id.isBlank() && name.isBlank()) continue
                val resolved = resolveClassifier(id = id, name = name)
                // A rebuilt class is shared by id only: another id with the same name is another classifier.
                val ownsId = id.isBlank() || classifierById[id] === resolved
                if (resolved != null && (ownsId || resolved !in synthesizedClassifiers.values)) continue
                val key = id.ifBlank { name }
                if (key !in synthesizedClassifiers) {
                    synthesizeClass(key = key, id = id, name = name)
                }
            }
        }
        instances.forEach { (instance, _) -> reconstructAttributes(instance) }
    }

    private fun synthesizeClass(
        key: String,
        id: String,
        name: String,
    ) {
        val displayName = name.ifBlank { id }
        val label = label(kind = "classifier", name = displayName)
        val node = XNode(tag = "packagedElement", xmiType = CLASS, rawId = key)
        register(id = key, node = node)
        setName(node = node, name = displayName, label = label)
        node.add(reconstructedNote(key))
        if (id.isNotBlank()) classifierById.putIfAbsent(id, node)
        if (name.isNotBlank()) classifierByName.putIfAbsent(name, node)
        synthesizedClassifiers[key] = node
        model.add(node)
        warnings.warn("$label is not declared in the diagram; reconstructed from instance data (attributes from slots)")
    }

    private fun reconstructedNote(ownerKey: String): XNode =
        XNode(tag = "ownedComment", xmiType = "uml:Comment", rawId = "$ownerKey::reconstructed").also {
            it.children += XChild.Text(tag = "body", value = RECONSTRUCTED_NOTE)
        }

    private fun reconstructAttributes(instance: UmlInstanceSpecification) {
        val classes = mutableListOf<XNode>()
        val count = maxOf(instance.classifierIds.size, instance.classifierNames.size)
        for (i in 0 until count) {
            val id = instance.classifierIds.getOrNull(i).orEmpty()
            val name = instance.classifierNames.getOrNull(i).orEmpty()
            if (id.isBlank() && name.isBlank()) continue
            resolveClassifier(id = id, name = name)?.takeIf { it !in classes }?.let { classes += it }
        }
        val target = classes.firstOrNull { it in synthesizedClassifiers.values } ?: return
        val label = label(kind = "instance", name = instance.name.ifBlank { instance.id })
        instance.slots.forEach { slot ->
            if (slot.values.isEmpty() || slot.featureName.isBlank()) return@forEach
            if (elementById[slot.definingFeatureId]?.xmiType == "uml:Property") return@forEach
            if (classes.any { findAttribute(classifier = it, name = slot.featureName) != null }) return@forEach
            val owner =
                target.attributes
                    .firstOrNull { it.first == "name" }
                    ?.second
                    .orEmpty()
            val rawId =
                slot.definingFeatureId.takeIf { it.isNotBlank() && it !in seenIds }
                    ?: "${target.rawId}::${slot.featureName}::reconstructed"
            val attribute = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = rawId)
            val attributeLabel = "attribute '${warnings.safe(slot.featureName)}' reconstructed for class '${warnings.safe(owner)}' ($label)"
            register(id = rawId, node = attribute)
            setName(node = attribute, name = slot.featureName, label = attributeLabel)
            type(owner = attribute, type = UmlTypeRef(name = slot.featureType.orEmpty()), label = attributeLabel, templates = emptyMap())
            target.add(attribute)
        }
    }

    private fun firstClassifierOf(instance: XNode): XNode? =
        instance.children
            .filterIsInstance<XChild.Ref>()
            .firstOrNull { it.tag == "classifier" }
            ?.target

    /** The association of a link whose association is not declared: one per pair of classes, role names and navigability. */
    private fun linkAssociation(
        link: UmlLink,
        sourceClass: XNode,
        targetClass: XNode,
    ): XNode {
        val key =
            LinkAssociationKey(
                source = sourceClass,
                target = targetClass,
                sourceRole = link.sourceRoleName,
                targetRole = link.targetRoleName,
                navigable = link.navigable,
            )
        return linkAssociationCache.getOrPut(key) {
            val rawId = "link-association.${linkAssociationCounter++}"
            val label = label(kind = "link association", name = rawId)
            val node = XNode(tag = "packagedElement", xmiType = "uml:Association", rawId = rawId)
            register(id = rawId, node = node)
            node.add(reconstructedNote(rawId))
            writeEnds(
                node = node,
                assocId = rawId,
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = sourceClass.rawId, role = link.sourceRoleName, navigable = false),
                        UmlAssociationEnd(typeId = targetClass.rawId, role = link.targetRoleName, navigable = link.navigable),
                    ),
                types = listOf(sourceClass, targetClass),
                aggregation = AggregationKind.NONE,
                label = label,
            )
            model.add(node)
            warnings.warn("association of link '${warnings.safe(link.id)}' is not declared; reconstructed from the linked instances")
            node
        }
    }

    private fun classifierNodesOf(instance: XNode): Set<XNode> =
        instance.children
            .filterIsInstance<XChild.Ref>()
            .filter { it.tag == "classifier" }
            .mapTo(HashSet()) { it.target }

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

    /**
     * Records the stereotype applications of the element written as [node] (a UML [metaclass]); they are written later, by
     * [OmgProfileBuilder]. Legacy stereotype names without an application of the same name stay a warning.
     */
    private fun stereotypes(
        label: String,
        names: List<String>,
        applied: List<AppliedStereotype>,
        node: XNode? = null,
        metaclass: String? = null,
    ) {
        if (node != null && metaclass != null) {
            applied.forEach { pendingApplications += PendingApplication(node = node, metaclass = metaclass, applied = it, label = label) }
        }
        val written = if (node != null && metaclass != null) applied.mapTo(HashSet()) { it.stereotypeName } else emptySet()
        val unwritten = names.any { it !in written } || (applied.isNotEmpty() && (node == null || metaclass == null))
        notWritten(label = label, what = "stereotypes", present = unwritten)
    }

    private fun notWritten(
        label: String,
        what: String,
        present: Boolean,
    ) {
        if (present) warnings.warn("$label: $what not written")
    }
}
