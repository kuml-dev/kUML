package dev.kuml.io.emf

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateInheritance
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.Visibility
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isSimpleAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isStructuredControlKind
import dev.kuml.uml.isUntyped
import dev.kuml.uml.isValidMultiplicitySymbol
import dev.kuml.uml.isVariableAction
import io.github.oshai.kotlinlogging.KotlinLogging
import org.eclipse.emf.ecore.EObject
import org.eclipse.uml2.uml.Classifier
import org.eclipse.uml2.uml.Element
import org.eclipse.uml2.uml.Generalization
import org.eclipse.uml2.uml.InstanceSpecification
import org.eclipse.uml2.uml.LiteralUnlimitedNatural
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.Operation
import org.eclipse.uml2.uml.ParameterDirectionKind
import org.eclipse.uml2.uml.Property
import org.eclipse.uml2.uml.RedefinableTemplateSignature
import org.eclipse.uml2.uml.TemplateableElement
import org.eclipse.uml2.uml.Type
import org.eclipse.uml2.uml.UMLFactory
import org.eclipse.uml2.uml.UMLPackage
import org.eclipse.uml2.uml.VisibilityKind
import java.util.IdentityHashMap
import org.eclipse.uml2.uml.AggregationKind as EmfAggregationKind
import org.eclipse.uml2.uml.Class as EmfClass
import org.eclipse.uml2.uml.Collaboration as EmfCollaboration
import org.eclipse.uml2.uml.DataType as EmfDataType
import org.eclipse.uml2.uml.Interface as EmfInterface
import org.eclipse.uml2.uml.Model as EmfModel

/**
 * Konvertiert pure Kotlin kUML-Modelle → EMF/UML2-Modelle.
 *
 * V3.0.15 MVP: nur UmlClass → EMF Class (name, isAbstract, visibility).
 * V3.0.16 vervollständigt: alle Classifier-Typen, Properties, Operations,
 * Relationships (Association, Generalization, InterfaceRealization, Dependency).
 */
public class UmlToEmfConverter {
    private val factory = UMLFactory.eINSTANCE

    /** The `xmi:id` to write for each exported classifier and association (its kUML id); filled by [convert]. */
    public val xmiIds: Map<EObject, String> get() = exportedIds

    private val exportedIds = IdentityHashMap<EObject, String>()

    private val warningList = mutableListOf<String>()

    /** Things the last [convert] could not export (dropped elements, unresolvable references); empty if nothing was lost. */
    public val warnings: List<String> get() = warningList

    /** Exported classifiers by name (first wins): used to resolve type names, so no stub primitive type is invented. */
    private val nameIndex = LinkedHashMap<String, Classifier>()

    /** Names held by more than one exported classifier (F1): a type reference by name alone is a guess for these. */
    private val ambiguousNames = HashSet<String>()

    /** Exported classifiers by kUML ID (UML-0042: template parameters name their constraining classifiers by ID). */
    private var classifierById: Map<String, NamedElement> = emptyMap()

    /** Exported properties and operations by kUML ID, and the redefinitions to link once all of them exist (UML-0044). */
    private val featureById = LinkedHashMap<String, NamedElement>()
    private val redefinitionLinks = mutableListOf<() -> Unit>()

    /** Template parameter types of the class being filled, by name. */
    private var templateTypes: Map<String, Type> = emptyMap()

    private val partProperties = HashMap<String, Property>()
    private val partOwners = HashMap<String, EmfClass>()

    /** Exported collaboration roles by kUML id (UML-0045). */
    private val roleProperties = HashMap<String, Property>()

    private val parentOfInstance = HashMap<String, String>()
    private val instanceIndex = LinkedHashMap<String, InstanceSpecification>()

    /** Wave 79: signals and signal events of the event actions, one per signal name and conversion. */
    private val signalsByName = HashMap<String, org.eclipse.uml2.uml.Signal>()
    private val emfVariables = HashMap<String, org.eclipse.uml2.uml.Variable>()
    private val signalEventsByName = HashMap<String, org.eclipse.uml2.uml.SignalEvent>()
    private val exceptionTypesByName = HashMap<String, org.eclipse.uml2.uml.Class>()
    private var deferredDependencies: List<UmlDependency> = emptyList()

    /** F1: the diagram's elements with the members of its packages flattened in (relationships stay top-level). */
    private var flatElements: List<KumlElement> = emptyList()

    /** F1: the kUML id of the package that owns an element (by element id); absent for top-level elements. */
    private val ownerPackageOf = HashMap<String, String>()

    /** F1: exported packages by kUML id. */
    private val packageById = HashMap<String, org.eclipse.uml2.uml.Package>()

    private fun warn(message: String) {
        logger.warn { message.take(MAX_LOG_MESSAGE) }
        warningList += message
    }

    public fun convert(model: KumlModel): EmfModel {
        EmfBootstrap.init()
        exportedIds.clear()
        warningList.clear()
        nameIndex.clear()
        ambiguousNames.clear()
        ownerPackageOf.clear()
        packageById.clear()
        flatElements = emptyList()
        partProperties.clear()
        partOwners.clear()
        roleProperties.clear()
        instanceIndex.clear()
        parentOfInstance.clear()
        signalsByName.clear()
        emfVariables.clear()
        signalEventsByName.clear()
        exceptionTypesByName.clear()
        templateTypes = emptyMap()
        val emfModel =
            factory.createModel().also { m ->
                m.name = model.name
            }
        val diagram = model.root
        if (diagram !is KumlDiagram) return emfModel
        // UML-0066: the model name is the file name in the CLI; keep the diagram name as a comment.
        diagram.name
            .takeIf { it.isNotBlank() && it != model.name }
            ?.let { emfModel.createOwnedComment().body = "$DIAGRAM_NAME_COMMENT_PREFIX${it.take(MAX_DIAGRAM_NAME)}" }

        // Index kUML-id → EMF element (needed for relationship resolution)
        val elementIndex = mutableMapOf<String, NamedElement>()
        classifierById = elementIndex

        // F1: packages (nested), their members flattened into the element list; packages own their members in the XMI.
        flatElements = flattenPackages(diagram.elements)
        createPackages(elements = diagram.elements, emfModel = emfModel, index = elementIndex)

        // ── Classifier — phase 1: shells, so every type name resolves whatever the order ──
        val classes = flatElements.filterIsInstance<UmlClass>()
        val interfaces = flatElements.filterIsInstance<UmlInterface>()
        val classShells =
            classes.map { cls ->
                val emfClass = createClassShell(cls = cls, emfModel = emfModel, container = containerOf(id = cls.id, emfModel = emfModel))
                elementIndex[cls.id] = emfClass
                exportedIds[emfClass] = cls.id
                register(emfClass)
                cls to emfClass
            }
        val interfaceShells =
            interfaces.map { iface ->
                val emfInterface =
                    createInterfaceShell(iface = iface, emfModel = emfModel, container = containerOf(id = iface.id, emfModel = emfModel))
                elementIndex[iface.id] = emfInterface
                exportedIds[emfInterface] = iface.id
                register(emfInterface)
                iface to emfInterface
            }
        val collaborations = flatElements.filterIsInstance<UmlCollaboration>()
        val collaborationShells =
            collaborations.map { collaboration ->
                val emfCollaboration =
                    containerOf(id = collaboration.id, emfModel = emfModel).createPackagedElement(
                        collaboration.name,
                        UMLPackage.Literals.COLLABORATION,
                    ) as EmfCollaboration
                emfCollaboration.setIsAbstract(collaboration.isAbstract)
                applyVisibility(elem = emfCollaboration, vis = collaboration.visibility)
                elementIndex[collaboration.id] = emfCollaboration
                exportedIds[emfCollaboration] = collaboration.id
                register(emfCollaboration)
                collaboration to emfCollaboration
            }
        val dataTypes = flatElements.filterIsInstance<UmlDataType>()
        val dataTypeShells =
            dataTypes.map { dataType ->
                val emfDataType =
                    createDataTypeShell(
                        dataType = dataType,
                        emfModel = emfModel,
                        container = containerOf(id = dataType.id, emfModel = emfModel),
                    )
                elementIndex[dataType.id] = emfDataType
                exportedIds[emfDataType] = dataType.id
                register(emfDataType)
                dataType to emfDataType
            }
        val redefinitions =
            classes.map { it.id to it.redefinedClassifierIds } + interfaces.map { it.id to it.redefinedClassifierIds } +
                dataTypes.map { it.id to it.redefinedClassifierIds }
        redefinitions.forEach { (id, targets) ->
            val emf = elementIndex[id] as? Classifier ?: return@forEach
            targets.forEach { target ->
                redefinitionLinks += {
                    (elementIndex[target] as? Classifier)?.let { emf.redefinedClassifiers.add(it) }
                        ?: warn("Classifier '$id' redefines '$target', which is no exported classifier; the redefinition was left out")
                }
            }
        }
        flatElements.filterIsInstance<UmlEnumeration>().forEach { enum ->
            val emfEnum = convertEnumeration(enum = enum, emfModel = emfModel, container = containerOf(id = enum.id, emfModel = emfModel))
            elementIndex[enum.id] = emfEnum
            exportedIds[emfEnum] = enum.id
            register(emfEnum)
        }

        // Classifiers implied by the instances of an object diagram (UML-0064).
        // UML-0055: instances nested in a node instance are exported flat; their parent is kept as a comment.
        val instances = flattenInstances(flatElements.filterIsInstance<UmlInstanceSpecification>())
        val instanceClassifiers = createInstanceClassifiers(instances = instances, emfModel = emfModel, index = elementIndex)

        // ── Classifier — phase 2: features ──────────────────────────────────────
        classShells.forEach { (cls, emfClass) -> fillClass(cls = cls, emfClass = emfClass, emfModel = emfModel) }
        interfaceShells.forEach { (iface, emfInterface) -> fillInterface(iface = iface, emfInterface = emfInterface, emfModel = emfModel) }
        dataTypeShells.forEach { (dataType, emfDataType) ->
            fillDataType(dataType = dataType, emfDataType = emfDataType, emfModel = emfModel)
        }
        collaborationShells.forEach { (collaboration, emf) ->
            fillCollaboration(collaboration = collaboration, emf = emf, emfModel = emfModel)
        }
        addSlotAttributes(instances = instances, instanceClassifiers = instanceClassifiers, emfModel = emfModel)
        // UML-0045: uses and role bindings, once every part, attribute and role exists.
        val useOwners: List<UmlCollaborationUseOwner> = classes + interfaces + collaborations
        useOwners.forEach { owner -> convertCollaborationUses(owner = owner, index = elementIndex) }

        // ── Relationships — after all classifiers are indexed ──────────────────
        val associations = mutableMapOf<String, org.eclipse.uml2.uml.Association>()
        flatElements.filterIsInstance<UmlAssociation>().forEach { assoc ->
            convertAssociation(assoc = assoc, emfModel = emfModel, index = elementIndex)?.let { associations[assoc.id] = it }
        }
        val generalizations = mutableMapOf<String, Generalization>()
        flatElements.filterIsInstance<UmlGeneralization>().forEach { gen ->
            convertGeneralization(gen = gen, index = elementIndex)?.let { generalizations[gen.id] = it }
        }
        convertExtendedSignatures(elements = flatElements, index = elementIndex)
        convertGeneralizationSets(
            sets = GeneralizationSets.setsOf(flatElements),
            emfModel = emfModel,
            generalizations = generalizations,
            index = elementIndex,
        )
        flatElements.filterIsInstance<UmlInterfaceRealization>().forEach { real ->
            convertInterfaceRealization(real = real, index = elementIndex)
        }
        flatElements.filterIsInstance<UmlDependency>().forEach { dep ->
            convertDependency(dep = dep, emfModel = emfModel, index = elementIndex)
        }
        deferredDependencies =
            flatElements.filterIsInstance<UmlDependency>().filter { it.clientId !in elementIndex || it.supplierId !in elementIndex }

        flatElements.filterIsInstance<dev.kuml.uml.UmlRealization>().forEach { real ->
            convertRealization(real = real, emfModel = emfModel, index = elementIndex)
        }

        flatElements.filterIsInstance<UmlSubstitution>().forEach { substitution ->
            convertSubstitution(substitution = substitution, index = elementIndex)
        }

        convertConnectors(connectors = flatElements.filterIsInstance<UmlConnector>())

        convertInstances(
            instances = instances,
            links = flatElements.filterIsInstance<UmlLink>(),
            instanceClassifiers = instanceClassifiers,
            emfModel = emfModel,
            associations = associations,
        )
        // UML-0055: a «deploy» between instances, now that the instances exist.
        deferredDependencies.forEach { dep ->
            val client = instanceIndex[dep.clientId]
            val supplier = instanceIndex[dep.supplierId]
            if (client != null && supplier != null) {
                val emfDep = factory.createDependency()
                emfDep.name = dep.name ?: ""
                emfDep.clients.add(client)
                emfDep.suppliers.add(supplier)
                emfModel.packagedElements.add(emfDep)
            } else {
                warn("Dependency '${dep.id.take(MAX_WARN_ID)}' was left out: an end is not an element of the XMI export")
            }
        }

        // UML-0079: activities with parameters, once every classifier a parameter type may name exists.
        convertActivities(diagram = diagram, emfModel = emfModel)

        // Last: the primitive types an actual may name exist only after all features are converted.
        convertTemplateBindings(
            bindings = flatElements.filterIsInstance<UmlTemplateBinding>(),
            emfModel = emfModel,
            index = elementIndex,
        )

        redefinitionLinks.forEach { it() }
        reportDroppedElements(diagram)
        return emfModel
    }

    private fun containerOf(
        id: String,
        emfModel: EmfModel,
    ): org.eclipse.uml2.uml.Package = ownerPackageOf[id]?.let { packageById[it] } ?: emfModel

    /**
     * F1: the diagram's elements with the members of every [UmlPackage] added (pre-order, packages themselves left
     * out), so the converter sees all of them. Depth and total are limited; an element id met twice is taken once.
     */
    private fun flattenPackages(elements: List<KumlElement>): List<KumlElement> {
        val result = ArrayList<KumlElement>(elements.size)
        val seen = HashSet<String>()
        val visiting = java.util.Collections.newSetFromMap(IdentityHashMap<UmlPackage, Boolean>())

        fun visit(
            element: KumlElement,
            owner: UmlPackage?,
            depth: Int,
        ) {
            if (element is UmlPackage) {
                if (depth > MAX_PACKAGE_DEPTH || !visiting.add(element)) {
                    warn("Package '${element.id.take(MAX_WARN_ID)}' is nested too deeply or cyclic; its members were left out")
                    return
                }
                if (!seen.add(element.id)) {
                    warn("Package id '${element.id.take(MAX_WARN_ID)}' is used twice; the second package was left out")
                    visiting.remove(element)
                    return
                }
                element.members.forEach { visit(it as KumlElement, element, depth + 1) }
                visiting.remove(element)
                return
            }
            if (owner != null) {
                if (!seen.add(element.id)) {
                    warn(
                        "Element '${element.id.take(
                            MAX_WARN_ID,
                        )}' of package '${owner.id.take(MAX_WARN_ID)}' repeats an id and was left out",
                    )
                    return
                }
                ownerPackageOf[element.id] = owner.id
            }
            result += element
        }
        elements.forEach { visit(it, null, 1) }
        return result
    }

    /** F1: creates the EMF packages in tree order (a package is created in its parent) and indexes them. */
    private fun createPackages(
        elements: List<KumlElement>,
        emfModel: EmfModel,
        index: MutableMap<String, NamedElement>,
    ) {
        fun create(
            pkg: UmlPackage,
            parent: org.eclipse.uml2.uml.Package,
            depth: Int,
        ) {
            if (depth > MAX_PACKAGE_DEPTH || pkg.id in packageById) return
            val emfPackage = parent.createNestedPackage(pkg.name)
            applyVisibility(elem = emfPackage, vis = pkg.visibility)
            packageById[pkg.id] = emfPackage
            index[pkg.id] = emfPackage
            exportedIds[emfPackage] = pkg.id
            pkg.members.filterIsInstance<UmlPackage>().forEach { create(it, emfPackage, depth + 1) }
        }
        elements.filterIsInstance<UmlPackage>().forEach { create(it, emfModel, 1) }
    }

    private fun register(classifier: Classifier) {
        val name = classifier.name ?: return
        if (nameIndex.putIfAbsent(name, classifier) != null) ambiguousNames += name
        // Qualified name (`pkg::Name`), so a type reference may name its package.
        var owner = classifier.namespace
        val parts = ArrayDeque<String>()
        while (owner is org.eclipse.uml2.uml.Package && owner !is EmfModel && parts.size < MAX_PACKAGE_DEPTH) {
            owner.name?.let { parts.addFirst(it) }
            owner = owner.namespace
        }
        if (parts.isNotEmpty()) nameIndex.putIfAbsent((parts + name).joinToString("::"), classifier)
    }

    /** Elements of the diagram that have no XMI counterpart are named, so an export is never silently empty. */
    private fun reportDroppedElements(diagram: KumlDiagram) {
        // UML-0079 / UML-0080: an activity and its nodes, pins and edges are exported (convertActivities), which
        // warns about every part it leaves out itself. Without an activity they have no owner and are reported here.
        val hasActivity = flatElements.any { it is dev.kuml.uml.UmlActivity }
        val dropped =
            flatElements
                .filterNot {
                    it is UmlPackage ||
                        it is UmlClass ||
                        it is UmlCollaboration ||
                        it is UmlInterface ||
                        it is UmlDataType ||
                        it is UmlEnumeration ||
                        it is UmlAssociation ||
                        it is UmlGeneralization ||
                        it is UmlGeneralizationSet ||
                        it is UmlInterfaceRealization ||
                        it is UmlDependency ||
                        it is UmlSubstitution ||
                        it is dev.kuml.uml.UmlRealization ||
                        it is UmlTemplateBinding ||
                        it is UmlConnector ||
                        it is UmlInstanceSpecification ||
                        it is UmlLink ||
                        it is dev.kuml.uml.UmlActivity ||
                        (hasActivity && (it is dev.kuml.uml.UmlActivityNode || it is dev.kuml.uml.UmlActivityEdge))
                }.groupingBy { it::class.simpleName ?: "element" }
                .eachCount()
        if (dropped.isNotEmpty()) {
            val text = dropped.entries.joinToString(", ") { (type, count) -> "$count x $type" }
            warn("XMI export does not cover ${dropped.values.sum()} element(s) of this diagram and left them out: $text")
        }
    }

    // ── Classifier converters ──────────────────────────────────────────────────

    public fun convertClass(
        cls: UmlClass,
        emfModel: EmfModel,
    ): EmfClass {
        val emfClass = createClassShell(cls = cls, emfModel = emfModel, container = containerOf(id = cls.id, emfModel = emfModel))
        register(emfClass)
        fillClass(cls = cls, emfClass = emfClass, emfModel = emfModel)
        return emfClass
    }

    private fun createClassShell(
        cls: UmlClass,
        emfModel: EmfModel,
        container: org.eclipse.uml2.uml.Package = emfModel,
    ): EmfClass {
        val emfClass = container.createOwnedClass(cls.name, cls.isAbstract)
        applyVisibility(elem = emfClass, vis = cls.visibility)
        applyClassifierFlags(emf = emfClass, classifier = cls)
        return emfClass
    }

    private fun fillClass(
        cls: UmlClass,
        emfClass: EmfClass,
        emfModel: EmfModel,
    ) {
        templateTypes =
            if (cls.templateParameters.isNotEmpty()) {
                convertTemplateSignature(
                    parameters = cls.templateParameters,
                    owner = emfClass,
                )
            } else {
                emptyMap()
            }
        try {
            cls.attributes.forEach { prop -> convertProperty(prop = prop, owner = emfClass, emfModel = emfModel) }
            cls.operations.forEach { op -> convertOperation(op = op, owner = emfClass, emfModel = emfModel) }
            cls.parts.forEach { part -> convertPart(part = part, owner = emfClass, emfModel = emfModel) }
        } finally {
            templateTypes = emptyMap()
        }
    }

    /**
     * UML-0003: one classifier template parameter per kUML parameter, with its constraining classifier and default
     * where the name is an exported classifier. Returns the parametered elements by name, so a feature typed `T`
     * points to the parameter and not to an invented primitive type.
     */
    private fun convertTemplateSignature(
        parameters: List<UmlTemplateParameter>,
        owner: TemplateableElement,
    ): Map<String, Type> {
        // A classifier owns a RedefinableTemplateSignature (its `classifier` is mandatory); an operation owns a plain one.
        val signature =
            owner.createOwnedTemplateSignature(
                if (owner is Classifier) UMLPackage.Literals.REDEFINABLE_TEMPLATE_SIGNATURE else UMLPackage.Literals.TEMPLATE_SIGNATURE,
            )
        val types = LinkedHashMap<String, Type>()
        parameters.forEach { parameter ->
            if (parameter.kind == dev.kuml.uml.UmlTemplateParameterKind.OPERATION) {
                convertOperationTemplateParameter(parameter = parameter, signature = signature)
                return@forEach
            }
            val emfParameter = signature.createOwnedParameter(UMLPackage.Literals.CLASSIFIER_TEMPLATE_PARAMETER)
            val element = emfParameter.createOwnedParameteredElement(UMLPackage.Literals.CLASS) as EmfClass
            element.name = parameter.name
            types.putIfAbsent(parameter.name, element)
            val classifierParameter = emfParameter as org.eclipse.uml2.uml.ClassifierTemplateParameter
            classifierParameter.setAllowSubstitutable(parameter.allowSubstitutable)
            if (parameter.constrainingClassifierIds.isNotEmpty()) {
                parameter.constrainingClassifierIds.forEach { id ->
                    (classifierById[id] as? Classifier)?.let { classifierParameter.constrainingClassifiers.add(it) }
                        ?: warn(
                            "Template parameter '${parameter.name}': constraining classifier '$id' is no exported classifier and was left out",
                        )
                }
            } else {
                parameter.constrainingType?.let { name ->
                    nameIndex[name]?.let { classifierParameter.constrainingClassifiers.add(it) }
                        ?: warn(
                            "Template parameter '${parameter.name}': constraining type '$name' is no exported classifier and was left out",
                        )
                }
            }
            parameter.default?.let { name ->
                nameIndex[name]?.let { emfParameter.default = it }
                    ?: warn("Template parameter '${parameter.name}': default '$name' is no exported classifier and was left out")
            }
        }
        return types
    }

    /**
     * UML-0049: an operation template parameter either owns a parametered operation of its name, or refers to an
     * operation of the model, found after all operations are converted.
     */
    private fun convertOperationTemplateParameter(
        parameter: UmlTemplateParameter,
        signature: org.eclipse.uml2.uml.TemplateSignature,
    ) {
        val emfParameter = signature.createOwnedParameter(UMLPackage.Literals.OPERATION_TEMPLATE_PARAMETER)
        val target = parameter.parameteredElementId
        if (target == null) {
            val element = emfParameter.createOwnedParameteredElement(UMLPackage.Literals.OPERATION) as Operation
            element.name = parameter.name
        } else {
            redefinitionLinks += {
                (featureById[target] as? Operation)?.let { emfParameter.parameteredElement = it }
                    ?: warn("Template parameter '${parameter.name}': operation '$target' is no exported operation and was left out")
            }
        }
        parameter.default?.let { name ->
            nameIndex[name]?.let { emfParameter.default = it }
        }
    }

    /**
     * UML-0003: a binding is exported if its template has a signature. A substitution whose formal is not a parameter
     * of it, or whose actual names neither an exported classifier nor an existing primitive type, is left out.
     */
    private fun convertTemplateBindings(
        bindings: List<UmlTemplateBinding>,
        emfModel: EmfModel,
        index: Map<String, NamedElement>,
    ) {
        if (bindings.isEmpty()) return
        val typesByName = mutableMapOf<String, Type>()
        emfModel.ownedTypes.forEach { type -> type.name?.let { typesByName.putIfAbsent(it, type) } }
        bindings.forEach { binding ->
            val bound = index[binding.boundId] as? Classifier ?: return@forEach
            val signature = (index[binding.templateId] as? Classifier)?.ownedTemplateSignature ?: return@forEach
            val emfBinding = bound.createTemplateBinding(signature)
            val formals =
                signature.ownedParameters.associateBy { (it.parameteredElement as? NamedElement)?.name }
            binding.substitutions.forEach { substitution ->
                val formal = formals[substitution.formal]
                val actual = index[substitution.actual] as? Classifier ?: typesByName[substitution.actual] ?: nameIndex[substitution.actual]
                if (formal != null && actual != null) {
                    val emfSubstitution = emfBinding.createParameterSubstitution()
                    emfSubstitution.formal = formal
                    emfSubstitution.actual = actual
                }
            }
        }
    }

    public fun convertInterface(
        iface: UmlInterface,
        emfModel: EmfModel,
    ): EmfInterface {
        val emfInterface =
            createInterfaceShell(iface = iface, emfModel = emfModel, container = containerOf(id = iface.id, emfModel = emfModel))
        register(emfInterface)
        fillInterface(iface = iface, emfInterface = emfInterface, emfModel = emfModel)
        return emfInterface
    }

    private fun createInterfaceShell(
        iface: UmlInterface,
        emfModel: EmfModel,
        container: org.eclipse.uml2.uml.Package = emfModel,
    ): EmfInterface {
        val emfInterface = container.createOwnedInterface(iface.name)
        applyVisibility(elem = emfInterface, vis = iface.visibility)
        applyClassifierFlags(emf = emfInterface, classifier = iface)
        return emfInterface
    }

    private fun fillInterface(
        iface: UmlInterface,
        emfInterface: EmfInterface,
        emfModel: EmfModel,
    ) {
        templateTypes =
            if (iface.templateParameters.isNotEmpty()) {
                convertTemplateSignature(parameters = iface.templateParameters, owner = emfInterface)
            } else {
                emptyMap()
            }
        try {
            iface.attributes.forEach { prop -> convertInterfaceProperty(prop = prop, owner = emfInterface, emfModel = emfModel) }
            iface.operations.forEach { op -> convertInterfaceOperation(op = op, owner = emfInterface, emfModel = emfModel) }
        } finally {
            templateTypes = emptyMap()
        }
    }

    private fun createDataTypeShell(
        dataType: UmlDataType,
        emfModel: EmfModel,
        container: org.eclipse.uml2.uml.Package = emfModel,
    ): EmfDataType {
        val emfDataType = container.createOwnedType(dataType.name, UMLPackage.Literals.DATA_TYPE) as EmfDataType
        applyVisibility(elem = emfDataType, vis = dataType.visibility)
        applyClassifierFlags(emf = emfDataType, classifier = dataType)
        return emfDataType
    }

    private fun fillDataType(
        dataType: UmlDataType,
        emfDataType: EmfDataType,
        emfModel: EmfModel,
    ) {
        templateTypes =
            if (dataType.templateParameters.isNotEmpty()) {
                convertTemplateSignature(parameters = dataType.templateParameters, owner = emfDataType)
            } else {
                emptyMap()
            }
        try {
            dataType.attributes.forEach { prop ->
                val type =
                    if (prop.type.isUntyped) {
                        null
                    } else {
                        resolveType(
                            typeName = prop.type.name,
                            emfModel = emfModel,
                            referencedId = prop.type.referencedId,
                        )
                    }
                val emfProp = emfDataType.createOwnedAttribute(prop.name, type)
                if (!prop.type.isUntyped) noteUnresolvedType(element = emfProp, typeName = prop.type.name, type = type)
                applyPropertyDetails(emfProp = emfProp, prop = prop)
                linkPropertyRedefinition(emfProp = emfProp, prop = prop)
            }
            dataType.operations.forEach { op ->
                val emfOp = emfDataType.createOwnedOperation(op.name, null, null)
                withOperationTemplates(op = op, emfOp = emfOp) { applyOperationDetails(emfOp = emfOp, op = op, emfModel = emfModel) }
                linkOperationRedefinition(emfOp = emfOp, op = op)
            }
        } finally {
            templateTypes = emptyMap()
        }
    }

    public fun convertEnumeration(
        enum: UmlEnumeration,
        emfModel: EmfModel,
    ): org.eclipse.uml2.uml.Enumeration = convertEnumeration(enum = enum, emfModel = emfModel, container = emfModel)

    private fun convertEnumeration(
        enum: UmlEnumeration,
        emfModel: EmfModel,
        container: org.eclipse.uml2.uml.Package,
    ): org.eclipse.uml2.uml.Enumeration {
        val emfEnum = container.createOwnedEnumeration(enum.name)
        applyVisibility(elem = emfEnum, vis = enum.visibility)
        applyClassifierFlags(emf = emfEnum, classifier = enum)
        enum.literals.forEach { lit ->
            val emfLit = emfEnum.createOwnedLiteral(lit.name)
            applyVisibility(elem = emfLit, vis = lit.visibility)
        }
        if (enum.templateParameters.isNotEmpty()) convertTemplateSignature(parameters = enum.templateParameters, owner = emfEnum)
        return emfEnum
    }

    /** UML-0045: a collaboration's roles are owned attributes that are also its `collaborationRole`s; the role id is the `xmi:id`. */
    private fun fillCollaboration(
        collaboration: UmlCollaboration,
        emf: EmfCollaboration,
        emfModel: EmfModel,
    ) {
        collaboration.roles.forEach { role ->
            val type = resolveType(typeName = role.type.name, emfModel = emfModel, referencedId = role.type.referencedId)
            val property = emf.createOwnedAttribute(role.name, type)
            if (!role.type.isUntyped) noteUnresolvedType(element = property, typeName = role.type.name, type = type)
            applyMultiplicity(elem = property, mult = role.multiplicity)
            emf.collaborationRoles.add(property)
            exportedIds[property] = role.id
            roleProperties[role.id] = property
        }
    }

    /**
     * UML-0045: one `collaborationUse` per use, typed by its collaboration, with a `roleBinding` dependency per binding
     * (client = the owner's feature, supplier = the role) and the owner's `representation`. A reference that is not
     * exported is named in a warning and left out.
     */
    private fun convertCollaborationUses(
        owner: UmlCollaborationUseOwner,
        index: Map<String, NamedElement>,
    ) {
        val emfOwner = index[owner.id] as? Classifier ?: return
        val uses = HashMap<String, org.eclipse.uml2.uml.CollaborationUse>()
        owner.collaborationUses.forEach { use ->
            val emfUse = factory.createCollaborationUse()
            emfUse.name = use.name
            applyVisibility(elem = emfUse, vis = use.visibility)
            emfOwner.collaborationUses.add(emfUse)
            exportedIds[emfUse] = use.id
            uses[use.id] = emfUse
            val collaboration = index[use.typeId] as? EmfCollaboration
            if (collaboration != null) {
                emfUse.type = collaboration
            } else {
                warn("Collaboration use '${use.id}' names '${use.typeId}', which is no exported collaboration; its type was left out")
            }
            use.roleBindings.forEach { binding ->
                val role = roleProperties[binding.roleId]
                val target =
                    featureById[binding.targetId] as? Property ?: partProperties[binding.targetId] ?: roleProperties[binding.targetId]
                if (role == null || target == null) {
                    warn("Role binding '${binding.roleId}' to '${binding.targetId}' of '${use.id}' was left out: an end is not exported")
                    return@forEach
                }
                val dependency = factory.createDependency()
                dependency.clients.add(target)
                dependency.suppliers.add(role)
                emfUse.roleBindings.add(dependency)
            }
        }
        owner.representationId?.let { id ->
            uses[id]?.let { emfOwner.representation = it }
                ?: warn("Classifier '${owner.id}' names representation '$id', which is none of its uses; it was left out")
        }
    }

    // ── Feature converters ─────────────────────────────────────────────────────

    private fun convertProperty(
        prop: UmlProperty,
        owner: EmfClass,
        emfModel: EmfModel,
    ): Property {
        // Untyped attribute (UML-0038): the UML2 type stays unset.
        val type =
            if (prop.type.isUntyped) {
                null
            } else {
                resolveType(
                    typeName = prop.type.name,
                    emfModel = emfModel,
                    referencedId = prop.type.referencedId,
                )
            }
        val emfProp = owner.createOwnedAttribute(prop.name, type)
        if (!prop.type.isUntyped) noteUnresolvedType(element = emfProp, typeName = prop.type.name, type = type)
        applyPropertyDetails(emfProp = emfProp, prop = prop)
        linkPropertyRedefinition(emfProp = emfProp, prop = prop)
        return emfProp
    }

    private fun linkPropertyRedefinition(
        emfProp: Property,
        prop: UmlProperty,
    ) {
        featureById[prop.id] = emfProp
        val target = prop.redefinedPropertyId
        val targetName = prop.redefinedProperty?.takeIf { it.isNotBlank() }
        if (target != null || targetName != null || prop.subsettedProperties.isNotEmpty()) {
            redefinitionLinks += {
                linkRedefinedProperty(emfProp = emfProp, prop = prop, targetId = target, targetName = targetName)
                prop.subsettedProperties.forEach { linkSubsettedProperty(emfProp = emfProp, prop = prop, name = it) }
            }
        }
    }

    /** The id wins; without an id the name is looked up among the inherited attributes (UML-0066). */
    private fun linkRedefinedProperty(
        emfProp: Property,
        prop: UmlProperty,
        targetId: String?,
        targetName: String?,
    ) {
        if (targetId != null) {
            (featureById[targetId] as? Property)?.takeIf { it !== emfProp }?.let {
                if (it !in
                    emfProp.redefinedProperties
                ) {
                    emfProp.redefinedProperties.add(it)
                }
            }
                ?: warn("Property '${prop.id}' redefines '$targetId', which is no exported property; the redefinition was left out")
            return
        }
        val name = FeatureNameResolver.simpleName(targetName ?: return)
        val owner = emfProp.owner as? Classifier
        val candidates = owner?.let { FeatureNameResolver.inheritedProperties(owner = it, name = name) }.orEmpty()
        if (candidates.isEmpty()) {
            warn("Property '${prop.id}' redefines '$name', which is no inherited property; the redefinition was left out")
            return
        }
        if (candidates.size > 1) warn("Property '${prop.id}' redefines '$name', which is ambiguous; the first inherited property was used")
        if (candidates.first() !in emfProp.redefinedProperties) emfProp.redefinedProperties.add(candidates.first())
    }

    /** Subsets are looked up inherited first, then on the owner, then by a unique name in the model (UML-0066). */
    private fun linkSubsettedProperty(
        emfProp: Property,
        prop: UmlProperty,
        name: String,
    ) {
        val simple = FeatureNameResolver.simpleName(name)
        val owner = emfProp.owner as? Classifier
        val inherited = owner?.let { FeatureNameResolver.inheritedProperties(owner = it, name = simple) }.orEmpty()
        val own = owner?.attributes?.filter { it.name == simple && it !== emfProp }.orEmpty()
        val global =
            featureById.values
                .filterIsInstance<Property>()
                .filter { it.name == simple && it !== emfProp }
        val target =
            inherited.firstOrNull()
                ?: own.firstOrNull()
                ?: global.singleOrNull()
        if (target == null) {
            warn("Property '${prop.id}' subsets '$name', which is no known property; the subset was left out")
        } else if (target !in emfProp.subsettedProperties) {
            emfProp.subsettedProperties.add(target)
        }
    }

    /** UML-0009: a part is a private composite owned attribute; its id is the `xmi:id` so connectors can refer to it (UML-0063). */
    private fun convertPart(
        part: UmlPart,
        owner: EmfClass,
        emfModel: EmfModel,
    ) {
        val type = resolveType(typeName = part.type.name, emfModel = emfModel, referencedId = part.type.referencedId)
        val emfProp = owner.createOwnedAttribute(part.name.takeIf { it.isNotBlank() }, type)
        noteUnresolvedType(element = emfProp, typeName = part.type.name, type = type)
        applyMultiplicity(elem = emfProp, mult = part.multiplicity)
        emfProp.aggregation = EmfAggregationKind.COMPOSITE_LITERAL
        emfProp.visibility = VisibilityKind.PRIVATE_LITERAL
        exportedIds[emfProp] = part.id
        partProperties.putIfAbsent(part.id, emfProp)
        partOwners.putIfAbsent(part.id, owner)
    }

    private fun convertInterfaceProperty(
        prop: UmlProperty,
        owner: EmfInterface,
        emfModel: EmfModel,
    ): Property {
        val type =
            if (prop.type.isUntyped) {
                null
            } else {
                resolveType(
                    typeName = prop.type.name,
                    emfModel = emfModel,
                    referencedId = prop.type.referencedId,
                )
            }
        val emfProp = owner.createOwnedAttribute(prop.name, type)
        if (!prop.type.isUntyped) noteUnresolvedType(element = emfProp, typeName = prop.type.name, type = type)
        applyPropertyDetails(emfProp = emfProp, prop = prop)
        linkPropertyRedefinition(emfProp = emfProp, prop = prop)
        return emfProp
    }

    /** UML-0043: `isAbstract`, `isFinalSpecialization` and `isLeaf`; a default value leaves the XMI attribute out. */
    private fun applyClassifierFlags(
        emf: Classifier,
        classifier: dev.kuml.uml.UmlClassifier,
    ) {
        emf.setIsAbstract(classifier.isAbstract)
        emf.setIsFinalSpecialization(classifier.isFinalSpecialization)
        emf.setIsLeaf(classifier.isLeaf)
    }

    private fun applyPropertyDetails(
        emfProp: Property,
        prop: UmlProperty,
    ) {
        applyVisibility(elem = emfProp, vis = prop.visibility)
        applyMultiplicity(elem = emfProp, mult = prop.multiplicity)
        emfProp.setIsStatic(prop.isStatic)
        emfProp.setIsReadOnly(prop.isReadOnly)
        emfProp.setIsDerived(prop.isDerived)
        // UML-0052. `subsettedProperty` is resolved by name when the redefinition links run (UML-0066).
        emfProp.setIsDerivedUnion(prop.isDerivedUnion)
        emfProp.setIsID(prop.isID)
        emfProp.setIsOrdered(prop.isOrdered)
        emfProp.setIsUnique(prop.isUnique)
        emfProp.setIsLeaf(prop.isLeaf)
        if (prop.defaultValue != null) {
            emfProp.default = prop.defaultValue
        }
    }

    private fun convertOperation(
        op: UmlOperation,
        owner: EmfClass,
        emfModel: EmfModel,
    ): Operation {
        val emfOp = owner.createOwnedOperation(op.name, null, null)
        withOperationTemplates(op = op, emfOp = emfOp) { applyOperationDetails(emfOp = emfOp, op = op, emfModel = emfModel) }
        linkOperationRedefinition(emfOp = emfOp, op = op)
        return emfOp
    }

    /**
     * UML-0049: the signature of an operation is created first, so a type named like one of its parameters resolves to
     * that parameter, the innermost scope winning over a parameter of the owner.
     */
    private fun withOperationTemplates(
        op: UmlOperation,
        emfOp: Operation,
        body: () -> Unit,
    ) {
        if (op.templateParameters.isEmpty()) return body()
        val saved = templateTypes
        templateTypes = saved + convertTemplateSignature(parameters = op.templateParameters, owner = emfOp)
        try {
            body()
        } finally {
            templateTypes = saved
        }
    }

    private fun linkOperationRedefinition(
        emfOp: Operation,
        op: UmlOperation,
    ) {
        featureById[op.id] = emfOp
        op.redefinedOperationIds.forEach { target ->
            redefinitionLinks += {
                (featureById[target] as? Operation)?.takeIf { it !== emfOp }?.let {
                    if (it !in
                        emfOp.redefinedOperations
                    ) {
                        emfOp.redefinedOperations.add(it)
                    }
                }
                    ?: warn("Operation '${op.id}' redefines '$target', which is no exported operation; the redefinition was left out")
            }
        }
        // UML-0066: names alone (no ids) are looked up among the inherited operations.
        if (op.redefinedOperationIds.isEmpty()) {
            op.redefinedOperations.filter { it.isNotBlank() }.forEach { raw ->
                redefinitionLinks += { linkRedefinedOperationByName(emfOp = emfOp, op = op, raw = raw) }
            }
        }
    }

    private fun linkRedefinedOperationByName(
        emfOp: Operation,
        op: UmlOperation,
        raw: String,
    ) {
        val name = FeatureNameResolver.simpleName(raw)
        val owner = emfOp.owner as? Classifier
        val candidates = owner?.let { FeatureNameResolver.inheritedOperations(owner = it, name = name) }.orEmpty()
        val target = FeatureNameResolver.pickOverload(candidates = candidates, paramCount = op.parameters.size)
        when {
            target == null -> warn("Operation '${op.id}' redefines '$name', which is no inherited operation; the redefinition was left out")
            else -> {
                if (candidates.size >
                    1
                ) {
                    warn("Operation '${op.id}' redefines '$name', which is overloaded; the overload by parameter count was used")
                }
                if (target !in emfOp.redefinedOperations) emfOp.redefinedOperations.add(target)
            }
        }
    }

    private fun convertInterfaceOperation(
        op: UmlOperation,
        owner: EmfInterface,
        emfModel: EmfModel,
    ): Operation {
        val emfOp = owner.createOwnedOperation(op.name, null, null)
        withOperationTemplates(op = op, emfOp = emfOp) { applyOperationDetails(emfOp = emfOp, op = op, emfModel = emfModel) }
        linkOperationRedefinition(emfOp = emfOp, op = op)
        return emfOp
    }

    private fun convertConcurrency(kind: dev.kuml.uml.CallConcurrencyKind): org.eclipse.uml2.uml.CallConcurrencyKind =
        when (kind) {
            dev.kuml.uml.CallConcurrencyKind.SEQUENTIAL -> org.eclipse.uml2.uml.CallConcurrencyKind.SEQUENTIAL_LITERAL
            dev.kuml.uml.CallConcurrencyKind.GUARDED -> org.eclipse.uml2.uml.CallConcurrencyKind.GUARDED_LITERAL
            dev.kuml.uml.CallConcurrencyKind.CONCURRENT -> org.eclipse.uml2.uml.CallConcurrencyKind.CONCURRENT_LITERAL
        }

    private fun convertEffect(kind: dev.kuml.uml.ParameterEffectKind): org.eclipse.uml2.uml.ParameterEffectKind =
        when (kind) {
            dev.kuml.uml.ParameterEffectKind.CREATE -> org.eclipse.uml2.uml.ParameterEffectKind.CREATE_LITERAL
            dev.kuml.uml.ParameterEffectKind.READ -> org.eclipse.uml2.uml.ParameterEffectKind.READ_LITERAL
            dev.kuml.uml.ParameterEffectKind.UPDATE -> org.eclipse.uml2.uml.ParameterEffectKind.UPDATE_LITERAL
            dev.kuml.uml.ParameterEffectKind.DELETE -> org.eclipse.uml2.uml.ParameterEffectKind.DELETE_LITERAL
        }

    private fun applyOperationDetails(
        emfOp: Operation,
        op: UmlOperation,
        emfModel: EmfModel,
    ) {
        applyVisibility(elem = emfOp, vis = op.visibility)
        emfOp.setIsAbstract(op.isAbstract)
        emfOp.setIsStatic(op.isStatic)
        emfOp.setIsLeaf(op.isLeaf)
        emfOp.setIsQuery(op.isQuery)
        emfOp.setConcurrency(convertConcurrency(op.concurrency))
        op.raisedExceptions.forEach { exception ->
            val exceptionType = resolveType(typeName = exception.name, emfModel = emfModel)
            noteUnresolvedType(element = emfOp, typeName = exception.name, type = exceptionType)
            if (exceptionType != null) emfOp.raisedExceptions.add(exceptionType)
        }

        // Return type via createReturnResult
        val returnTypeRef = op.returnType
        if (returnTypeRef != null) {
            val retType = resolveType(typeName = returnTypeRef.name, emfModel = emfModel, referencedId = returnTypeRef.referencedId)
            val result = emfOp.createReturnResult(null, retType)
            noteUnresolvedType(element = result, typeName = returnTypeRef.name, type = retType)
        }

        // IN/OUT/INOUT parameters
        val emfParameters = mutableMapOf<String, org.eclipse.uml2.uml.Parameter>()
        op.parameters.forEach { param ->
            val paramType = resolveType(typeName = param.type.name, emfModel = emfModel, referencedId = param.type.referencedId)
            val emfParam = emfOp.createOwnedParameter(param.name, paramType)
            noteUnresolvedType(element = emfParam, typeName = param.type.name, type = paramType)
            applyParameterDetails(emfParam = emfParam, param = param)
            emfParameters[param.id] = emfParam
        }
        convertParameterSets(op = op, emfOp = emfOp, emfParameters = emfParameters)
        if (op.methodIds.isNotEmpty()) {
            // UML-0050: the ids travel as comments; the behaviors themselves are not exported.
            op.methodIds.forEach { emfOp.createOwnedComment().body = "$METHOD_COMMENT_PREFIX$it" }
            warn(
                "Operation '${op.id.take(MAX_WARN_ID)}' has method(s); exported as kuml:method comment, " +
                    "the behaviors themselves are not exported",
            )
        }
    }

    private fun applyParameterDetails(
        emfParam: org.eclipse.uml2.uml.Parameter,
        param: dev.kuml.uml.UmlParameter,
    ) {
        emfParam.direction = convertDirection(param.direction)
        if (param.defaultValue != null) {
            emfParam.default = param.defaultValue
        }
        // UML-0050
        if (param.multiplicity != Multiplicity()) applyMultiplicity(elem = emfParam, mult = param.multiplicity)
        emfParam.setIsOrdered(param.isOrdered)
        emfParam.setIsUnique(param.isUnique)
        emfParam.setIsException(param.isException)
        emfParam.setIsStream(param.isStream)
        param.effect?.let { emfParam.setEffect(convertEffect(it)) }
    }

    /**
     * UML-0079 / UML-0080: an activity with its parameters, nodes, pins and edges. In a diagram with one activity and
     * no owner reference that activity owns every node and edge. With several or nested frames (UML-0077) every
     * activity owns the nodes whose `ownerActivityId` names it and the edges that start at such a node; nodes without
     * an owner are left out with a warning. An inner activity is exported as a
     * child `ownedBehavior` of its outer activity. A node, pin or edge that cannot be
     * exported is left out with a warning of its own; [reportDroppedElements] covers only diagrams without an activity.
     */
    private fun convertActivities(
        diagram: KumlDiagram,
        emfModel: EmfModel,
    ) {
        val activities = flatElements.filterIsInstance<dev.kuml.uml.UmlActivity>()
        if (activities.isEmpty()) return
        val nodes = flatElements.filterIsInstance<dev.kuml.uml.UmlActivityNode>()
        val edges = flatElements.filterIsInstance<dev.kuml.uml.UmlActivityEdge>()
        val exportedParameterIds =
            activities
                .flatMap { a ->
                    a.parameters.take(dev.kuml.uml.UmlActivity.MAX_PARAMETERS).map { it.id }
                }.toSet()
        nodes
            .filter { it.kind == dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_PARAMETER && it.parameterId !in exportedParameterIds }
            .forEach { warn("Activity parameter node '${it.id.take(MAX_WARN_ID)}' names no exported parameter and was left out") }
        val emfNodes = mutableMapOf<String, org.eclipse.uml2.uml.ActivityNode>()
        // Pins and (UML-0090) expansion nodes: everything an edge end can name through a pin ID.
        val emfPins = mutableMapOf<String, org.eclipse.uml2.uml.ActivityNode>()
        val pinOwners = mutableMapOf<String, String>()
        val grouped =
            dev.kuml.uml.ActivityFrames
                .mode(flatElements) == dev.kuml.uml.ActivityFrames.Mode.GROUPED
        val parameterOwners =
            dev.kuml.uml.ActivityFrames
                .parameterOwners(activities)
        val emfActivitiesById = mutableMapOf<String, org.eclipse.uml2.uml.Activity>()
        // UML-0083: a call behavior action may name an activity that is exported later, so `behavior` is set in a second pass.
        val pendingCalls = mutableListOf<Pair<org.eclipse.uml2.uml.CallBehaviorAction, String>>()
        // UML-0090: `represents` may name an activity or node that is exported later, so it is set in a second pass, too.
        val pendingRepresents = mutableListOf<Pair<org.eclipse.uml2.uml.ActivityPartition, String>>()
        val nodeOwner =
            nodes.associate {
                it.id to
                    dev.kuml.uml.ActivityFrames
                        .effectiveOwner(node = it, parameterOwners = parameterOwners)
            }
        if (grouped) {
            nodes
                .filter { nodeOwner[it.id] == null }
                .take(MAX_WARN_NODES)
                .forEach { warn("Activity node '${it.id.take(MAX_WARN_ID)}' belongs to no activity frame and was left out") }
        }
        activities.forEachIndexed { index, activity ->
            val emfOwner = activity.ownerActivityId?.let { emfActivitiesById[it] }
            val emfActivity =
                if (grouped && emfOwner != null) {
                    emfOwner.createOwnedBehavior(activity.name, UMLPackage.Literals.ACTIVITY) as org.eclipse.uml2.uml.Activity
                } else {
                    emfModel.createPackagedElement(activity.name, UMLPackage.Literals.ACTIVITY) as org.eclipse.uml2.uml.Activity
                }
            emfActivitiesById.putIfAbsent(activity.id, emfActivity)
            applyVisibility(elem = emfActivity, vis = activity.visibility)
            exportedIds[emfActivity] = activity.id
            register(emfActivity)
            convertVariables(activity = activity, emfActivity = emfActivity, emfModel = emfModel)
            val emfParameters = mutableMapOf<String, org.eclipse.uml2.uml.Parameter>()
            activity.parameters.take(dev.kuml.uml.UmlActivity.MAX_PARAMETERS).forEach { param ->
                val paramType = resolveType(typeName = param.type.name, emfModel = emfModel, referencedId = param.type.referencedId)
                val emfParam = emfActivity.createOwnedParameter(param.name, paramType)
                noteUnresolvedType(element = emfParam, typeName = param.type.name, type = paramType)
                applyParameterDetails(emfParam = emfParam, param = param)
                exportedIds[emfParam] = param.id
                emfParameters[param.id] = emfParam
            }
            nodes
                .filter { it.kind == dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_PARAMETER }
                .forEach { node ->
                    val emfParam = node.parameterId?.let { emfParameters[it] } ?: return@forEach
                    val emfNode =
                        emfActivity.createOwnedNode(node.name, UMLPackage.Literals.ACTIVITY_PARAMETER_NODE)
                            as org.eclipse.uml2.uml.ActivityParameterNode
                    emfNode.parameter = emfParam
                    exportedIds[emfNode] = node.id
                    emfNodes.putIfAbsent(node.id, emfNode)
                }
            if (index == 0 || grouped) {
                val ownNodes = if (grouped) nodes.filter { nodeOwner[it.id] == activity.id } else nodes
                val ownEdges = if (grouped) edges.filter { nodeOwner[it.sourceId] == activity.id } else edges
                convertActivityNodes(
                    nodes = ownNodes,
                    emfActivity = emfActivity,
                    emfModel = emfModel,
                    emfNodes = emfNodes,
                    emfPins = emfPins,
                    pinOwners = pinOwners,
                    pendingCalls = pendingCalls,
                )
                val emfEdges = mutableMapOf<String, org.eclipse.uml2.uml.ActivityEdge>()
                convertActivityEdges(
                    edges = ownEdges,
                    emfActivity = emfActivity,
                    emfNodes = emfNodes,
                    emfPins = emfPins,
                    pinOwners = pinOwners,
                    emfEdges = emfEdges,
                )
                convertActivityPartitions(
                    activity = activity,
                    members = ownNodes,
                    emfActivity = emfActivity,
                    emfNodes = emfNodes,
                    emfEdges = emfEdges,
                    pendingRepresents = pendingRepresents,
                )
                convertInterruptibleRegions(
                    activity = activity,
                    members = ownNodes,
                    emfActivity = emfActivity,
                    emfNodes = emfNodes,
                    emfEdges = emfEdges,
                )
                convertExceptionHandlers(activity = activity, emfNodes = emfNodes, emfPins = emfPins, emfModel = emfModel)
            }
        }
        for ((emfCall, calledId) in pendingCalls) {
            val target = emfActivitiesById[calledId]
            if (target == null) {
                warn(
                    "Call behavior action '${exportedIds[emfCall].orEmpty().take(
                        MAX_WARN_ID,
                    )}' names no exported activity; behavior left out",
                )
            } else {
                emfCall.behavior = target
            }
        }
        var unresolvedRepresents = 0
        for ((emfPartition, id) in pendingRepresents) {
            val target =
                classifierById[id] ?: featureById[id] ?: partProperties[id] ?: roleProperties[id] ?: instanceIndex[id]
                    ?: emfActivitiesById[id] ?: emfNodes[id]
            // Only an element that hangs in this model can be referenced, else saving the resource fails.
            if (target != null &&
                org.eclipse.emf.ecore.util.EcoreUtil
                    .getRootContainer(target) === emfModel
            ) {
                emfPartition.represents = target
            } else if (unresolvedRepresents++ < MAX_WARN_NODES) {
                warn(
                    "Activity partition '${exportedIds[emfPartition].orEmpty().take(MAX_WARN_ID)}' represents " +
                        "'${id.take(MAX_WARN_ID)}', which is not an element of the XMI export; left out",
                )
            }
        }
    }

    /**
     * UML-0082: the partitions of [activity] and their node membership. The partition owns the membership in UML
     * (`ActivityPartition.node`), so it is set here, after the nodes exist. A partition ID that names no partition of this
     * activity is left out with a warning.
     */
    private fun convertActivityPartitions(
        activity: dev.kuml.uml.UmlActivity,
        members: List<dev.kuml.uml.UmlActivityNode>,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfNodes: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        emfEdges: Map<String, org.eclipse.uml2.uml.ActivityEdge>,
        pendingRepresents: MutableList<Pair<org.eclipse.uml2.uml.ActivityPartition, String>>,
    ) {
        val limit = dev.kuml.uml.UmlActivity.MAX_PARTITIONS
        if (activity.partitions.size >
            limit
        ) {
            warn("${activity.partitions.size - limit} activity partition(s) beyond the limit of $limit were left out")
        }
        val seen = HashSet<String>()
        for (partition in activity.partitions.take(limit)) {
            if (!seen.add(partition.id)) warn("Activity partition '${partition.id.take(MAX_WARN_ID)}' repeats an id and was left out")
        }
        val emfPartitions = mutableMapOf<String, org.eclipse.uml2.uml.ActivityPartition>()
        // UML-0090: preorder, so the super partition exists before its sub-partitions.
        val tree =
            dev.kuml.uml.ActivityPartitionTree
                .of(activity.partitions)
        var warnedEdges = 0
        for (partition in tree.preorder) {
            if (partition.id in tree.defects) {
                warn(
                    "Activity partition '${partition.id.take(MAX_WARN_ID)}' has an unusable super partition and was " +
                        "exported at the top level",
                )
            }
            val name = partition.name.take(dev.kuml.uml.UmlActivityPartition.MAX_NAME_CHARS)
            val parent = tree.parentOf(partition.id)?.let { emfPartitions.getValue(it) }
            val emfPartition = parent?.createSubpartition(name) ?: emfActivity.createPartition(name)
            exportedIds[emfPartition] = partition.id
            emfPartitions[partition.id] = emfPartition
            // UML-0090: only set what differs from the default, so that a plain partition stays as before.
            if (partition.isDimension) emfPartition.setIsDimension(true)
            if (partition.isExternal) emfPartition.setIsExternal(true)
            partition.representsId?.let { pendingRepresents += emfPartition to it }
            for (eid in partition.edgeIds.take(dev.kuml.uml.UmlActivityPartition.MAX_EDGES_PER_PARTITION).distinct()) {
                val emfEdge = emfEdges[eid]
                if (emfEdge != null) {
                    emfPartition.edges.add(emfEdge)
                } else if (warnedEdges++ < MAX_WARN_NODES) {
                    warn(
                        "Activity partition '${partition.id.take(MAX_WARN_ID)}' names edge '${eid.take(MAX_WARN_ID)}' " +
                            "of no exported edge; left out",
                    )
                }
            }
        }
        var warned = 0
        for (node in members) {
            val emfNode = emfNodes[node.id] ?: continue
            for (pid in node.partitionIds.take(dev.kuml.uml.UmlActivityNode.MAX_PARTITIONS_PER_NODE).distinct()) {
                val emfPartition = emfPartitions[pid]
                if (emfPartition == null) {
                    if (warned++ < MAX_WARN_NODES) {
                        warn(
                            "Activity node '${node.id.take(MAX_WARN_ID)}' names partition '${pid.take(MAX_WARN_ID)}' " +
                                "of no exported partition; membership left out",
                        )
                    }
                } else {
                    emfPartition.nodes.add(emfNode)
                }
            }
        }
    }

    /**
     * UML-0090: the interruptible regions of [activity], their node membership and interrupting edges. The region owns
     * the membership in UML (`InterruptibleActivityRegion.node`), so it is set here after nodes and edges exist. An unknown
     * region or edge ID is left out with a warning.
     */
    private fun convertInterruptibleRegions(
        activity: dev.kuml.uml.UmlActivity,
        members: List<dev.kuml.uml.UmlActivityNode>,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfNodes: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        emfEdges: Map<String, org.eclipse.uml2.uml.ActivityEdge>,
    ) {
        val limit = dev.kuml.uml.UmlActivity.MAX_REGIONS
        if (activity.regions.size > limit) {
            warn("${activity.regions.size - limit} interruptible region(s) beyond the limit of $limit were left out")
        }
        val emfRegions = mutableMapOf<String, org.eclipse.uml2.uml.InterruptibleActivityRegion>()
        for (region in activity.regions.take(limit)) {
            if (region.id in emfRegions) {
                warn("Interruptible region '${region.id.take(MAX_WARN_ID)}' repeats an id and was left out")
                continue
            }
            val emfRegion =
                emfActivity.createOwnedGroup(
                    region.name.take(dev.kuml.uml.UmlInterruptibleRegion.MAX_NAME_CHARS),
                    UMLPackage.Literals.INTERRUPTIBLE_ACTIVITY_REGION,
                ) as org.eclipse.uml2.uml.InterruptibleActivityRegion
            exportedIds[emfRegion] = region.id
            emfRegions[region.id] = emfRegion
            for (eid in region.interruptingEdgeIds.take(dev.kuml.uml.UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES).distinct()) {
                val emfEdge = emfEdges[eid]
                if (emfEdge == null) {
                    warn(
                        "Interruptible region '${region.id.take(MAX_WARN_ID)}' names interrupting edge '${eid.take(MAX_WARN_ID)}' " +
                            "of no exported edge; left out",
                    )
                } else {
                    emfRegion.interruptingEdges.add(emfEdge)
                }
            }
        }
        var warned = 0
        for (node in members) {
            val emfNode = emfNodes[node.id] ?: continue
            for (rid in node.regionIds.take(dev.kuml.uml.UmlActivityNode.MAX_REGIONS_PER_NODE).distinct()) {
                val emfRegion = emfRegions[rid]
                if (emfRegion == null) {
                    if (warned++ < MAX_WARN_NODES) {
                        warn(
                            "Activity node '${node.id.take(MAX_WARN_ID)}' names region '${rid.take(MAX_WARN_ID)}' " +
                                "of no exported region; membership left out",
                        )
                    }
                } else {
                    emfRegion.nodes.add(emfNode)
                }
            }
        }
    }

    /**
     * Wave D1: the exception handlers of [activity] as `ExceptionHandler` of the protected `ExecutableNode`. A handler
     * that names an unknown node or pin, or a node that is not executable, is left out with a warning. Each exception
     * type is the exported classifier of that name, else a class of that name in the model (one per name).
     */
    private fun convertExceptionHandlers(
        activity: dev.kuml.uml.UmlActivity,
        emfNodes: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        emfPins: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        emfModel: EmfModel,
    ) {
        val limit = dev.kuml.uml.UmlExceptionHandler.MAX_PER_ACTIVITY
        if (activity.exceptionHandlers.size > limit) {
            warn("${activity.exceptionHandlers.size - limit} exception handler(s) beyond the limit of $limit were left out")
        }
        for (handler in activity.exceptionHandlers.take(limit)) {
            val protectedNode = emfNodes[handler.protectedNodeId] as? org.eclipse.uml2.uml.ExecutableNode
            val body = emfNodes[handler.handlerBodyId] as? org.eclipse.uml2.uml.ExecutableNode
            val input = emfPins[handler.exceptionInputPinId] as? org.eclipse.uml2.uml.ObjectNode
            if (protectedNode == null || body == null || input == null) {
                warn("Exception handler '${handler.id.take(MAX_WARN_ID)}' names a node or pin of no exported element; left out")
                continue
            }
            val emfHandler = protectedNode.createHandler()
            exportedIds[emfHandler] = handler.id
            emfHandler.handlerBody = body
            emfHandler.exceptionInput = input
            for (name in handler.exceptionTypes.take(dev.kuml.uml.UmlExceptionHandler.MAX_EXCEPTION_TYPES)) {
                val typeName = name.take(dev.kuml.uml.UmlExceptionHandler.MAX_TYPE_NAME_CHARS)
                if (typeName.isBlank()) continue
                val classifier: org.eclipse.uml2.uml.Classifier =
                    nameIndex[typeName]
                        ?: exceptionTypesByName.getOrPut(typeName) {
                            emfModel.createPackagedElement(typeName, UMLPackage.Literals.CLASS) as org.eclipse.uml2.uml.Class
                        }
                emfHandler.exceptionTypes.add(classifier)
            }
        }
    }

    private fun convertActivityNodes(
        nodes: List<dev.kuml.uml.UmlActivityNode>,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfModel: EmfModel,
        emfNodes: MutableMap<String, org.eclipse.uml2.uml.ActivityNode>,
        emfPins: MutableMap<String, org.eclipse.uml2.uml.ActivityNode>,
        pinOwners: MutableMap<String, String>,
        pendingCalls: MutableList<Pair<org.eclipse.uml2.uml.CallBehaviorAction, String>>,
    ) {
        // Wave D8: the actions owned by an action input pin are created inside their pin (`fromAction`), not in the activity.
        nodesInActivity = nodes.associateBy { it.id }
        emfNodesSeen.clear()
        val ownedByPins =
            dev.kuml.uml.UmlPinExpressions
                .embeddedActionIds(nodes)
        val candidates = nodes.filter { it.kind != dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_PARAMETER && it.id !in ownedByPins }
        if (candidates.size > dev.kuml.uml.UmlActivity.MAX_NODES) {
            warn(
                "${candidates.size - dev.kuml.uml.UmlActivity.MAX_NODES} activity node(s) beyond the limit of ${dev.kuml.uml.UmlActivity.MAX_NODES} were left out",
            )
        }
        // UML-0090: a node inside a structured node is created in its parent, so parents come first. Passes over a
        // waiting list, at most MAX_STRUCTURE_DEPTH + 1 of them; what is left (cycle, too deep) is exported flat.
        val pending = candidates.take(dev.kuml.uml.UmlActivity.MAX_NODES).toMutableList()
        val pendingIds = pending.mapTo(HashSet()) { it.id }
        var pass = 0
        while (pending.isNotEmpty()) {
            val last = pass >= dev.kuml.uml.UmlActivityNode.MAX_STRUCTURE_DEPTH + 1
            var progressed = false
            val iterator = pending.iterator()
            while (iterator.hasNext()) {
                val node = iterator.next()
                val parentId = node.parentNodeId
                val parentEmf = parentId?.let { emfNodes[it] as? org.eclipse.uml2.uml.StructuredActivityNode }
                val waiting = parentId != null && parentEmf == null && parentId in pendingIds && parentId != node.id
                if (waiting && !last) continue
                if (parentId != null && parentEmf == null) {
                    warn(
                        "Activity node '${node.id.take(MAX_WARN_ID)}' names parent '${parentId.take(MAX_WARN_ID)}', " +
                            "which is not an exported structured node; exported flat",
                    )
                }
                iterator.remove()
                pendingIds.remove(node.id)
                progressed = true
                exportActivityNode(
                    node = node,
                    emfParent = parentEmf,
                    emfActivity = emfActivity,
                    emfModel = emfModel,
                    emfNodes = emfNodes,
                    emfPins = emfPins,
                    pinOwners = pinOwners,
                    pendingCalls = pendingCalls,
                )
            }
            pass++
            if (!progressed && !last) pass = dev.kuml.uml.UmlActivityNode.MAX_STRUCTURE_DEPTH + 1
        }
    }

    /** The nodes of the activity that is converted just now, by ID (to find the action an action input pin owns, wave D8). */
    private var nodesInActivity: Map<String, dev.kuml.uml.UmlActivityNode> = emptyMap()

    /** Nesting depth of the action input pin that is converted just now. */
    private var embedDepth: Int = 0

    private fun exportActivityNode(
        node: dev.kuml.uml.UmlActivityNode,
        fromPin: org.eclipse.uml2.uml.ActionInputPin? = null,
        emfParent: org.eclipse.uml2.uml.StructuredActivityNode?,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfModel: EmfModel,
        emfNodes: MutableMap<String, org.eclipse.uml2.uml.ActivityNode>,
        emfPins: MutableMap<String, org.eclipse.uml2.uml.ActivityNode>,
        pinOwners: MutableMap<String, String>,
        pendingCalls: MutableList<Pair<org.eclipse.uml2.uml.CallBehaviorAction, String>>,
    ) {
        if (node.id in emfNodes) {
            warn("Activity node '${node.id.take(MAX_WARN_ID)}' repeats an id and was left out")
            return
        }
        val literal =
            when (node.kind) {
                dev.kuml.uml.UmlActivityNodeKind.ACTION ->
                    when {
                        node.isExpansionRegion -> UMLPackage.Literals.EXPANSION_REGION
                        node.isStructured -> UMLPackage.Literals.STRUCTURED_ACTIVITY_NODE
                        else -> UMLPackage.Literals.OPAQUE_ACTION
                    }
                dev.kuml.uml.UmlActivityNodeKind.CALL_BEHAVIOR -> UMLPackage.Literals.CALL_BEHAVIOR_ACTION
                // Wave D7: the structured control nodes are metaclasses of their own; they extend StructuredActivityNode.
                dev.kuml.uml.UmlActivityNodeKind.CONDITIONAL_NODE -> UMLPackage.Literals.CONDITIONAL_NODE
                dev.kuml.uml.UmlActivityNodeKind.LOOP_NODE -> UMLPackage.Literals.LOOP_NODE
                dev.kuml.uml.UmlActivityNodeKind.SEQUENCE_NODE -> UMLPackage.Literals.SEQUENCE_NODE
                dev.kuml.uml.UmlActivityNodeKind.SEND_SIGNAL -> UMLPackage.Literals.SEND_SIGNAL_ACTION
                dev.kuml.uml.UmlActivityNodeKind.ACCEPT_EVENT,
                dev.kuml.uml.UmlActivityNodeKind.ACCEPT_TIME_EVENT,
                -> UMLPackage.Literals.ACCEPT_EVENT_ACTION
                dev.kuml.uml.UmlActivityNodeKind.CREATE_OBJECT -> UMLPackage.Literals.CREATE_OBJECT_ACTION
                dev.kuml.uml.UmlActivityNodeKind.DESTROY_OBJECT -> UMLPackage.Literals.DESTROY_OBJECT_ACTION
                dev.kuml.uml.UmlActivityNodeKind.READ_SELF -> UMLPackage.Literals.READ_SELF_ACTION
                dev.kuml.uml.UmlActivityNodeKind.VALUE_SPECIFICATION -> UMLPackage.Literals.VALUE_SPECIFICATION_ACTION
                dev.kuml.uml.UmlActivityNodeKind.RAISE_EXCEPTION -> UMLPackage.Literals.RAISE_EXCEPTION_ACTION
                dev.kuml.uml.UmlActivityNodeKind.BROADCAST_SIGNAL -> UMLPackage.Literals.BROADCAST_SIGNAL_ACTION
                dev.kuml.uml.UmlActivityNodeKind.READ_VARIABLE -> UMLPackage.Literals.READ_VARIABLE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.ADD_VARIABLE_VALUE -> UMLPackage.Literals.ADD_VARIABLE_VALUE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> UMLPackage.Literals.REMOVE_VARIABLE_VALUE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.CLEAR_VARIABLE -> UMLPackage.Literals.CLEAR_VARIABLE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.READ_STRUCTURAL_FEATURE -> UMLPackage.Literals.READ_STRUCTURAL_FEATURE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE -> UMLPackage.Literals.CLEAR_STRUCTURAL_FEATURE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> UMLPackage.Literals.ADD_STRUCTURAL_FEATURE_VALUE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE ->
                    UMLPackage.Literals.REMOVE_STRUCTURAL_FEATURE_VALUE_ACTION
                dev.kuml.uml.UmlActivityNodeKind.READ_LINK -> UMLPackage.Literals.READ_LINK_ACTION
                dev.kuml.uml.UmlActivityNodeKind.CREATE_LINK -> UMLPackage.Literals.CREATE_LINK_ACTION
                dev.kuml.uml.UmlActivityNodeKind.DESTROY_LINK -> UMLPackage.Literals.DESTROY_LINK_ACTION
                dev.kuml.uml.UmlActivityNodeKind.CLEAR_ASSOCIATION -> UMLPackage.Literals.CLEAR_ASSOCIATION_ACTION
                dev.kuml.uml.UmlActivityNodeKind.INITIAL -> UMLPackage.Literals.INITIAL_NODE
                dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_FINAL -> UMLPackage.Literals.ACTIVITY_FINAL_NODE
                dev.kuml.uml.UmlActivityNodeKind.FLOW_FINAL -> UMLPackage.Literals.FLOW_FINAL_NODE
                dev.kuml.uml.UmlActivityNodeKind.DECISION -> UMLPackage.Literals.DECISION_NODE
                dev.kuml.uml.UmlActivityNodeKind.MERGE -> UMLPackage.Literals.MERGE_NODE
                dev.kuml.uml.UmlActivityNodeKind.FORK -> UMLPackage.Literals.FORK_NODE
                dev.kuml.uml.UmlActivityNodeKind.JOIN -> UMLPackage.Literals.JOIN_NODE
                dev.kuml.uml.UmlActivityNodeKind.OBJECT -> UMLPackage.Literals.CENTRAL_BUFFER_NODE
                dev.kuml.uml.UmlActivityNodeKind.DATA_STORE -> UMLPackage.Literals.DATA_STORE_NODE
                dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_PARAMETER -> return
            }
        val emfNode =
            fromPin?.createFromAction(node.name, literal)
                ?: emfParent?.createNode(node.name, literal)
                ?: emfActivity.createOwnedNode(node.name, literal)
        exportedIds[emfNode] = node.id
        emfNodes[node.id] = emfNode
        if (node.kind.isStructuredControlKind) {
            when (emfNode) {
                is org.eclipse.uml2.uml.ConditionalNode -> {
                    emfNode.setIsAssured(node.isAssured)
                    emfNode.setIsDeterminate(node.isDeterminate)
                }
                is org.eclipse.uml2.uml.LoopNode -> emfNode.setIsTestedFirst(node.isTestedFirst)
                else -> Unit
            }
            if (node.kind != dev.kuml.uml.UmlActivityNodeKind.SEQUENCE_NODE) {
                warn(
                    "Clauses, sections and loop variables of '${node.id.take(
                        MAX_WARN_ID,
                    )}' were not exported; only the node, its flags and its content",
                )
            }
        }
        if (emfNode is org.eclipse.uml2.uml.CallBehaviorAction) {
            val calledId = node.calledActivityId
            if (calledId.isNullOrBlank()) {
                warn("Call behavior action '${node.id.take(MAX_WARN_ID)}' names no activity; behavior left out")
            } else {
                pendingCalls += emfNode to calledId
            }
        }
        if (emfNode is org.eclipse.uml2.uml.SendSignalAction || emfNode is org.eclipse.uml2.uml.AcceptEventAction) {
            convertEventAction(node = node, emfAction = emfNode as org.eclipse.uml2.uml.Action, emfModel = emfModel)
        }
        if (node.kind.isSimpleAction) {
            convertSimpleAction(node = node, emfAction = emfNode as org.eclipse.uml2.uml.Action, emfModel = emfModel)
        }
        if (node.kind.isVariableAction) convertVariableAction(node = node, emfAction = emfNode as org.eclipse.uml2.uml.Action)
        if (node.kind.isStructuralFeatureAction) {
            convertStructuralFeatureAction(node = node, emfAction = emfNode as org.eclipse.uml2.uml.Action, emfModel = emfModel)
        }
        if (emfNode is org.eclipse.uml2.uml.ExpansionRegion) {
            convertExpansionNodes(
                node = node,
                emfRegion = emfNode,
                emfActivity = emfActivity,
                emfModel = emfModel,
                emfPins = emfPins,
                pinOwners = pinOwners,
            )
        } else if (node.expansionMode != null || node.expansionNodes.isNotEmpty()) {
            warn("Expansion data of activity node '${node.id.take(MAX_WARN_ID)}' was left out: it is no expansion region")
        }
        if (node.pins.isNotEmpty()) {
            if (emfNode is org.eclipse.uml2.uml.OpaqueAction ||
                emfNode is org.eclipse.uml2.uml.CallBehaviorAction ||
                node.kind.isSimpleAction ||
                node.kind.isVariableAction ||
                node.kind.isStructuralFeatureAction ||
                node.kind.isAssociationAction
            ) {
                convertPins(
                    node = node,
                    emfAction = emfNode as org.eclipse.uml2.uml.Action,
                    emfModel = emfModel,
                    emfPins = emfPins,
                    pinOwners = pinOwners,
                    exportOwned = { owned, pin ->
                        exportActivityNode(
                            node = owned,
                            fromPin = pin,
                            emfParent = null,
                            emfActivity = emfActivity,
                            emfModel = emfModel,
                            emfNodes = emfNodes,
                            emfPins = emfPins,
                            pinOwners = pinOwners,
                            pendingCalls = pendingCalls,
                        )
                    },
                )
            } else {
                warn("Pins of activity node '${node.id.take(MAX_WARN_ID)}' were left out: only an action has pins")
            }
        }
        // Wave D6: the association and the end data need the exported pins.
        if (node.kind.isAssociationAction) {
            convertAssociationAction(
                node = node,
                emfAction = emfNode as org.eclipse.uml2.uml.Action,
                emfModel = emfModel,
                emfPins = emfPins,
            )
        }
    }

    /** Wave D4: the variables of [activity] as `Activity.variable` (at most [dev.kuml.uml.UmlActivity.MAX_VARIABLES]). */
    private fun convertVariables(
        activity: dev.kuml.uml.UmlActivity,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfModel: EmfModel,
    ) {
        if (activity.variables.size > dev.kuml.uml.UmlActivity.MAX_VARIABLES) {
            warn(
                "Activity '${activity.id.take(
                    MAX_WARN_ID,
                )}' has more than ${dev.kuml.uml.UmlActivity.MAX_VARIABLES} variables; the rest were left out",
            )
        }
        for (variable in activity.variables.take(dev.kuml.uml.UmlActivity.MAX_VARIABLES)) {
            if (variable.id in emfVariables) {
                warn("Variable '${variable.id.take(MAX_WARN_ID)}' repeats an id and was left out")
                continue
            }
            val typeName = variable.type.orEmpty()
            val type = resolveType(typeName = typeName, emfModel = emfModel)
            val emfVariable = emfActivity.createVariable(variable.name, type)
            noteUnresolvedType(element = emfVariable, typeName = typeName, type = type)
            emfVariable.setIsOrdered(variable.isOrdered)
            emfVariable.setIsUnique(variable.isUnique)
            variable.multiplicity?.let { spec ->
                val mult = parsePinMultiplicity(spec)
                if (mult == null) {
                    warn("Multiplicity of variable '${variable.id.take(MAX_WARN_ID)}' is not valid and was left out")
                } else {
                    applyMultiplicity(elem = emfVariable, mult = mult)
                }
            }
            exportedIds[emfVariable] = variable.id
            emfVariables[variable.id] = emfVariable
        }
    }

    /** Wave D4: the `variable` reference and the flags of a variable action. */
    private fun convertVariableAction(
        node: dev.kuml.uml.UmlActivityNode,
        emfAction: org.eclipse.uml2.uml.Action,
    ) {
        val target = node.variableId?.let { emfVariables[it] }
        if (target == null) {
            warn("Variable action '${node.id.take(MAX_WARN_ID)}' names no exported variable; variable left out")
        } else {
            (emfAction as org.eclipse.uml2.uml.VariableAction).variable = target
        }
        if (emfAction is org.eclipse.uml2.uml.AddVariableValueAction) emfAction.setIsReplaceAll(node.isReplaceAll)
        if (emfAction is org.eclipse.uml2.uml.RemoveVariableValueAction) emfAction.setIsRemoveDuplicates(node.isRemoveDuplicates)
    }

    /**
     * Wave D5: the `structuralFeature` of a structural feature action: the attribute of the same-named class of the
     * model. A feature the model does not contain is left out with a warning; no substitute property is invented.
     */
    private fun convertStructuralFeatureAction(
        node: dev.kuml.uml.UmlActivityNode,
        emfAction: org.eclipse.uml2.uml.Action,
        emfModel: EmfModel,
    ) {
        val max = dev.kuml.uml.UmlActivityNode.MAX_EVENT_TEXT_CHARS
        val className = node.featuringClassifierName?.take(max).orEmpty()
        val featureName = node.structuralFeatureName?.take(max).orEmpty()
        val property =
            emfModel.packagedElements
                .filterIsInstance<org.eclipse.uml2.uml.Class>()
                .firstOrNull { it.name == className }
                ?.ownedAttributes
                ?.firstOrNull { it.name == featureName }
        if (className.isBlank() || featureName.isBlank() || property == null) {
            warn("Structural feature action '${node.id.take(MAX_WARN_ID)}' names no exported feature; structuralFeature left out")
        } else {
            (emfAction as org.eclipse.uml2.uml.StructuralFeatureAction).structuralFeature = property
        }
        if (emfAction is org.eclipse.uml2.uml.AddStructuralFeatureValueAction) emfAction.setIsReplaceAll(node.isReplaceAll)
        if (emfAction is org.eclipse.uml2.uml.RemoveStructuralFeatureValueAction) emfAction.setIsRemoveDuplicates(node.isRemoveDuplicates)
    }

    /** The exported association with this name, or `null` if the model has none or more than one of that name. */
    private fun emfAssociationNamed(
        emfModel: EmfModel,
        name: String,
    ): org.eclipse.uml2.uml.Association? =
        emfModel.packagedElements
            .filterIsInstance<org.eclipse.uml2.uml.Association>()
            .filter { it.name == name }
            .singleOrNull()

    /** The member end of [association] that [endName] denotes: the end of this name, else the single unnamed end typed by a classifier of this name. */
    private fun emfEndNamed(
        association: org.eclipse.uml2.uml.Association,
        endName: String,
    ): Property? {
        val named = association.memberEnds.filter { it.name == endName }
        if (named.isNotEmpty()) return named.singleOrNull()
        return association.memberEnds.filter { it.name.isNullOrBlank() && it.type?.name == endName }.singleOrNull()
    }

    /**
     * Wave D6: the `association` of a clear association action and the `endData` of a link action, after the pins exist. An
     * association or end the model does not contain is left out with a warning; no substitute is invented.
     */
    private fun convertAssociationAction(
        node: dev.kuml.uml.UmlActivityNode,
        emfAction: org.eclipse.uml2.uml.Action,
        emfModel: EmfModel,
        emfPins: Map<String, org.eclipse.uml2.uml.ActivityNode>,
    ) {
        val max = dev.kuml.uml.UmlActivityNode.MAX_EVENT_TEXT_CHARS
        val name = node.associationName?.take(max).orEmpty()
        val association = if (name.isBlank()) null else emfAssociationNamed(emfModel = emfModel, name = name)
        if (emfAction is org.eclipse.uml2.uml.ClearAssociationAction) {
            if (association == null) {
                warn("Clear association action '${node.id.take(MAX_WARN_ID)}' names no exported association; association left out")
            } else {
                emfAction.association = association
            }
            return
        }
        if (emfAction !is org.eclipse.uml2.uml.LinkAction) return
        for (end in node.linkEnds.take(dev.kuml.uml.UmlLinkEndData.MAX_PER_ACTION)) {
            val property = association?.let { emfEndNamed(association = it, endName = end.endName.take(max)) }
            if (property == null) {
                warn("Link action '${node.id.take(MAX_WARN_ID)}' names an association or end that is not exported; link end data left out")
                continue
            }
            val data =
                when (node.kind) {
                    dev.kuml.uml.UmlActivityNodeKind.CREATE_LINK ->
                        emfAction.createEndData(UMLPackage.Literals.LINK_END_CREATION_DATA).also {
                            (it as org.eclipse.uml2.uml.LinkEndCreationData).setIsReplaceAll(end.isReplaceAll)
                            it.insertAt = end.positionPinId?.let { id -> emfPins[id] as? org.eclipse.uml2.uml.InputPin }
                        }
                    dev.kuml.uml.UmlActivityNodeKind.DESTROY_LINK ->
                        emfAction.createEndData(UMLPackage.Literals.LINK_END_DESTRUCTION_DATA).also {
                            (it as org.eclipse.uml2.uml.LinkEndDestructionData).setIsDestroyDuplicates(end.isDestroyDuplicates)
                            it.destroyAt = end.positionPinId?.let { id -> emfPins[id] as? org.eclipse.uml2.uml.InputPin }
                        }
                    else -> emfAction.createEndData()
                }
            data.end = property
            data.value = end.valuePinId?.let { emfPins[it] as? org.eclipse.uml2.uml.InputPin }
        }
    }

    /** Wave D6: creates the pin [name] in the UML role of the association action [emfAction]; `null` if the action has no such role. */
    private fun associationPin(
        emfAction: org.eclipse.uml2.uml.Action,
        name: String,
        type: org.eclipse.uml2.uml.Type?,
        isInput: Boolean,
    ): org.eclipse.uml2.uml.Pin? =
        when {
            emfAction is org.eclipse.uml2.uml.ClearAssociationAction && isInput ->
                emfAction.createObject(
                    name,
                    type,
                    UMLPackage.Literals.INPUT_PIN,
                )
            emfAction is org.eclipse.uml2.uml.LinkAction && isInput -> emfAction.createInputValue(name, type, UMLPackage.Literals.INPUT_PIN)
            emfAction is org.eclipse.uml2.uml.ReadLinkAction && !isInput -> emfAction.createResult(name, type)
            else -> null
        }

    /** Wave D5: creates the pin [name] in the UML role of the structural feature [emfAction]; `null` if the action has no such role. */
    private fun structuralFeaturePin(
        emfAction: org.eclipse.uml2.uml.Action,
        name: String,
        type: org.eclipse.uml2.uml.Type?,
        isInput: Boolean,
    ): org.eclipse.uml2.uml.Pin? {
        if (emfAction !is org.eclipse.uml2.uml.StructuralFeatureAction) return null
        return when {
            isInput && name == "object" -> emfAction.createObject(name, type, UMLPackage.Literals.INPUT_PIN)
            !isInput && name == "result" && emfAction is org.eclipse.uml2.uml.ReadStructuralFeatureAction ->
                emfAction.createResult(
                    name,
                    type,
                )
            !isInput && name == "result" && emfAction is org.eclipse.uml2.uml.ClearStructuralFeatureAction ->
                emfAction.createResult(
                    name,
                    type,
                )
            !isInput && name == "result" && emfAction is org.eclipse.uml2.uml.WriteStructuralFeatureAction ->
                emfAction.createResult(
                    name,
                    type,
                )
            isInput && emfAction is org.eclipse.uml2.uml.WriteStructuralFeatureAction && name == "value" ->
                emfAction.createValue(name, type, UMLPackage.Literals.INPUT_PIN)
            isInput && emfAction is org.eclipse.uml2.uml.AddStructuralFeatureValueAction && name == "insertAt" ->
                emfAction.createInsertAt(name, type, UMLPackage.Literals.INPUT_PIN)
            isInput && emfAction is org.eclipse.uml2.uml.RemoveStructuralFeatureValueAction && name == "removeAt" ->
                emfAction.createRemoveAt(name, type, UMLPackage.Literals.INPUT_PIN)
            else -> null
        }
    }

    /** Wave D4: creates the pin [name] in the UML role of the variable [emfAction]; `null` if the action has no such role. */
    private fun variablePin(
        emfAction: org.eclipse.uml2.uml.Action,
        name: String,
        type: org.eclipse.uml2.uml.Type?,
        isInput: Boolean,
    ): org.eclipse.uml2.uml.Pin? =
        when {
            emfAction is org.eclipse.uml2.uml.ReadVariableAction && !isInput -> emfAction.createResult(name, type)
            emfAction is org.eclipse.uml2.uml.AddVariableValueAction && isInput ->
                if (name == "insertAt") {
                    emfAction.createInsertAt(name, type, UMLPackage.Literals.INPUT_PIN)
                } else {
                    emfAction.createValue(name, type, UMLPackage.Literals.INPUT_PIN)
                }
            emfAction is org.eclipse.uml2.uml.RemoveVariableValueAction && isInput ->
                if (name == "removeAt") {
                    emfAction.createRemoveAt(name, type, UMLPackage.Literals.INPUT_PIN)
                } else {
                    emfAction.createValue(name, type, UMLPackage.Literals.INPUT_PIN)
                }
            else -> null
        }

    /** Wave D3: creates the pin [name] in the UML role of the simple [emfAction]; `null` if the action has no such role. */
    private fun simplePin(
        emfAction: org.eclipse.uml2.uml.Action,
        name: String,
        type: org.eclipse.uml2.uml.Type?,
        isInput: Boolean,
    ): org.eclipse.uml2.uml.Pin? =
        when {
            emfAction is org.eclipse.uml2.uml.CreateObjectAction && !isInput -> emfAction.createResult(name, type)
            emfAction is org.eclipse.uml2.uml.ReadSelfAction && !isInput -> emfAction.createResult(name, type)
            emfAction is org.eclipse.uml2.uml.ValueSpecificationAction && !isInput -> emfAction.createResult(name, type)
            emfAction is org.eclipse.uml2.uml.DestroyObjectAction && isInput ->
                emfAction.createTarget(name, type, UMLPackage.Literals.INPUT_PIN)
            emfAction is org.eclipse.uml2.uml.RaiseExceptionAction && isInput ->
                emfAction.createException(name, type, UMLPackage.Literals.INPUT_PIN)
            emfAction is org.eclipse.uml2.uml.BroadcastSignalAction && isInput ->
                emfAction.createArgument(name, type, UMLPackage.Literals.INPUT_PIN)
            else -> null
        }

    /**
     * Wave D3: the metaclass-specific parts of the six simple actions: the classifier of a create object action (the
     * same-named class of the model, else a stub class), the destroy flags, the literal of a value specification action
     * and the signal of a broadcast signal action. A missing payload is left out with a warning (validation: `KUML-UML-E071`).
     */
    private fun convertSimpleAction(
        node: dev.kuml.uml.UmlActivityNode,
        emfAction: org.eclipse.uml2.uml.Action,
        emfModel: EmfModel,
    ) {
        val max = dev.kuml.uml.UmlActivityNode.MAX_EVENT_TEXT_CHARS
        val id = node.id.take(MAX_WARN_ID)
        when (emfAction) {
            is org.eclipse.uml2.uml.CreateObjectAction -> {
                val name =
                    node.classifierName
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.take(max)
                if (name == null) {
                    warn("Create object action '$id' names no classifier; classifier left out")
                } else {
                    val existing =
                        emfModel.packagedElements.filterIsInstance<org.eclipse.uml2.uml.Classifier>().firstOrNull {
                            it.name ==
                                name
                        }
                    emfAction.classifier =
                        existing ?: (emfModel.createPackagedElement(name, UMLPackage.Literals.CLASS) as org.eclipse.uml2.uml.Classifier)
                }
            }
            is org.eclipse.uml2.uml.DestroyObjectAction -> {
                emfAction.setIsDestroyLinks(node.isDestroyLinks)
                emfAction.setIsDestroyOwnedObjects(node.isDestroyOwnedObjects)
            }
            is org.eclipse.uml2.uml.ValueSpecificationAction -> {
                val text = node.valueText?.takeIf { it.isNotBlank() }?.take(max)
                if (text == null) {
                    warn("Value specification action '$id' has no value; value left out")
                } else {
                    val literal =
                        emfAction.createValue(null, null, UMLPackage.Literals.LITERAL_STRING) as org.eclipse.uml2.uml.LiteralString
                    literal.value = text
                }
            }
            is org.eclipse.uml2.uml.BroadcastSignalAction -> {
                val text =
                    node.signalName
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.take(max)
                if (text == null) {
                    warn("Broadcast signal action '$id' names no signal; signal left out")
                } else {
                    val name = text.substringBefore('(').trim().ifEmpty { text }
                    emfAction.signal =
                        signalsByName.getOrPut(name) {
                            emfModel.createPackagedElement(name, UMLPackage.Literals.SIGNAL) as org.eclipse.uml2.uml.Signal
                        }
                }
            }
            else -> Unit
        }
    }

    /**
     * Wave 79: the signal of a send signal action (plus its required `target` input pin) or the trigger of an accept event
     * action. Signals and signal events are packaged in the model, one per signal name; a time event gets a time
     * expression with the text as a literal string. A missing signal or time expression is left out with a warning.
     */
    private fun convertEventAction(
        node: dev.kuml.uml.UmlActivityNode,
        emfAction: org.eclipse.uml2.uml.Action,
        emfModel: EmfModel,
    ) {
        val max = dev.kuml.uml.UmlActivityNode.MAX_EVENT_TEXT_CHARS
        val time = node.kind == dev.kuml.uml.UmlActivityNodeKind.ACCEPT_TIME_EVENT
        val text = (if (time) node.timeExpression else node.signalName)?.trim()?.takeIf { it.isNotEmpty() }?.take(max)

        // `Foo(x)` names the signal `Foo`, for sending and accepting alike.
        fun signal(text: String): org.eclipse.uml2.uml.Signal {
            val name = text.substringBefore('(').trim().ifEmpty { text }
            return signalsByName.getOrPut(name) {
                emfModel.createPackagedElement(name, UMLPackage.Literals.SIGNAL) as org.eclipse.uml2.uml.Signal
            }
        }
        when (emfAction) {
            is org.eclipse.uml2.uml.SendSignalAction -> {
                if (text == null) {
                    warn("Send signal action '${node.id.take(MAX_WARN_ID)}' names no signal; signal left out")
                } else {
                    emfAction.signal = signal(text)
                }
                emfAction.createTarget("target", null)
            }
            is org.eclipse.uml2.uml.AcceptEventAction -> {
                if (text == null) {
                    warn("Accept event action '${node.id.take(MAX_WARN_ID)}' has no signal or time expression; trigger left out")
                    return
                }
                val event: org.eclipse.uml2.uml.Event =
                    if (time) {
                        val timeEvent =
                            emfModel.createPackagedElement(null, UMLPackage.Literals.TIME_EVENT) as org.eclipse.uml2.uml.TimeEvent
                        timeEvent.setIsRelative(text.startsWith("after ", ignoreCase = true))
                        val expression = timeEvent.createWhen(null, null)
                        val literal =
                            expression.createExpr(null, null, UMLPackage.Literals.LITERAL_STRING) as org.eclipse.uml2.uml.LiteralString
                        literal.value = text
                        timeEvent
                    } else {
                        signalEventsByName.getOrPut(text) {
                            val signalEvent =
                                emfModel.createPackagedElement(text, UMLPackage.Literals.SIGNAL_EVENT) as org.eclipse.uml2.uml.SignalEvent
                            signalEvent.signal = signal(text)
                            signalEvent
                        }
                    }
                emfAction.createTrigger(null).event = event
            }
            else -> Unit
        }
    }

    /**
     * UML-0090: mode and expansion nodes of an expansion region. EMF omits the default mode `iterative` in the file (the
     * import reads it back as iterative). The expansion nodes are owned by the activity and referenced by the region.
     */
    private fun convertExpansionNodes(
        node: dev.kuml.uml.UmlActivityNode,
        emfRegion: org.eclipse.uml2.uml.ExpansionRegion,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfModel: EmfModel,
        emfPins: MutableMap<String, org.eclipse.uml2.uml.ActivityNode>,
        pinOwners: MutableMap<String, String>,
    ) {
        emfRegion.mode =
            when (node.expansionMode) {
                dev.kuml.uml.UmlExpansionKind.PARALLEL -> org.eclipse.uml2.uml.ExpansionKind.PARALLEL_LITERAL
                dev.kuml.uml.UmlExpansionKind.STREAM -> org.eclipse.uml2.uml.ExpansionKind.STREAM_LITERAL
                else -> org.eclipse.uml2.uml.ExpansionKind.ITERATIVE_LITERAL
            }
        val limit = dev.kuml.uml.UmlExpansionNode.MAX_EXPANSION_NODES
        if (node.expansionNodes.size > limit) {
            warn("Expansion region '${node.id.take(MAX_WARN_ID)}' has more than $limit expansion nodes; the rest were left out")
        }
        for (expansion in node.expansionNodes.take(limit)) {
            if (expansion.id in emfPins) {
                warn("Expansion node '${expansion.id.take(MAX_WARN_ID)}' repeats an id and was left out")
                continue
            }
            val emfExpansion =
                emfActivity.createOwnedNode(expansion.name, UMLPackage.Literals.EXPANSION_NODE) as org.eclipse.uml2.uml.ExpansionNode
            if (expansion.direction == dev.kuml.uml.UmlPinDirection.IN) {
                emfExpansion.regionAsInput = emfRegion
            } else {
                emfExpansion.regionAsOutput = emfRegion
            }
            val typeName = expansion.type.orEmpty()
            val type = resolveType(typeName = typeName, emfModel = emfModel)
            if (type != null) emfExpansion.type = type
            noteUnresolvedType(element = emfExpansion, typeName = typeName, type = type)
            exportedIds[emfExpansion] = expansion.id
            emfPins[expansion.id] = emfExpansion
            pinOwners[expansion.id] = node.id
        }
    }

    private fun convertPins(
        node: dev.kuml.uml.UmlActivityNode,
        emfAction: org.eclipse.uml2.uml.Action,
        emfModel: EmfModel,
        emfPins: MutableMap<String, org.eclipse.uml2.uml.ActivityNode>,
        pinOwners: MutableMap<String, String>,
        exportOwned: (dev.kuml.uml.UmlActivityNode, org.eclipse.uml2.uml.ActionInputPin) -> Unit,
    ) {
        if (node.pins.size > dev.kuml.uml.UmlPin.MAX_PER_ACTION) {
            warn("Action '${node.id.take(MAX_WARN_ID)}' has more than ${dev.kuml.uml.UmlPin.MAX_PER_ACTION} pins; the rest were left out")
        }
        for (pin in node.pins.take(dev.kuml.uml.UmlPin.MAX_PER_ACTION)) {
            if (pin.id in emfPins) {
                warn("Pin '${pin.id.take(MAX_WARN_ID)}' repeats an id and was left out")
                continue
            }
            val typeName = pin.type.orEmpty()
            val type = resolveType(typeName = typeName, emfModel = emfModel)
            val isInput = pin.direction == dev.kuml.uml.UmlPinDirection.IN
            // Wave D8: a value pin or action input pin keeps its metaclass in an opaque or call behavior action.
            val ownedAction = if (isInput && pin.valueText == null) pin.fromActionId?.let { nodesInActivity[it] } else null
            val pinClass =
                when {
                    !isInput -> UMLPackage.Literals.INPUT_PIN
                    pin.valueText != null && pin.fromActionId == null -> UMLPackage.Literals.VALUE_PIN
                    ownedAction != null && embedDepth < dev.kuml.uml.UmlPin.MAX_FROM_ACTION_DEPTH && ownedAction.id !in emfNodesSeen ->
                        UMLPackage.Literals.ACTION_INPUT_PIN
                    else -> UMLPackage.Literals.INPUT_PIN
                }
            if (isInput && pinClass == UMLPackage.Literals.INPUT_PIN && (pin.valueText != null || pin.fromActionId != null)) {
                warn("Value or action of pin '${pin.id.take(MAX_WARN_ID)}' could not be exported; written as a plain input pin")
            } else if (isInput &&
                pinClass != UMLPackage.Literals.INPUT_PIN &&
                emfAction !is org.eclipse.uml2.uml.CallBehaviorAction &&
                emfAction !is org.eclipse.uml2.uml.OpaqueAction
            ) {
                warn("Value or action of pin '${pin.id.take(MAX_WARN_ID)}' is only exported for opaque and call behavior actions")
            }
            // UML-0089: a call behavior action holds its pins in argument/result, an opaque action in inputValue/outputValue.
            val emfPin: org.eclipse.uml2.uml.Pin =
                if (emfAction is org.eclipse.uml2.uml.CallBehaviorAction) {
                    if (isInput) {
                        emfAction.createArgument(
                            pin.name,
                            type,
                            pinClass,
                        )
                    } else {
                        emfAction.createResult(pin.name, type)
                    }
                } else if (emfAction is org.eclipse.uml2.uml.OpaqueAction) {
                    if (isInput) {
                        emfAction.createInputValue(pin.name, type, pinClass)
                    } else {
                        emfAction.createOutputValue(pin.name, type)
                    }
                } else if (node.kind.isSimpleAction) {
                    // Wave D3: the pin goes into the role of its action (result, target, exception, argument).
                    simplePin(emfAction = emfAction, name = pin.name, type = type, isInput = isInput) ?: continue
                } else if (node.kind.isVariableAction) {
                    // Wave D4: the pin goes into the role named like the pin (result, value, insertAt, removeAt).
                    variablePin(emfAction = emfAction, name = pin.name, type = type, isInput = isInput) ?: continue
                } else if (node.kind.isStructuralFeatureAction) {
                    // Wave D5: the pin goes into the role named like the pin (object, value, insertAt, removeAt, result).
                    structuralFeaturePin(emfAction = emfAction, name = pin.name, type = type, isInput = isInput) ?: continue
                } else if (node.kind.isAssociationAction) {
                    // Wave D6: the pin goes into the role of its action (inputValue, result, object).
                    associationPin(emfAction = emfAction, name = pin.name, type = type, isInput = isInput) ?: continue
                } else {
                    continue
                }
            noteUnresolvedType(element = emfPin, typeName = typeName, type = type)
            exportedIds[emfPin] = pin.id
            emfPins[pin.id] = emfPin
            pinOwners[pin.id] = node.id
            pin.multiplicity?.let { spec ->
                val mult = parsePinMultiplicity(spec)
                if (mult == null) {
                    warn("Multiplicity of pin '${pin.id.take(MAX_WARN_ID)}' is not valid and was left out")
                } else {
                    applyMultiplicity(elem = emfPin, mult = mult)
                }
            }
            val flags =
                listOfNotNull(
                    pin.effect?.let { "effect=${it.name}" },
                    if (pin.isStream) "stream" else null,
                    if (pin.isException) "exception" else null,
                )
            if (flags.isNotEmpty()) emfPin.createOwnedComment().body = "$PIN_FLAGS_COMMENT_PREFIX${flags.joinToString(";")}"
            if (emfPin is org.eclipse.uml2.uml.ValuePin) {
                val text = pin.valueText.orEmpty().take(dev.kuml.uml.UmlActivityNode.MAX_EVENT_TEXT_CHARS)
                (emfPin.createValue("", null, UMLPackage.Literals.OPAQUE_EXPRESSION) as org.eclipse.uml2.uml.OpaqueExpression)
                    .bodies
                    .add(text)
            }
            if (emfPin is org.eclipse.uml2.uml.ActionInputPin && ownedAction != null) {
                emfNodesSeen += ownedAction.id
                embedDepth++
                try {
                    exportOwned(ownedAction, emfPin)
                } finally {
                    embedDepth--
                }
            }
        }
    }

    /** The IDs of the actions that were already created inside an action input pin (bounds cycles and shared actions, wave D8). */
    private val emfNodesSeen = HashSet<String>()

    private fun convertActivityEdges(
        edges: List<dev.kuml.uml.UmlActivityEdge>,
        emfActivity: org.eclipse.uml2.uml.Activity,
        emfNodes: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        emfPins: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        pinOwners: Map<String, String>,
        emfEdges: MutableMap<String, org.eclipse.uml2.uml.ActivityEdge>,
    ) {
        if (edges.size > dev.kuml.uml.UmlActivity.MAX_EDGES) {
            warn(
                "${edges.size - dev.kuml.uml.UmlActivity.MAX_EDGES} activity edge(s) beyond the limit of ${dev.kuml.uml.UmlActivity.MAX_EDGES} were left out",
            )
        }
        for (edge in edges.take(dev.kuml.uml.UmlActivity.MAX_EDGES)) {
            val source =
                resolveEdgeEnd(
                    nodeId = edge.sourceId,
                    pinId = edge.sourcePinId,
                    emfNodes = emfNodes,
                    emfPins = emfPins,
                    pinOwners = pinOwners,
                )
            val target =
                resolveEdgeEnd(
                    nodeId = edge.targetId,
                    pinId = edge.targetPinId,
                    emfNodes = emfNodes,
                    emfPins = emfPins,
                    pinOwners = pinOwners,
                )
            if (source == null || target == null) {
                warn(
                    "Activity edge '${edge.id.take(
                        MAX_WARN_ID,
                    )}' was left out: its ${if (source == null) "source" else "target"} is not exported",
                )
                continue
            }
            val literal = if (edge.isObjectFlow) UMLPackage.Literals.OBJECT_FLOW else UMLPackage.Literals.CONTROL_FLOW
            // UML-0090: an edge whose two ends sit in the same structured node is owned by it; any other edge by the activity.
            val sourceOwner = emfNodes[edge.sourceId]?.eContainer()
            val owningStructure =
                (sourceOwner as? org.eclipse.uml2.uml.StructuredActivityNode)
                    ?.takeIf { it === emfNodes[edge.targetId]?.eContainer() }
            val emfEdge = owningStructure?.createEdge(null, literal) ?: emfActivity.createEdge(null, literal)
            emfEdge.source = source
            emfEdge.target = target
            edge.guard?.takeIf { it.isNotBlank() }?.let { guard ->
                val expression =
                    emfEdge.createGuard(null, null, UMLPackage.Literals.OPAQUE_EXPRESSION) as org.eclipse.uml2.uml.OpaqueExpression
                expression.bodies.add(guard)
            }
            edge.weight?.let { weight ->
                if (dev.kuml.uml.UmlActivityEdge
                        .isValidWeight(weight)
                ) {
                    if (weight == dev.kuml.uml.UmlActivityEdge.WEIGHT_ALL) {
                        val v = emfEdge.createWeight(null, null, UMLPackage.Literals.LITERAL_UNLIMITED_NATURAL)
                        (v as org.eclipse.uml2.uml.LiteralUnlimitedNatural).value = -1
                    } else {
                        val v = emfEdge.createWeight(null, null, UMLPackage.Literals.LITERAL_INTEGER)
                        (v as org.eclipse.uml2.uml.LiteralInteger).value = weight.toInt()
                    }
                } else {
                    warn("Activity edge '${edge.id.take(MAX_WARN_ID)}' has an invalid weight; weight left out")
                }
            }
            exportedIds[emfEdge] = edge.id
            emfEdges.putIfAbsent(edge.id, emfEdge)
        }
    }

    /** The EMF node or pin an edge end names; a pin must belong to the named node. */
    private fun resolveEdgeEnd(
        nodeId: String,
        pinId: String?,
        emfNodes: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        emfPins: Map<String, org.eclipse.uml2.uml.ActivityNode>,
        pinOwners: Map<String, String>,
    ): org.eclipse.uml2.uml.ActivityNode? {
        if (pinId == null) return emfNodes[nodeId]
        if (pinOwners[pinId] != nodeId) return null
        return emfPins[pinId]
    }

    /** `null` for text that is not a multiplicity; same grammar as the DSL (`1`, `0..1`, `*`, `0..*`, `m..n`, symbols). */
    private fun parsePinMultiplicity(spec: String): Multiplicity? {
        val s = spec.trim()
        if (s == "*") return Multiplicity(lower = 0, upper = null, starShorthand = true)
        val parts = s.split("..")
        if (parts.size > 2 || parts.any { it.isBlank() }) return null
        val low = parts[0].trim()
        val lowInt = low.toIntOrNull()
        if (lowInt == null && !isValidMultiplicitySymbol(low)) return null
        if (parts.size == 1) {
            return if (lowInt != null) Multiplicity(lower = lowInt, upper = lowInt) else Multiplicity(lowerSymbol = low, upperSymbol = low)
        }
        val up = parts[1].trim()
        val upInt = up.toIntOrNull()
        if (up != "*" && upInt == null && !isValidMultiplicitySymbol(up)) return null
        if (lowInt != null && lowInt < 0 || upInt != null && upInt < 0) return null
        return Multiplicity(
            lower = lowInt ?: 0,
            upper = if (up == "*") null else upInt,
            lowerSymbol = if (lowInt == null) low else null,
            upperSymbol = if (up != "*" && upInt == null) up else null,
        )
    }

    /** UML-0050: each parameter set becomes a `uml:ParameterSet` that refers to the exported parameters. */
    private fun convertParameterSets(
        op: UmlOperation,
        emfOp: Operation,
        emfParameters: Map<String, org.eclipse.uml2.uml.Parameter>,
    ) {
        op.parameterSets.forEach { set ->
            val emfSet = emfOp.createOwnedParameterSet(set.name)
            applyVisibility(elem = emfSet, vis = set.visibility)
            set.parameterIds.forEach { parameterId ->
                emfParameters[parameterId]?.let { emfSet.parameters.add(it) }
                    ?: warn(
                        "Parameter set '${set.id.take(MAX_WARN_ID)}' names '${parameterId.take(MAX_WARN_ID)}', " +
                            "which is no parameter of the operation; it was left out",
                    )
            }
            set.conditions.forEach { text ->
                val condition = emfSet.createCondition(null)
                val body =
                    org.eclipse.uml2.uml.UMLFactory.eINSTANCE
                        .createOpaqueExpression()
                body.bodies.add(text)
                condition.specification = body
            }
        }
    }

    // ── Relationship converters ────────────────────────────────────────────────

    private fun convertAssociation(
        assoc: UmlAssociation,
        emfModel: EmfModel,
        index: Map<String, NamedElement>,
    ): org.eclipse.uml2.uml.Association? {
        val ends = assoc.ends
        if (ends.size < 2) return null
        if (ends.size > 2) return convertNaryAssociation(assoc = assoc, emfModel = emfModel, index = index)
        val end0 = ends[0]
        val end1 = ends[1]

        val type0 = index[end0.typeId] as? Type ?: return null
        val type1 = index[end1.typeId] as? Type ?: return null

        val emfAggregation = convertAggregation(assoc.aggregation)

        // Use createOwnedAssociation on the package (Model extends Package)
        val emfAssoc =
            emfModel.createOwnedType(
                assoc.name?.takeIf { it.isNotBlank() },
                org.eclipse.uml2.uml.UMLPackage.eINSTANCE.association,
            ) as org.eclipse.uml2.uml.Association
        // The kUML id travels as xmi:id, not as the name (a name like `a::b` broke the memberEnd references).
        exportedIds[emfAssoc] = assoc.id

        // Create ends one after the other (0, then 1) so that memberEnds keeps the kUML end order.
        val emfEnd0 = createEnd(association = emfAssoc, end = end0, type = type0, opposite = type1)
        emfEnd0.aggregation = if (assoc.aggregation != AggregationKind.NONE) emfAggregation else EmfAggregationKind.NONE_LITERAL
        applyMultiplicity(elem = emfEnd0, mult = end0.multiplicity)
        addQualifiers(property = emfEnd0, end = end0, emfModel = emfModel, index = index)

        val emfEnd1 = createEnd(association = emfAssoc, end = end1, type = type1, opposite = type0)
        emfEnd1.aggregation = EmfAggregationKind.NONE_LITERAL
        applyMultiplicity(elem = emfEnd1, mult = end1.multiplicity)
        addQualifiers(property = emfEnd1, end = end1, emfModel = emfModel, index = index)
        return emfAssoc
    }

    /** UML-0051: the qualifiers of [end] become `ownedQualifier` of its property, in list order. */
    private fun addQualifiers(
        property: Property,
        end: UmlAssociationEnd,
        emfModel: EmfModel,
        index: Map<String, NamedElement>,
    ) {
        for (qualifier in end.qualifiers) {
            val type =
                if (qualifier.type.isUntyped) {
                    null
                } else {
                    (qualifier.type.referencedId?.let { index[it] } as? Type)
                        ?: resolveType(typeName = qualifier.type.name, emfModel = emfModel, referencedId = qualifier.type.referencedId)
                }
            val emfQualifier = property.createQualifier(qualifier.name, type)
            exportedIds[emfQualifier] = qualifier.id
        }
    }

    /**
     * UML-0053: an association of three or more ends. Every end is owned by the association (ownership by a
     * classifier is only defined for the binary case), the ends keep their order in `memberEnd`.
     */
    private fun convertNaryAssociation(
        assoc: UmlAssociation,
        emfModel: EmfModel,
        index: Map<String, NamedElement>,
    ): org.eclipse.uml2.uml.Association? {
        val types = assoc.ends.map { index[it.typeId] as? Type ?: return null }
        val emfAssoc =
            emfModel.createOwnedType(
                assoc.name?.takeIf { it.isNotBlank() },
                org.eclipse.uml2.uml.UMLPackage.eINSTANCE.association,
            ) as org.eclipse.uml2.uml.Association
        exportedIds[emfAssoc] = assoc.id
        assoc.ends.forEachIndexed { position, end ->
            val emfEnd =
                createEnd(
                    association = emfAssoc,
                    end = end.copy(ownedByClassifier = false),
                    type = types[position],
                    opposite = types[position],
                )
            emfEnd.aggregation = EmfAggregationKind.NONE_LITERAL
            applyMultiplicity(elem = emfEnd, mult = end.multiplicity)
        }
        return emfAssoc
    }

    /**
     * Creates the member end typed [type]. With [UmlAssociationEnd.ownedByClassifier] the property is an
     * attribute of the [opposite] classifier (in UML such an end is always navigable, so `navigable = false`
     * cannot be expressed); otherwise it is owned by the association. Classes, interfaces and data types
     * (including enumerations) can own attributes; any other opposite type keeps the end on the association.
     */
    private fun createEnd(
        association: org.eclipse.uml2.uml.Association,
        end: UmlAssociationEnd,
        type: Type,
        opposite: Type,
    ): Property {
        val name = end.role ?: ""
        if (end.ownedByClassifier) {
            // A class may also list this property as an attribute (e.g. imported with a private visibility):
            // turn that attribute into the end instead of creating a second property of the same name.
            val declared =
                (opposite as? org.eclipse.uml2.uml.Classifier)
                    ?.attributes
                    ?.firstOrNull { it.association == null && it.name == name && it.type?.name == type.name }
            if (declared != null) {
                declared.type = type
                declared.association = association
                return declared
            }
            val attribute =
                when (opposite) {
                    is EmfClass -> opposite.createOwnedAttribute(name, type)
                    is EmfInterface -> opposite.createOwnedAttribute(name, type)
                    is org.eclipse.uml2.uml.DataType -> opposite.createOwnedAttribute(name, type)
                    else -> null
                }
            if (attribute != null) {
                attribute.association = association
                return attribute
            }
        }
        return if (end.navigable) {
            association.createNavigableOwnedEnd(name, type)
        } else {
            association.createOwnedEnd(name, type)
        }
    }

    /** UML-0060: the generalization carries its kUML id as `xmi:id`, so a generalization set can name it. */
    private fun convertGeneralization(
        gen: UmlGeneralization,
        index: Map<String, NamedElement>,
    ): Generalization? {
        val specific = index[gen.specificId] as? Classifier ?: return null
        val general = index[gen.generalId] as? Classifier ?: return null
        return specific.createGeneralization(general).also {
            it.setIsSubstitutable(gen.isSubstitutable)
            exportedIds[it] = gen.id
        }
    }

    /**
     * UML-0041: `RedefinableTemplateSignature.extendedSignature` follows the generalization. A specializing classifier
     * gets a (possibly empty) signature where a parent has one, so the chain is complete; inherited parameters are not
     * written again, because UML derives them. A generalization cycle writes no `extendedSignature`.
     */
    private fun convertExtendedSignatures(
        elements: List<KumlElement>,
        index: Map<String, NamedElement>,
    ) {
        val generalizations = elements.filterIsInstance<UmlGeneralization>()
        if (generalizations.isEmpty()) return
        val inheritance = UmlTemplateInheritance(elements)
        val usable =
            generalizations.filter { gen ->
                val specific = index[gen.specificId] as? Classifier
                val general = index[gen.generalId] as? Classifier
                specific != null && general != null && !inheritance.of(gen.specificId).cyclic
            }
        generalizations.filter { gen -> gen !in usable && inheritance.of(gen.specificId).cyclic }.forEach {
            warn("Generalization '${it.id}' lies on or below a generalization cycle; no extended template signature was written")
        }
        // A parent's signature may itself be created in this loop, so repeat until nothing changes (bounded).
        var changed = true
        var rounds = 0
        while (changed && rounds++ <= usable.size) {
            changed = false
            for (gen in usable) {
                val specific = index.getValue(gen.specificId) as Classifier
                val general = index.getValue(gen.generalId) as Classifier
                if (general.ownedTemplateSignature != null && specific.ownedTemplateSignature == null) {
                    specific.createOwnedTemplateSignature(UMLPackage.Literals.REDEFINABLE_TEMPLATE_SIGNATURE)
                    changed = true
                }
            }
        }
        for (gen in usable) {
            val specific =
                (index.getValue(gen.specificId) as Classifier).ownedTemplateSignature as? RedefinableTemplateSignature ?: continue
            val general = (index.getValue(gen.generalId) as Classifier).ownedTemplateSignature as? RedefinableTemplateSignature ?: continue
            if (general !in specific.extendedSignatures) specific.extendedSignatures.add(general)
        }
    }

    /** UML-0060: a set keeps covering, disjointness, power type and the members it can resolve. */
    private fun convertGeneralizationSets(
        sets: List<UmlGeneralizationSet>,
        emfModel: EmfModel,
        generalizations: Map<String, Generalization>,
        index: Map<String, NamedElement>,
    ) {
        sets.forEach { set ->
            val emfSet =
                emfModel.createPackagedElement(set.name.takeIf { it.isNotBlank() }, UMLPackage.Literals.GENERALIZATION_SET)
                    as org.eclipse.uml2.uml.GeneralizationSet
            exportedIds[emfSet] = set.id
            emfSet.setIsCovering(set.isCovering)
            emfSet.setIsDisjoint(set.isDisjoint)
            set.powertypeId?.let { id ->
                val powertype = index[id] as? Classifier
                if (powertype !=
                    null
                ) {
                    emfSet.powertype = powertype
                } else {
                    warn("Generalization set '${set.id}': power type '$id' is not an exported classifier")
                }
            }
            set.generalizationIds.forEach { id ->
                val member = generalizations[id]
                if (member !=
                    null
                ) {
                    emfSet.generalizations.add(member)
                } else {
                    warn("Generalization set '${set.id}': member '$id' is not an exported generalization")
                }
            }
        }
    }

    /** UML-0063: a connector joins two parts of one class; one whose ends are no parts, or parts of different classes, is left out. */
    private fun convertConnectors(connectors: List<UmlConnector>) {
        connectors.forEach { connector ->
            val end1 = partProperties[connector.end1Id]
            val end2 = partProperties[connector.end2Id]
            val owner1 = partOwners[connector.end1Id]
            val owner2 = partOwners[connector.end2Id]
            if (end1 == null || end2 == null || owner1 == null || owner1 !== owner2) {
                warn("Connector '${connector.id}' was left out: its ends are not parts of one class")
                return@forEach
            }
            val emfConnector = owner1.createOwnedConnector(connector.name?.takeIf { it.isNotBlank() })
            exportedIds[emfConnector] = connector.id
            emfConnector.createEnd().role = end1
            emfConnector.createEnd().role = end2
        }
    }

    private fun convertInterfaceRealization(
        real: UmlInterfaceRealization,
        index: Map<String, NamedElement>,
    ) {
        val implementing = index[real.implementingId] as? org.eclipse.uml2.uml.BehavioredClassifier ?: return
        val iface = index[real.interfaceId] as? EmfInterface ?: return
        implementing.createInterfaceRealization(null, iface)
    }

    /** UML-0046: a general `uml:Realization`, owned by the model; skipped unless both ends are exported elements. */
    private fun convertRealization(
        real: dev.kuml.uml.UmlRealization,
        emfModel: EmfModel,
        index: Map<String, NamedElement>,
    ) {
        val client = index[real.clientId]
        val supplier = index[real.supplierId]
        if (client == null || supplier == null) {
            warn("Realization '${real.id}' was left out: client or supplier is not an exported element")
            return
        }
        val emfReal = emfModel.createPackagedElement(null, UMLPackage.Literals.REALIZATION) as org.eclipse.uml2.uml.Realization
        exportedIds[emfReal] = real.id
        emfReal.clients.add(client)
        emfReal.suppliers.add(supplier)
    }

    /** UML-0017: owned by the substituting classifier; skipped unless both ends are exported classifiers. */
    private fun convertSubstitution(
        substitution: UmlSubstitution,
        index: Map<String, NamedElement>,
    ) {
        val client = index[substitution.clientId] as? Classifier ?: return
        val supplier = index[substitution.supplierId] as? Classifier ?: return
        client.createSubstitution(null, supplier)
    }

    private fun convertDependency(
        dep: UmlDependency,
        emfModel: EmfModel,
        index: Map<String, NamedElement>,
    ) {
        val client = index[dep.clientId] ?: return
        val supplier = index[dep.supplierId] ?: return
        val emfDep = factory.createDependency()
        emfDep.name = dep.name ?: ""
        emfDep.clients.add(client)
        emfDep.suppliers.add(supplier)
        emfModel.packagedElements.add(emfDep)
    }

    // ── Object diagrams (UML-0064) ─────────────────────────────────────────────

    /**
     * An object diagram holds no classifiers, only instances that name one (`classifierIds`, `classifierNames`). One class
     * is created per distinct classifier; an exported class of that id is reused. Returns the classes of each instance id,
     * in header order (empty for an instance without classifier, UML-0054).
     */
    private fun createInstanceClassifiers(
        instances: List<UmlInstanceSpecification>,
        emfModel: EmfModel,
        index: MutableMap<String, NamedElement>,
    ): Map<String, List<EmfClass>> {
        val result = HashMap<String, List<EmfClass>>()
        instances.forEach { instance ->
            val count = maxOf(instance.classifierIds.size, instance.classifierNames.size)
            result[instance.id] =
                (0 until count).mapNotNull { position ->
                    val classifierId = instance.classifierIds.getOrElse(position) { "" }
                    val classifierName = instance.classifierNames.getOrElse(position) { "" }
                    val key = classifierId.ifBlank { classifierName }
                    if (key.isBlank()) return@mapNotNull null
                    (index[key] as? EmfClass) ?: emfModel.createOwnedClass(classifierName.ifBlank { key }, false).also {
                        exportedIds[it] = key
                        index[key] = it
                        register(it)
                    }
                }
        }
        return result
    }

    /**
     * Attributes come from the slots, merged over all instances of a classifier. Runs after the classes are filled
     * (phase 2), so a slot reuses the attribute of an exported class instead of duplicating it.
     */
    private fun addSlotAttributes(
        instances: List<UmlInstanceSpecification>,
        instanceClassifiers: Map<String, List<EmfClass>>,
        emfModel: EmfModel,
    ) {
        instances.forEach { instance ->
            val emfClass = instanceClassifiers.getValue(instance.id).firstOrNull() ?: return@forEach
            instance.slots.forEach { slot -> slotProperty(emfClass = emfClass, slot = slot, emfModel = emfModel) }
        }
    }

    private fun slotProperty(
        emfClass: EmfClass,
        slot: dev.kuml.uml.UmlSlot,
        emfModel: EmfModel,
    ): Property {
        emfClass.ownedAttributes.firstOrNull { it.name == slot.featureName }?.let { return it }
        val featureType = slot.featureType.orEmpty()
        val type = resolveType(typeName = featureType, emfModel = emfModel)
        val property = emfClass.createOwnedAttribute(slot.featureName, type)
        noteUnresolvedType(element = property, typeName = featureType, type = type)
        if (slot.definingFeatureId.isNotBlank()) exportedIds[property] = slot.definingFeatureId
        return property
    }

    /** The instances of [roots] and everything nested in them, parents first; the parent of each is recorded. */
    private fun flattenInstances(roots: List<UmlInstanceSpecification>): List<UmlInstanceSpecification> {
        parentOfInstance.clear()
        val out = mutableListOf<UmlInstanceSpecification>()
        val pending = ArrayDeque<UmlInstanceSpecification>()
        roots.asReversed().forEach { pending.addFirst(it) }
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            out += next
            next.deployedInstances.asReversed().forEach {
                parentOfInstance[it.id] = next.id
                pending.addFirst(it)
            }
        }
        return out
    }

    private fun convertInstances(
        instances: List<UmlInstanceSpecification>,
        links: List<UmlLink>,
        instanceClassifiers: Map<String, List<EmfClass>>,
        emfModel: EmfModel,
        associations: Map<String, org.eclipse.uml2.uml.Association>,
    ) {
        if (instances.isEmpty() && links.isEmpty()) return
        val emfInstances = LinkedHashMap<String, InstanceSpecification>()
        instances.forEach { instance ->
            val emfInstance =
                emfModel.createPackagedElement(instance.name.takeIf { it.isNotBlank() }, UMLPackage.Literals.INSTANCE_SPECIFICATION)
                    as InstanceSpecification
            exportedIds[emfInstance] = instance.id
            emfInstance.classifiers.addAll(instanceClassifiers.getValue(instance.id))
            emfInstances[instance.id] = emfInstance
            // UML-0055: kind and parent of a node or artifact instance, kept as comments for the import.
            instance.deploymentKind?.let { emfInstance.createOwnedComment().body = "$DEPLOYMENT_KIND_COMMENT_PREFIX${it.name}" }
            parentOfInstance[instance.id]?.let { emfInstance.createOwnedComment().body = "$DEPLOYED_ON_COMMENT_PREFIX$it" }
        }
        instanceIndex.putAll(emfInstances)
        // Values come last: they may point to an instance defined later.
        instances.forEach { instance ->
            val emfInstance = emfInstances.getValue(instance.id)
            val emfClasses = instanceClassifiers.getValue(instance.id)
            instance.slots.forEach { slot ->
                val values =
                    slot.values.mapNotNull { valueSpecification(value = it, type = slot.featureType, instances = emfInstances) }
                if (values.isEmpty()) return@forEach
                val emfSlot = emfInstance.createSlot()
                emfSlot.definingFeature =
                    emfClasses.firstNotNullOfOrNull { cls -> cls.ownedAttributes.firstOrNull { it.name == slot.featureName } }
                emfSlot.values.addAll(values)
            }
            instance.specification?.let { spec ->
                valueSpecification(value = spec, type = null, instances = emfInstances)?.let { emfInstance.specification = it }
            }
        }
        val linkAssociations = HashMap<String, org.eclipse.uml2.uml.Association>()
        links.forEachIndexed { number, link ->
            val source = emfInstances[link.sourceInstanceId]
            val target = emfInstances[link.targetInstanceId]
            val sourceClass = instanceClassifiers[link.sourceInstanceId]?.firstOrNull()
            val targetClass = instanceClassifiers[link.targetInstanceId]?.firstOrNull()
            if (source == null || target == null || sourceClass == null || targetClass == null) {
                warn("Link '${link.id}' was left out: an end is not an instance of this diagram")
                return@forEachIndexed
            }
            val (sourceEnd, targetEnd, association) =
                linkEnds(
                    link = link,
                    sourceClass = sourceClass,
                    targetClass = targetClass,
                    emfModel = emfModel,
                    declared = associations[link.associationId],
                    cache = linkAssociations,
                    number = number,
                )
            val emfLink = emfModel.createPackagedElement(null, UMLPackage.Literals.INSTANCE_SPECIFICATION) as InstanceSpecification
            exportedIds[emfLink] = link.id
            emfLink.classifiers.add(association)
            listOf(sourceEnd to source, targetEnd to target).forEach { (end, instance) ->
                val emfSlot = emfLink.createSlot()
                emfSlot.definingFeature = end
                emfSlot.values.add(factory.createInstanceValue().also { it.instance = instance })
            }
        }
    }

    private fun linkEnds(
        link: UmlLink,
        sourceClass: EmfClass,
        targetClass: EmfClass,
        emfModel: EmfModel,
        declared: org.eclipse.uml2.uml.Association?,
        cache: MutableMap<String, org.eclipse.uml2.uml.Association>,
        number: Int,
    ): Triple<Property, Property, org.eclipse.uml2.uml.Association> {
        if (declared != null && declared.memberEnds.size >= 2) {
            val ends = declared.memberEnds
            val sourceEnd = ends.firstOrNull { it.type === sourceClass } ?: ends[0]
            val targetEnd = ends.firstOrNull { it !== sourceEnd && it.type === targetClass } ?: ends.first { it !== sourceEnd }
            return Triple(sourceEnd, targetEnd, declared)
        }
        // No association to reuse: one is implied per distinct pair of classes, roles and navigability.
        val key = listOf(sourceClass.name, targetClass.name, link.sourceRoleName, link.targetRoleName, link.navigable).joinToString("|")
        val association =
            cache.getOrPut(key) {
                (emfModel.createOwnedType(null, UMLPackage.eINSTANCE.association) as org.eclipse.uml2.uml.Association).also {
                    exportedIds[it] = "$LINK_ASSOCIATION_PREFIX$number"
                    it.createOwnedEnd(link.sourceRoleName.orEmpty(), sourceClass)
                    if (link.navigable) {
                        it.createNavigableOwnedEnd(link.targetRoleName.orEmpty(), targetClass)
                    } else {
                        it.createOwnedEnd(link.targetRoleName.orEmpty(), targetClass)
                    }
                }
            }
        return Triple(association.memberEnds[0], association.memberEnds[1], association)
    }

    /**
     * A literal is typed by the slot's attribute type: integer types give a LiteralInteger, Boolean a LiteralBoolean (only
     * if the text is exactly the canonical form), everything else a LiteralString that keeps the text verbatim.
     */
    private fun valueSpecification(
        value: UmlInstanceValue,
        type: String?,
        instances: Map<String, InstanceSpecification>,
    ): org.eclipse.uml2.uml.ValueSpecification? =
        when (value) {
            is UmlInstanceValue.Literal -> {
                val integer = value.text.toIntOrNull()?.takeIf { it.toString() == value.text }
                when {
                    type in INTEGER_TYPES && integer != null -> factory.createLiteralInteger().also { it.value = integer }
                    type in BOOLEAN_TYPES && (value.text == "true" || value.text == "false") ->
                        factory.createLiteralBoolean().also { it.setValue(value.text == "true") }
                    else -> factory.createLiteralString().also { it.value = value.text }
                }
            }
            is UmlInstanceValue.Null -> factory.createLiteralNull()
            is UmlInstanceValue.InstanceRef -> {
                val referenced = instances[value.instanceId]
                if (referenced == null) {
                    warn("A slot refers to the unknown instance '${value.instanceId}' and was left out")
                    null
                } else {
                    factory.createInstanceValue().also { it.instance = referenced }
                }
            }
        }

    // ── Helpers ────────────────────────────────────────────────────────────────

    /**
     * The type a type name stands for: a template parameter of the class being filled, an exported classifier, or one
     * of the built-in primitive names. `null` for anything else (UML-0062): no stub primitive type is invented.
     */
    private fun resolveType(
        typeName: String,
        emfModel: EmfModel,
        referencedId: String? = null,
    ): Type? {
        // F1: the referenced id is exact; names are ambiguous as soon as two packages hold a classifier of the same name.
        referencedId?.let { id -> (classifierById[id] as? Type)?.let { return it } }
        if (typeName.isBlank()) return null
        templateTypes[typeName]?.let { return it }
        nameIndex[typeName]?.let { found ->
            if (typeName in ambiguousNames) {
                warn(
                    "Type name '${typeName.take(
                        MAX_WARN_ID,
                    )}' is ambiguous; the first classifier of that name was used (give the type reference an id)",
                )
            }
            return found
        }
        return if (typeName in BUILT_IN_PRIMITIVES) resolveOrCreatePrimitiveType(typeName = typeName, emfModel = emfModel) else null
    }

    /** A type name that resolves to nothing stays in the file as a comment, so the import can give it back. */
    private fun noteUnresolvedType(
        element: Element,
        typeName: String,
        type: Type?,
    ) {
        if (type != null || typeName.isBlank()) return
        element.createOwnedComment().body = "$TYPE_COMMENT_PREFIX$typeName"
    }

    private fun resolveOrCreatePrimitiveType(
        typeName: String,
        emfModel: EmfModel,
    ): org.eclipse.uml2.uml.PrimitiveType {
        // Reuse an existing PrimitiveType with the same name if already created
        val existing =
            emfModel.ownedTypes
                .filterIsInstance<org.eclipse.uml2.uml.PrimitiveType>()
                .firstOrNull { it.name == typeName }
        return existing ?: emfModel.createOwnedPrimitiveType(typeName)
    }

    private fun applyMultiplicity(
        elem: org.eclipse.uml2.uml.MultiplicityElement,
        mult: Multiplicity,
    ) {
        // A symbolic bound (UML-0026) is exported as an OpaqueExpression with the symbol as its body; a numeric
        // bound as before. The placeholders (0 / unbounded) are not exported for a symbolic bound.
        val lowerSymbol = mult.lowerSymbol
        if (lowerSymbol != null) {
            elem.lowerValue = symbolExpression(lowerSymbol)
        } else {
            elem.setLower(mult.lower)
        }
        val upperSymbol = mult.upperSymbol
        if (upperSymbol != null) {
            elem.upperValue = symbolExpression(upperSymbol)
        } else {
            elem.setUpper(mult.upper ?: LiteralUnlimitedNatural.UNLIMITED)
        }
    }

    private fun symbolExpression(symbol: String): org.eclipse.uml2.uml.OpaqueExpression {
        val expression = factory.createOpaqueExpression()
        expression.bodies.add(symbol)
        return expression
    }

    /**
     * Sets the EMF visibility. [Visibility.UNSPECIFIED] leaves it unset, so the XMI carries no
     * `visibility` attribute; a `kuml:visibility=unspecified` comment keeps the value for the round trip (UML-0066).
     */
    private fun applyVisibility(
        elem: org.eclipse.uml2.uml.NamedElement,
        vis: Visibility,
    ) {
        when (vis) {
            Visibility.PRIVATE -> elem.visibility = VisibilityKind.PRIVATE_LITERAL
            Visibility.PROTECTED -> elem.visibility = VisibilityKind.PROTECTED_LITERAL
            Visibility.PACKAGE -> elem.visibility = VisibilityKind.PACKAGE_LITERAL
            Visibility.PUBLIC -> elem.visibility = VisibilityKind.PUBLIC_LITERAL
            Visibility.UNSPECIFIED -> {
                elem.eUnset(org.eclipse.uml2.uml.UMLPackage.Literals.NAMED_ELEMENT__VISIBILITY)
                // UML-0066: Eclipse UML2 cannot tell "unspecified" from "public"; a comment keeps it.
                elem.createOwnedComment().body = "$VISIBILITY_COMMENT_PREFIX$VISIBILITY_UNSPECIFIED"
            }
        }
    }

    private fun convertDirection(dir: ParameterDirection): ParameterDirectionKind =
        when (dir) {
            ParameterDirection.OUT -> ParameterDirectionKind.OUT_LITERAL
            ParameterDirection.INOUT -> ParameterDirectionKind.INOUT_LITERAL
            ParameterDirection.RETURN -> ParameterDirectionKind.RETURN_LITERAL
            else -> ParameterDirectionKind.IN_LITERAL
        }

    private fun convertAggregation(kind: AggregationKind): EmfAggregationKind =
        when (kind) {
            AggregationKind.SHARED -> EmfAggregationKind.SHARED_LITERAL
            AggregationKind.COMPOSITE -> EmfAggregationKind.COMPOSITE_LITERAL
            else -> EmfAggregationKind.NONE_LITERAL
        }
}

private val logger = KotlinLogging.logger {}
private const val MAX_LOG_MESSAGE = 300

/** Prefix of the `xmi:id` of an association the export implies for links without one. */
internal const val LINK_ASSOCIATION_PREFIX = "link-assoc-"
private val INTEGER_TYPES = setOf("Integer", "Int", "Long", "Short", "Byte", "int", "integer", "long", "short", "byte", "UnlimitedNatural")
private val BOOLEAN_TYPES = setOf("Boolean", "boolean", "bool")

/** Prefix of the comment that keeps the name of a type the export could not resolve. */
internal const val TYPE_COMMENT_PREFIX = "kuml:type="

/** UML-0055: comment on an instance of a node, device, execution environment or artifact; the rest is the kind name. */
internal const val DEPLOYMENT_KIND_COMMENT_PREFIX = "kuml:deployment="

/** UML-0055: comment on an instance nested in another instance; the rest is the id of the enclosing instance. */
internal const val DEPLOYED_ON_COMMENT_PREFIX = "kuml:deployedOn="

/** UML-0066: comment on an element whose visibility is unspecified; Eclipse UML2 cannot tell it from public. */
internal const val VISIBILITY_COMMENT_PREFIX = "kuml:visibility="
internal const val VISIBILITY_UNSPECIFIED = "unspecified"

/** UML-0050: comment on an operation; the rest is the id of one behavior that implements it (one comment per method). */
internal const val METHOD_COMMENT_PREFIX = "kuml:method="

/**
 * UML-0080: comment on a pin; the rest is `;`-separated flags `effect=<KIND>`, `stream`, `exception`. UML 2.5 has these
 * only on a parameter, so they travel as a comment (not standard UML) and survive the round trip.
 */
internal const val PIN_FLAGS_COMMENT_PREFIX = "kuml:pin-flags="

/** UML-0066: comment on the model that keeps the diagram name (the model name is the file name in the CLI). */
internal const val DIAGRAM_NAME_COMMENT_PREFIX = "kuml:diagramName="
private const val MAX_DIAGRAM_NAME = 200

private const val MAX_WARN_NODES = 20
private const val MAX_WARN_ID = 80

/** Nesting limit for packages (export and qualified names): hostile or cyclic input never recurses deeper. */
private const val MAX_PACKAGE_DEPTH = 64

private val BUILT_IN_PRIMITIVES =
    setOf(
        "String",
        "Integer",
        "Boolean",
        "Real",
        "UnlimitedNatural",
        "Int",
        "Long",
        "Double",
        "Float",
        "Byte",
        "Short",
        "Char",
        "Any",
        "Unit",
        "Void",
        "Number",
        "Nothing",
        "Object",
        "Date",
        "LocalDate",
        "LocalDateTime",
        "Instant",
        "UUID",
        "BigDecimal",
        "BigInteger",
        "string",
        "int",
        "integer",
        "long",
        "double",
        "float",
        "boolean",
        "bool",
        "void",
        "char",
        "byte",
        "short",
    )
