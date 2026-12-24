package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationRole
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlRoleBinding
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isStructuredControlKind
import dev.kuml.uml.isValidMultiplicitySymbol
import dev.kuml.uml.isVariableAction
import io.github.oshai.kotlinlogging.KotlinLogging
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.uml2.uml.Association
import org.eclipse.uml2.uml.Classifier
import org.eclipse.uml2.uml.DataType
import org.eclipse.uml2.uml.Dependency
import org.eclipse.uml2.uml.Element
import org.eclipse.uml2.uml.Enumeration
import org.eclipse.uml2.uml.Generalization
import org.eclipse.uml2.uml.InstanceSpecification
import org.eclipse.uml2.uml.LiteralUnlimitedNatural
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.Operation
import org.eclipse.uml2.uml.Parameter
import org.eclipse.uml2.uml.ParameterDirectionKind
import org.eclipse.uml2.uml.PrimitiveType
import org.eclipse.uml2.uml.Property
import org.eclipse.uml2.uml.Substitution
import org.eclipse.uml2.uml.TemplateParameter
import org.eclipse.uml2.uml.TemplateableElement
import org.eclipse.uml2.uml.Type
import org.eclipse.uml2.uml.UMLPackage
import org.eclipse.uml2.uml.VisibilityKind
import java.util.Collections
import java.util.IdentityHashMap
import org.eclipse.uml2.uml.AggregationKind as EmfAggregationKind
import org.eclipse.uml2.uml.Class as EmfClass
import org.eclipse.uml2.uml.Interface as EmfInterface
import org.eclipse.uml2.uml.Model as EmfModel

/**
 * Konvertiert EMF/UML2-Modelle → pure Kotlin kUML-Modelle.
 *
 * V3.0.15 MVP: nur UmlClass-Konvertierung (name, isAbstract, visibility).
 * V3.0.16 vervollständigt: alle Classifier-Typen, Properties, Operations,
 * Relationships (Association, Generalization, InterfaceRealization, Dependency).
 */
public class EmfToUmlConverter {
    private var ids: ImportIds? = null

    /** Composite attributes that are the role of a connector end: they are imported as parts, not as attributes (UML-0063). */
    private var partProperties: MutableSet<Property> = Collections.newSetFromMap(IdentityHashMap())

    /** Unique id of an imported classifier or association (xmi:id, then name, then `Name#n`). */
    private fun idOf(element: EObject?): String {
        if (element == null) return ""
        val current =
            ids ?: (EcoreUtil.getRootContainer(element) as? EmfModel)?.let { ImportIds(it) }.also { ids = it }
        return current?.idOf(element) ?: (element as? NamedElement)?.name.orEmpty()
    }

    private fun typeIdOf(type: Type?): String {
        if (type == null) return ""
        idOf(type).takeIf { it.isNotEmpty() && ImportIds.isIdentified(type) }?.let { return it }
        return ids?.typeRef(type) ?: type.name.orEmpty()
    }

    /** Imported instances by EMF element (UML-0055: a dependency between instances names them by id). */
    private val instanceIdByEmf = IdentityHashMap<InstanceSpecification, String>()

    public fun convert(emfModel: EmfModel): KumlModel {
        EmfBootstrap.init()
        ids = ImportIds(emfModel)
        instanceIdByEmf.clear()
        try {
            return convertModel(emfModel)
        } finally {
            ids = null
            partProperties = Collections.newSetFromMap(IdentityHashMap())
        }
    }

    /** The generalizations of [classifier] as [UmlGeneralization]s (F1: one path for classes, interfaces, data types, enumerations). */
    private fun importGeneralizations(
        classifier: org.eclipse.uml2.uml.Classifier,
        specificId: String,
        elements: MutableList<KumlElement>,
        generalizationIds: IdentityHashMap<Generalization, String>,
        uniqueId: (String) -> String,
    ) {
        classifier.generalizations.forEach { gen ->
            val general = gen.general
            if (general == null || general.eIsProxy()) {
                logger.warn { "Skipping generalization of '${specificId.take(MAX_LOG_ID)}': general classifier missing or unresolved" }
                return@forEach
            }
            val generalId = typeIdOf(general)
            val genId = uniqueId(explicitXmiId(gen) ?: "$specificId-gen-$generalId")
            generalizationIds[gen] = genId
            elements.add(
                UmlGeneralization(id = genId, specificId = specificId, generalId = generalId, isSubstitutable = gen.isSubstitutable),
            )
        }
        warnExtendedSignatureWithoutGeneralization(classifier)
    }

    private fun convertModel(emfModel: EmfModel): KumlModel {
        val allElements = emfModel.allOwnedElements().toList()
        val elements = mutableListOf<KumlElement>()
        // An Activity is a UML2 Class too (UML-0079): it is read as an activity, not as a class.
        // F1: only a plain Class is a kUML class; Component, Node, StateMachine, ... are Class subtypes without a kUML
        // counterpart here (an AssociationClass is read as an association) and are reported instead of faked.
        val classCandidates =
            allElements
                .filterIsInstance<EmfClass>()
                .filter { it.owner !is TemplateParameter && it !is org.eclipse.uml2.uml.Activity }
        val classes = classCandidates.filter { ImportIds.isClassProper(it) }
        classCandidates
            .filterNot { ImportIds.isClassProper(it) || it is Association }
            .groupingBy { it.eClass().name }
            .eachCount()
            .forEach { (kind, count) ->
                logger.warn { "$count element(s) of kind '${kind.take(MAX_LOG_ID)}' are not imported (no kUML counterpart)" }
            }
        // Enumeration and PrimitiveType are UML2 DataTypes: only a plain DataType becomes a UmlDataType.
        val dataTypes = allElements.filterIsInstance<DataType>().filter { it.isPlainDataType() }

        partProperties.clear()
        allElements
            .filterIsInstance<org.eclipse.uml2.uml.Connector>()
            .flatMap { it.ends }
            .mapNotNull { it.role as? Property }
            .filterTo(partProperties) { it.aggregation == EmfAggregationKind.COMPOSITE_LITERAL }

        // Instances (UML-0064): the classifiers and associations only an instance needs are not diagram elements.
        // An enumeration literal is an instance specification in UML2 and is imported with its enumeration.
        val instanceSpecifications =
            allElements.filterIsInstance<InstanceSpecification>().filterNot {
                it is org.eclipse.uml2.uml.EnumerationLiteral
            }
        val slotFeatures = Collections.newSetFromMap(IdentityHashMap<EObject, Boolean>())
        instanceSpecifications.forEach { spec -> spec.slots.forEach { slot -> slot.definingFeature?.let { slotFeatures.add(it) } } }
        val instanceOnlyClasses =
            instanceSpecifications
                .flatMap { it.classifiers }
                .filterIsInstance<EmfClass>()
                .filter { isInstanceOnly(emfClass = it, slotFeatures = slotFeatures) }
        val dropped = Collections.newSetFromMap(IdentityHashMap<EObject, Boolean>()).also { it.addAll(instanceOnlyClasses) }
        allElements
            .filterIsInstance<Association>()
            .filter { explicitXmiId(it)?.startsWith(LINK_ASSOCIATION_PREFIX) == true }
            .forEach { dropped.add(it) }

        // ── Classifier ──────────────────────────────────────────────────────────
        classes.filterNot { it in dropped }.mapTo(elements) { convertClass(it) }
        allElements.filterIsInstance<EmfInterface>().mapTo(elements) { convertInterface(it) }
        allElements.filterIsInstance<Enumeration>().mapTo(elements) { convertEnumeration(it) }
        allElements.filterIsInstance<org.eclipse.uml2.uml.Collaboration>().mapTo(elements) { convertCollaboration(it) }
        dataTypes.mapTo(elements) { convertDataType(it) }

        // ── Relationships ───────────────────────────────────────────────────────
        // Association: owned by the package/model namespace
        allElements.filterIsInstance<Association>().filterNot { it in dropped }.mapTo(elements) { convertAssociation(it) }

        // Generalization & InterfaceRealization: owned by the specific class,
        // not by the model namespace — traverse all Classes to extract them.
        val relationshipIds = HashSet<String>()

        fun uniqueId(base: String): String {
            if (relationshipIds.add(base)) return base
            var n = 1
            while (!relationshipIds.add("$base#$n")) n++
            return "$base#$n"
        }
        val generalizationIds = IdentityHashMap<Generalization, String>()
        classes.filterNot { it in dropped }.forEach { emfClass ->
            val specificId = idOf(emfClass)
            importGeneralizations(
                classifier = emfClass,
                specificId = specificId,
                elements = elements,
                generalizationIds = generalizationIds,
                uniqueId = ::uniqueId,
            )
            emfClass.interfaceRealizations.forEach { real ->
                val contract = real.contract
                if (contract == null || contract.eIsProxy()) {
                    logger.warn { "Skipping interface realization of '${specificId.take(MAX_LOG_ID)}': interface missing or unresolved" }
                    return@forEach
                }
                val interfaceId = typeIdOf(contract)
                elements.add(
                    UmlInterfaceRealization(
                        id = uniqueId("$specificId-real-$interfaceId"),
                        implementingId = specificId,
                        interfaceId = interfaceId,
                    ),
                )
            }
            emfClass.templateBindings.forEach { binding ->
                convertTemplateBinding(binding = binding, bound = emfClass, uniqueId = ::uniqueId)?.let { elements.add(it) }
            }
            convertConnectors(emfClass = emfClass, uniqueId = ::uniqueId)?.let { elements.addAll(it) }
        }
        // Generalizations of data types (UML 2.5.1 §10.2).
        dataTypes.forEach { dataType ->
            importGeneralizations(
                classifier = dataType,
                specificId = idOf(dataType),
                elements = elements,
                generalizationIds = generalizationIds,
                uniqueId = ::uniqueId,
            )
        }
        // F1: interfaces and enumerations generalize too (UML 2.5.1 §9.9.7, §10.2).
        (allElements.filterIsInstance<EmfInterface>() + allElements.filterIsInstance<Enumeration>()).forEach { classifier ->
            importGeneralizations(
                classifier = classifier,
                specificId = idOf(classifier),
                elements = elements,
                generalizationIds = generalizationIds,
                uniqueId = ::uniqueId,
            )
        }
        // Bindings of interfaces, data types and enumerations (UML-0040).
        (allElements.filterIsInstance<EmfInterface>() + dataTypes + allElements.filterIsInstance<Enumeration>()).forEach { classifier ->
            classifier.templateBindings.forEach { binding ->
                convertTemplateBinding(binding = binding, bound = classifier, uniqueId = ::uniqueId)?.let { elements.add(it) }
            }
        }

        // Generalization sets (UML-0060): after the generalizations, whose ids they name.
        allElements.filterIsInstance<org.eclipse.uml2.uml.GeneralizationSet>().forEachIndexed { number, set ->
            elements.add(
                UmlGeneralizationSet(
                    id = uniqueId(explicitXmiId(set) ?: set.name?.takeIf { it.isNotBlank() } ?: "genset-${number + 1}"),
                    name = set.name.orEmpty(),
                    isCovering = set.isCovering,
                    isDisjoint = set.isDisjoint,
                    powertypeId = set.powertype?.takeIf { !it.eIsProxy() }?.let { typeIdOf(it) },
                    generalizationIds =
                        set.generalizations.mapNotNull { member ->
                            generalizationIds[member].also {
                                if (it ==
                                    null
                                ) {
                                    logger.warn { "Generalization set '${set.name.orEmpty().take(MAX_LOG_ID)}': member not imported" }
                                }
                            }
                        },
                ),
            )
        }

        val instanceElements = convertInstances(specifications = instanceSpecifications, uniqueId = ::uniqueId)
        elements.addAll(instanceElements)

        // Activities (UML-0079, UML-0080): parameters, nodes, pins and edges.
        // UML-0077: with several activities every activity owns its nodes, and an activity owned by another one
        // (ownedBehavior) is nested in it. A single top-level activity stays in the legacy form (no owner fields).
        val emfActivities = allElements.filterIsInstance<org.eclipse.uml2.uml.Activity>()
        if (emfActivities.size > UmlActivity.MAX_PER_DIAGRAM) {
            logger.warn { "The XMI has more than ${UmlActivity.MAX_PER_DIAGRAM} activities; the rest were skipped" }
        }
        val framed = emfActivities.size >= 2
        val activityElements =
            emfActivities.take(UmlActivity.MAX_PER_DIAGRAM).flatMap { emfActivity ->
                val converted = convertActivity(emfActivity)
                if (!framed) {
                    converted
                } else {
                    val ownId = idOf(emfActivity)
                    val parent = (emfActivity.eContainer() as? org.eclipse.uml2.uml.Activity)?.let { idOf(it) }
                    converted.map { e ->
                        when {
                            e is UmlActivity -> e.copy(ownerActivityId = parent)
                            e is UmlActivityNode && e.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER -> e.copy(ownerActivityId = ownId)
                            else -> e
                        }
                    }
                }
            }
        elements.addAll(activityElements)

        // Substitution (UML-0017): owned by the substituting classifier.
        allElements.filterIsInstance<Substitution>().mapNotNullTo(elements) { convertSubstitution(it) }

        // Realization (UML-0046): a plain `uml:Realization` keeps its kind; before wave 23 it became a dependency.
        val plainRealizations =
            allElements.filterIsInstance<org.eclipse.uml2.uml.Realization>().filter {
                it !is org.eclipse.uml2.uml.InterfaceRealization && it !is Substitution
            }
        plainRealizations.mapNotNullTo(elements) { convertRealization(realization = it, uniqueId = ::uniqueId) }

        // Dependency: owned by the model namespace
        allElements
            .filterIsInstance<Dependency>()
            // InterfaceRealization, Substitution and Realization are subtypes of Dependency and are converted above
            .filter { it !is org.eclipse.uml2.uml.InterfaceRealization && it !is Substitution && it !is org.eclipse.uml2.uml.Realization }
            // A role binding (UML-0045) is read with its collaboration use, not as a dependency of its own.
            .filter { it.eContainer() !is org.eclipse.uml2.uml.CollaborationUse }
            .mapTo(elements) { convertDependency(it) }

        val type =
            when {
                elements.any { it is UmlClass && it.parts.isNotEmpty() } -> DiagramType.COMPOSITE_STRUCTURE
                instanceElements.any { it is UmlInstanceSpecification && it.deploymentKind != null } &&
                    elements.none {
                        it is UmlClass || it is UmlInterface || it is UmlDataType || it is UmlEnumeration
                    } -> DiagramType.DEPLOYMENT
                activityElements.isNotEmpty() &&
                    elements.none {
                        it is UmlClass || it is UmlInterface || it is UmlDataType || it is UmlEnumeration
                    } &&
                    instanceElements.isEmpty() -> DiagramType.ACTIVITY
                instanceElements.isNotEmpty() &&
                    elements.none {
                        it is UmlClass || it is UmlInterface || it is UmlDataType || it is UmlEnumeration
                    } -> DiagramType.OBJECT
                else -> DiagramType.CLASS
            }
        dropDanglingRepresents(elements)
        val packaged = nestIntoPackages(emfModel = emfModel, elements = elements)
        val diagram =
            KumlDiagram(
                id = emfModel.name ?: "emf-import",
                name =
                    commentValue(element = emfModel, prefix = DIAGRAM_NAME_COMMENT_PREFIX)?.takeIf { it.isNotBlank() }
                        ?: emfModel.name
                        ?: "EMF Import",
                type = type,
                elements = packaged,
            )
        return KumlModel(
            root = diagram,
            language = ModelingLanguage.UML,
            level = ModelLevel.PIM,
            name = emfModel.name ?: "EMF Import",
        )
    }

    /**
     * F1: a plain UML package (not a model, profile or one of their subtypes) becomes a [UmlPackage] that owns the
     * classifiers, interfaces, enumerations, data types and collaborations it contains in the XMI; packages nest.
     * Everything else (associations, generalizations, dependencies, ...) stays a top-level element, as the DSL has it.
     * Nesting deeper than [MAX_PACKAGE_DEPTH] or beyond [MAX_PACKAGES] packages is not followed: those elements stay top-level.
     */
    private fun nestIntoPackages(
        emfModel: EmfModel,
        elements: List<KumlElement>,
    ): List<KumlElement> {
        val roots = emfModel.packagedElements.filterIsInstance<org.eclipse.uml2.uml.Package>().filter { isPlainPackage(it) }
        if (roots.isEmpty()) return elements
        val byId =
            elements
                .filter { it is UmlClass || it is UmlInterface || it is UmlEnumeration || it is UmlDataType || it is UmlCollaboration }
                .associateBy { it.id }
        val nested = HashSet<String>()
        var packageCount = 0

        fun build(
            pkg: org.eclipse.uml2.uml.Package,
            depth: Int,
        ): UmlPackage? {
            if (depth > MAX_PACKAGE_DEPTH || packageCount >= MAX_PACKAGES) {
                logger.warn { "Package nesting or package count exceeds the limit; the rest stays top-level" }
                return null
            }
            packageCount++
            val members = mutableListOf<UmlNamedElement>()
            for (member in pkg.packagedElements) {
                if (member is org.eclipse.uml2.uml.Package && isPlainPackage(member)) {
                    build(member, depth + 1)?.let { members.add(it) }
                } else {
                    val id = ids?.idOf(member) ?: continue
                    val converted = byId[id] as? UmlNamedElement ?: continue
                    if (nested.add(id)) members.add(converted)
                }
            }
            return UmlPackage(
                id = ids?.idOf(pkg) ?: pkg.name.orEmpty(),
                name = pkg.name.orEmpty(),
                visibility = convertVisibility(pkg),
                members = members,
            )
        }

        val packages = roots.mapNotNull { build(it, 1) }
        return elements.filterNot { it.id in nested && byId[it.id] === it } + packages
    }

    private fun isPlainPackage(pkg: org.eclipse.uml2.uml.Package): Boolean = ImportIds.isPlainPackage(pkg)

    /** UML-0090: a `represents` that names no imported element (nor attribute, operation or part) is removed. */
    private fun dropDanglingRepresents(elements: MutableList<KumlElement>) {
        if (elements.none { e -> e is UmlActivity && e.partitions.any { it.representsId != null } }) return
        val known = HashSet<String>()
        val pending = ArrayDeque<KumlElement>(elements)
        while (pending.isNotEmpty()) {
            val element = pending.removeLast()
            known += element.id
            when (element) {
                is UmlClass -> {
                    element.attributes.forEach { known += it.id }
                    element.operations.forEach { known += it.id }
                    element.parts.forEach { known += it.id }
                }
                is UmlInterface -> {
                    element.attributes.forEach { known += it.id }
                    element.operations.forEach { known += it.id }
                }
                is UmlDataType -> {
                    element.attributes.forEach { known += it.id }
                    element.operations.forEach { known += it.id }
                }
                is UmlCollaboration -> element.roles.forEach { known += it.id }
                is UmlInstanceSpecification -> pending.addAll(element.deployedInstances)
                else -> {}
            }
        }
        var dropped = 0
        for (i in elements.indices) {
            val activity = elements[i] as? UmlActivity ?: continue
            if (activity.partitions.none { it.representsId != null && it.representsId !in known }) continue
            elements[i] =
                activity.copy(
                    partitions =
                        activity.partitions.map { p ->
                            if (p.representsId == null || p.representsId in known) {
                                p
                            } else {
                                dropped++
                                p.copy(representsId = null)
                            }
                        },
                )
        }
        if (dropped > 0) {
            logger.warn { "$dropped activity partition(s) represent an element that was not imported; left out" }
        }
    }

    // ── Classifier converters ──────────────────────────────────────────────────

    public fun convertClass(emfClass: EmfClass): UmlClass =
        UmlClass(
            id = idOf(emfClass),
            name = emfClass.name ?: "Unnamed",
            templateParameters = convertTemplateParameters(emfClass),
            isAbstract = emfClass.isAbstract,
            isFinalSpecialization = emfClass.isFinalSpecialization,
            isLeaf = emfClass.isLeaf,
            redefinedClassifierIds = emfClass.redefinedClassifiers.filterNot { it.eIsProxy() }.map { typeIdOf(it) },
            visibility = convertVisibility(emfClass),
            attributes =
                emfClass.ownedAttributes
                    .filterNot { it in partProperties || it.isFullyCoveredByAssociationEnd() }
                    .map { convertProperty(it) },
            operations = emfClass.ownedOperations.map { convertOperation(it) },
            parts = emfClass.ownedAttributes.filter { it in partProperties }.map { convertPart(property = it, owner = emfClass) },
            collaborationUses = convertCollaborationUses(emfClass),
            representationId = representationIdOf(emfClass),
        )

    private fun useIdOf(use: org.eclipse.uml2.uml.CollaborationUse): String =
        explicitXmiId(use) ?: "${idOf(use.owner)}::${use.name.orEmpty()}"

    private fun roleIdOf(property: Property): String = explicitXmiId(property) ?: "${idOf(property.owner)}::${property.name.orEmpty()}"

    /** The kUML id of the element a role binding names: a part, a collaboration role or an attribute. */
    private fun bindingTargetIdOf(property: Property): String =
        when {
            property in partProperties -> partIdOf(property)
            property.owner is org.eclipse.uml2.uml.Collaboration -> roleIdOf(property)
            else -> featureIdOf(property)
        }

    private fun representationIdOf(classifier: org.eclipse.uml2.uml.Classifier): String? =
        classifier.representation?.takeIf { !it.eIsProxy() }?.let { useIdOf(it) }

    /** UML-0045: the collaboration uses of a classifier; a binding whose role or target is missing is skipped with a warning. */
    private fun convertCollaborationUses(classifier: org.eclipse.uml2.uml.Classifier): List<UmlCollaborationUse> =
        classifier.collaborationUses.take(MAX_COLLABORATION_USES).map { use ->
            val bindings =
                use.roleBindings.take(MAX_COLLABORATION_USES).mapNotNull { dependency ->
                    val role = dependency.suppliers.firstOrNull() as? Property
                    val target = dependency.clients.firstOrNull() as? Property
                    if (role == null || target == null || role.eIsProxy() || target.eIsProxy()) {
                        logger.warn { "Skipping a role binding of '${useIdOf(use).take(MAX_LOG_ID)}': role or target unresolved" }
                        null
                    } else {
                        UmlRoleBinding(roleId = roleIdOf(role), targetId = bindingTargetIdOf(target))
                    }
                }
            UmlCollaborationUse(
                id = useIdOf(use),
                name = use.name.orEmpty(),
                visibility = convertVisibility(use),
                typeId =
                    use.type
                        ?.takeIf { !it.eIsProxy() }
                        ?.let { typeIdOf(it) }
                        .orEmpty(),
                roleBindings = bindings,
            )
        }

    public fun convertCollaboration(emf: org.eclipse.uml2.uml.Collaboration): UmlCollaboration =
        UmlCollaboration(
            id = idOf(emf),
            name = emf.name ?: "Unnamed",
            visibility = convertVisibility(emf),
            isAbstract = emf.isAbstract,
            roles =
                emf.collaborationRoles.filterIsInstance<Property>().take(MAX_COLLABORATION_USES).map { role ->
                    UmlCollaborationRole(
                        id = roleIdOf(role),
                        name = role.name.orEmpty(),
                        type = convertTypeRef(type = role.type, typed = role),
                        multiplicity = convertMultiplicity(role),
                    )
                },
            collaborationUses = convertCollaborationUses(emf),
            representationId = representationIdOf(emf),
        )

    private fun partIdOf(property: Property): String = explicitXmiId(property) ?: "${idOf(property.owner)}::${property.name.orEmpty()}"

    private fun convertPart(
        property: Property,
        owner: EmfClass,
    ): UmlPart =
        UmlPart(
            id = partIdOf(property),
            name = property.name.orEmpty(),
            type = convertTypeRef(type = property.type, typed = property),
            multiplicity = convertMultiplicity(property),
        )

    /** UML-0063: a connector of the class whose two ends are parts; any other is skipped with a warning. */
    private fun convertConnectors(
        emfClass: EmfClass,
        uniqueId: (String) -> String,
    ): List<UmlConnector>? {
        if (emfClass.ownedConnectors.isEmpty()) return null
        val classId = idOf(emfClass)
        return emfClass.ownedConnectors.mapNotNull { connector ->
            val roles = connector.ends.map { it.role as? Property }
            if (roles.size != 2 || roles.any { it == null || it !in partProperties }) {
                logger.warn { "Skipping connector of '${classId.take(MAX_LOG_ID)}': its ends are not both parts" }
                return@mapNotNull null
            }
            UmlConnector(
                id = uniqueId(explicitXmiId(connector) ?: "$classId-conn"),
                end1Id = partIdOf(roles[0]!!),
                end2Id = partIdOf(roles[1]!!),
                name = connector.name?.takeIf { it.isNotBlank() },
            )
        }
    }

    /**
     * `true` for a class an instance diagram needs only to name the type of its instances: no operations, generalization or
     * template, and every attribute is the defining feature of a slot (what the export of an object diagram writes).
     */
    private fun isInstanceOnly(
        emfClass: EmfClass,
        slotFeatures: Set<EObject>,
    ): Boolean =
        emfClass.ownedOperations.isEmpty() &&
            emfClass.generalizations.isEmpty() &&
            emfClass.interfaceRealizations.isEmpty() &&
            emfClass.ownedTemplateSignature == null &&
            emfClass.templateBindings.isEmpty() &&
            emfClass.ownedConnectors.isEmpty() &&
            emfClass.ownedAttributes.all { it in slotFeatures && it.association == null }

    // ── Instances (UML-0064) ───────────────────────────────────────────────────

    private fun convertInstances(
        specifications: List<InstanceSpecification>,
        uniqueId: (String) -> String,
    ): List<KumlElement> {
        if (specifications.isEmpty()) return emptyList()
        val byInstance = instanceIdByEmf
        byInstance.clear()
        val (linkSpecs, plainSpecs) = specifications.partition { spec -> spec.classifiers.any { it is Association } }
        plainSpecs.forEachIndexed { number, spec ->
            byInstance[spec] = uniqueId(explicitXmiId(spec) ?: spec.name?.takeIf { it.isNotBlank() } ?: "instance-${number + 1}")
        }
        val result = mutableListOf<KumlElement>()
        val flat = LinkedHashMap<String, UmlInstanceSpecification>()
        val parentOf = HashMap<String, String>()
        plainSpecs.forEach { spec ->
            val classifiers = spec.classifiers
            val id = byInstance.getValue(spec)
            flat[id] =
                UmlInstanceSpecification(
                    id = id,
                    name = spec.name.orEmpty(),
                    classifierIds = classifiers.map { typeIdOf(it) },
                    classifierNames = classifiers.map { it.name.orEmpty() },
                    slots = spec.slots.mapNotNull { convertSlot(slot = it, instances = byInstance) },
                    specification = spec.specification?.let { instanceValueOf(value = it, instances = byInstance) },
                    deploymentKind = commentValue(element = spec, prefix = DEPLOYMENT_KIND_COMMENT_PREFIX)?.let { kindOf(it) },
                )
            commentValue(element = spec, prefix = DEPLOYED_ON_COMMENT_PREFIX)?.let { parentOf[id] = it }
        }
        result.addAll(nestInstances(flat = flat, parentOf = parentOf))
        linkSpecs.forEachIndexed { number, spec ->
            val ends =
                spec.slots.mapNotNull { slot ->
                    val target = (slot.values.firstOrNull() as? org.eclipse.uml2.uml.InstanceValue)?.instance
                    val instanceId = target?.let { byInstance[it] } ?: return@mapNotNull null
                    Triple(slot.definingFeature, instanceId, slot)
                }
            if (ends.size != 2) {
                logger.warn { "Skipping link ${number + 1}: it has ${ends.size} end(s) that name an instance of this model" }
                return@forEachIndexed
            }
            val association = spec.classifiers.filterIsInstance<Association>().first()
            val associationId = explicitXmiId(association)?.takeIf { !it.startsWith(LINK_ASSOCIATION_PREFIX) } ?: ""
            result.add(
                UmlLink(
                    id = uniqueId(explicitXmiId(spec) ?: "link-${number + 1}"),
                    associationId = associationId,
                    sourceInstanceId = ends[0].second,
                    targetInstanceId = ends[1].second,
                    sourceRoleName = ends[0].first?.name?.takeIf { it.isNotBlank() },
                    targetRoleName = ends[1].first?.name?.takeIf { it.isNotBlank() },
                    navigable = ends[1].first?.let { association.navigableOwnedEnds.contains(it) } ?: false,
                ),
            )
        }
        return result
    }

    /** UML-0055: the text after [prefix] of a comment of [element], or null. */
    private fun commentValue(
        element: Element,
        prefix: String,
    ): String? =
        element.ownedComments
            .firstNotNullOfOrNull { comment -> comment.body?.takeIf { it.startsWith(prefix) } }
            ?.removePrefix(prefix)
            ?.trim()
            ?.take(MAX_TYPE_NAME)

    private fun kindOf(name: String): dev.kuml.uml.UmlDeploymentInstanceKind? =
        dev.kuml.uml.UmlDeploymentInstanceKind.entries
            .firstOrNull { it.name == name }

    /**
     * Puts each instance with a recorded parent into the `deployedInstances` of that parent. A parent that is not an
     * instance of the file, or one that would make a cycle, leaves the instance at the top level.
     */
    private fun nestInstances(
        flat: Map<String, UmlInstanceSpecification>,
        parentOf: Map<String, String>,
    ): List<UmlInstanceSpecification> {
        fun parentInFile(id: String): String? = parentOf[id]?.takeIf { it in flat && it != id }

        // Cycle detection, memoised: every instance is walked once, so this is linear in the number of instances.
        val inCycle = HashSet<String>()
        val finished = HashSet<String>()
        for (start in flat.keys) {
            if (start in finished) continue
            val path = ArrayList<String>()
            val onPath = HashSet<String>()
            var current: String? = start
            var bad = false
            while (current != null) {
                if (current in finished) {
                    bad = current in inCycle
                    break
                }
                if (!onPath.add(current)) {
                    bad = true
                    break
                }
                path.add(current)
                current = parentInFile(current)
            }
            if (bad) inCycle.addAll(path)
            finished.addAll(path)
        }

        // Children in file order, only through valid (non-cyclic) parent links.
        val children = HashMap<String, MutableList<String>>()
        val nested = HashSet<String>()
        for (child in flat.keys) {
            val parent = parentInFile(child) ?: continue
            if (child in inCycle) continue
            children.getOrPut(parent) { ArrayList() }.add(child)
            nested.add(child)
        }

        // Breadth-first from the roots with a depth cap; deeper instances are kept on the top level.
        val roots = flat.keys.filter { it !in nested }.toMutableSet()
        val order = ArrayList<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        roots.forEach { queue.add(it to 0) }
        val demoted = HashSet<String>()
        while (queue.isNotEmpty()) {
            val (id, depth) = queue.removeFirst()
            order.add(id)
            for (child in children[id].orEmpty()) {
                if (depth + 1 >= MAX_INSTANCE_NESTING_DEPTH) {
                    demoted.add(child)
                    queue.add(child to 0)
                } else {
                    queue.add(child to depth + 1)
                }
            }
        }
        if (demoted.isNotEmpty()) {
            logger.warn { "${demoted.size} instance(s) nested deeper than $MAX_INSTANCE_NESTING_DEPTH levels were kept on the top level" }
            children.values.forEach { it.removeAll(demoted) }
        }

        // Bottom-up assembly without recursion.
        val built = HashMap<String, UmlInstanceSpecification>()
        for (id in order.asReversed()) {
            val base = flat.getValue(id)
            val kids = children[id].orEmpty().mapNotNull { built[it] }
            built[id] = if (kids.isEmpty()) base else base.copy(deployedInstances = kids)
        }
        return flat.keys.filter { it in roots || it in demoted }.map { built.getValue(it) }
    }

    private fun convertSlot(
        slot: org.eclipse.uml2.uml.Slot,
        instances: Map<InstanceSpecification, String>,
    ): UmlSlot? {
        val feature = slot.definingFeature as? Property
        val values = slot.values.mapNotNull { instanceValueOf(value = it, instances = instances) }
        if (values.isEmpty()) return null
        val featureName = feature?.name.orEmpty()
        return UmlSlot(
            definingFeatureId = feature?.let { explicitXmiId(it) ?: "${ownerIdOf(it.owner)}.$featureName" }.orEmpty(),
            featureName = featureName,
            values = values,
            featureType = feature?.let { convertTypeRef(type = it.type, typed = it).name }?.takeIf { it.isNotEmpty() },
        )
    }

    private fun instanceValueOf(
        value: org.eclipse.uml2.uml.ValueSpecification,
        instances: Map<InstanceSpecification, String>,
    ): UmlInstanceValue? =
        when (value) {
            is org.eclipse.uml2.uml.LiteralNull -> UmlInstanceValue.Null
            is org.eclipse.uml2.uml.LiteralInteger -> UmlInstanceValue.Literal(value.value.toString())
            is org.eclipse.uml2.uml.LiteralBoolean -> UmlInstanceValue.Literal(value.isValue.toString())
            is org.eclipse.uml2.uml.LiteralString -> UmlInstanceValue.Literal(value.value.orEmpty())
            is org.eclipse.uml2.uml.InstanceValue -> value.instance?.let { instances[it] }?.let { UmlInstanceValue.InstanceRef(it) }
            else -> value.stringValue()?.let { UmlInstanceValue.Literal(it) }
        }

    public fun convertInterface(emfInterface: EmfInterface): UmlInterface =
        UmlInterface(
            id = idOf(emfInterface),
            name = emfInterface.name ?: "Unnamed",
            visibility = convertVisibility(emfInterface),
            isAbstract = emfInterface.isAbstract,
            isFinalSpecialization = emfInterface.isFinalSpecialization,
            isLeaf = emfInterface.isLeaf,
            redefinedClassifierIds = emfInterface.redefinedClassifiers.filterNot { it.eIsProxy() }.map { typeIdOf(it) },
            attributes = emfInterface.ownedAttributes.filterNot { it.isFullyCoveredByAssociationEnd() }.map { convertProperty(it) },
            operations = emfInterface.ownedOperations.map { convertOperation(it) },
            templateParameters = convertTemplateParameters(emfInterface),
            collaborationUses = convertCollaborationUses(emfInterface),
            representationId = representationIdOf(emfInterface),
        )

    /** A plain `uml:DataType`: neither an enumeration nor a primitive type, which UML2 derives from DataType. */
    private fun DataType.isPlainDataType(): Boolean = this !is Enumeration && this !is PrimitiveType

    public fun convertDataType(emfDataType: DataType): UmlDataType =
        UmlDataType(
            id = idOf(emfDataType),
            name = emfDataType.name ?: "Unnamed",
            visibility = convertVisibility(emfDataType),
            isAbstract = emfDataType.isAbstract,
            isFinalSpecialization = emfDataType.isFinalSpecialization,
            isLeaf = emfDataType.isLeaf,
            redefinedClassifierIds = emfDataType.redefinedClassifiers.filterNot { it.eIsProxy() }.map { typeIdOf(it) },
            attributes = emfDataType.ownedAttributes.filterNot { it.isFullyCoveredByAssociationEnd() }.map { convertProperty(it) },
            operations = emfDataType.ownedOperations.map { convertOperation(it) },
            templateParameters = convertTemplateParameters(emfDataType),
        )

    public fun convertEnumeration(emfEnum: Enumeration): UmlEnumeration =
        UmlEnumeration(
            id = idOf(emfEnum),
            name = emfEnum.name ?: "Unnamed",
            visibility = convertVisibility(emfEnum),
            isAbstract = emfEnum.isAbstract,
            isFinalSpecialization = emfEnum.isFinalSpecialization,
            isLeaf = emfEnum.isLeaf,
            templateParameters = convertTemplateParameters(emfEnum),
            literals =
                emfEnum.ownedLiterals.map { lit ->
                    UmlEnumerationLiteral(
                        id = "${idOf(emfEnum)}_${lit.name ?: "?"}",
                        name = lit.name ?: "Unnamed",
                        visibility = convertVisibility(lit),
                    )
                },
        )

    /**
     * `true` for a classifier-owned end of a binary association that the imported association end
     * ([UmlAssociationEnd.ownedByClassifier]) represents completely; it is then not imported a second
     * time as an attribute.
     *
     * It stays an attribute (in addition to the end) when dropping it would lose information: its type is
     * not imported as a classifier of this model (data type, primitive type, external element), or it has
     * a non-public visibility, a default value, or is static or read-only.
     */
    private fun Property.isFullyCoveredByAssociationEnd(): Boolean {
        if (association?.memberEnds?.size != 2) return false
        val endType = type
        val typeIsImported =
            (
                endType is EmfClass ||
                    endType is EmfInterface ||
                    endType is Enumeration ||
                    (endType is DataType && endType.isPlainDataType())
            ) &&
                EcoreUtil.getRootContainer(endType) === EcoreUtil.getRootContainer(this)
        return typeIsImported &&
            visibility == VisibilityKind.PUBLIC_LITERAL &&
            default.isNullOrBlank() &&
            !isStatic &&
            !isReadOnly
    }

    // ── Feature converters ─────────────────────────────────────────────────────

    public fun convertProperty(emfProp: Property): UmlProperty =
        UmlProperty(
            id = featureIdOf(emfProp),
            name = emfProp.name ?: "unnamed",
            visibility = convertVisibility(emfProp),
            type = convertTypeRef(type = emfProp.type, typed = emfProp),
            multiplicity = convertMultiplicity(emfProp),
            defaultValue = emfProp.default?.takeIf { it.isNotBlank() },
            isStatic = emfProp.isStatic,
            isReadOnly = emfProp.isReadOnly,
            isDerived = emfProp.isDerived,
            isDerivedUnion = emfProp.isDerivedUnion,
            isID = emfProp.isID,
            isOrdered = emfProp.isOrdered,
            isUnique = emfProp.isUnique,
            isLeaf = emfProp.isLeaf,
            redefinedProperty = emfProp.redefinedProperties.firstOrNull { !it.eIsProxy() }?.name,
            redefinedPropertyId = emfProp.redefinedProperties.firstOrNull { !it.eIsProxy() }?.let { featureIdOf(it) },
            subsettedProperties = emfProp.subsettedProperties.filterNot { it.eIsProxy() }.map { it.name.orEmpty() },
        )

    private fun ownerIdOf(owner: EObject?): String =
        when {
            owner == null -> "?"
            owner is EmfClass &&
                owner.owner !is TemplateParameter ||
                owner is EmfInterface ||
                owner is Enumeration ||
                owner is DataType &&
                owner.isPlainDataType() -> idOf(owner)
            else -> (owner as? NamedElement)?.name ?: "?"
        }

    public fun convertOperation(emfOp: Operation): UmlOperation {
        val returnParam = emfOp.getReturnResult()
        val inParams =
            emfOp.ownedParameters
                .filter { it.direction != ParameterDirectionKind.RETURN_LITERAL }
                .map { convertParameter(emfParam = it) }
        val returnType = returnParam?.let { convertTypeRef(type = it.type, typed = it) }
        return UmlOperation(
            id = featureIdOf(emfOp),
            name = emfOp.name ?: "unnamed",
            visibility = convertVisibility(emfOp),
            parameters = inParams,
            returnType = returnType,
            isAbstract = emfOp.isAbstract,
            isStatic = emfOp.isStatic,
            isLeaf = emfOp.isLeaf,
            isQuery = emfOp.isQuery,
            raisedExceptions = emfOp.raisedExceptions.map { UmlTypeRef(name = it.name.orEmpty()) },
            concurrency = convertConcurrency(emfOp.concurrency),
            redefinedOperations = emfOp.redefinedOperations.filterNot { it.eIsProxy() }.map { it.name.orEmpty() },
            redefinedOperationIds = emfOp.redefinedOperations.filterNot { it.eIsProxy() }.map { featureIdOf(it) },
            templateParameters = convertTemplateParameters(emfOp),
            parameterSets = emfOp.ownedParameterSets.map { convertParameterSet(emfOp = emfOp, emfSet = it) },
            methodIds =
                emfOp.ownedComments
                    .mapNotNull { comment -> comment.body?.takeIf { it.startsWith(METHOD_COMMENT_PREFIX) } }
                    .map { it.removePrefix(METHOD_COMMENT_PREFIX).trim().take(MAX_TYPE_NAME) }
                    .filter { it.isNotEmpty() },
        )
    }

    /**
     * UML-0079 / UML-0080: an activity with its owned parameters (at most [UmlActivity.MAX_PARAMETERS]), parameter
     * nodes, the other nodes (at most [UmlActivity.MAX_NODES]), their pins and the edges (at most
     * [UmlActivity.MAX_EDGES]). A node of an unsupported kind and an edge with an unresolvable end are skipped.
     */
    private fun convertActivity(emf: org.eclipse.uml2.uml.Activity): List<KumlElement> {
        val activityId = idOf(emf)
        val emfParameters = emf.ownedParameters.filterNot { it.eIsProxy() }.take(UmlActivity.MAX_PARAMETERS)
        val parameters =
            emfParameters.map { emfParam ->
                emfParam to convertParameter(emfParam = emfParam, id = explicitXmiId(emfParam) ?: "$activityId.${emfParam.name ?: "?"}")
            }
        val usedIds = HashSet<String>()
        val variables = importVariables(emf = emf, activityId = activityId)

        fun freshId(base: String): String {
            if (usedIds.add(base)) return base
            var n = 2
            while (!usedIds.add("$base-$n")) n++
            return "$base-$n"
        }
        val nodeIdByEmf = IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, String>()
        val pinIdByEmf = IdentityHashMap<org.eclipse.uml2.uml.Pin, String>()
        val pinOwnerByEmf = IdentityHashMap<org.eclipse.uml2.uml.Pin, String>()
        val nodes = mutableListOf<UmlActivityNode>()
        // UML-0090: expansion node -> (region ID, expansion node ID), filled when its region is imported.
        val expansionByEmf = IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, Pair<String, String>>()
        var skippedNodes = 0
        var skippedChildren = 0
        var tooDeepChildren = 0
        // UML-0090: iterative preorder over the nodes and the children of structured nodes (no recursion; hostile files).
        // The top-level order is unchanged, so the IDs of files without structured nodes stay as they were.
        val importedStructures = mutableListOf<org.eclipse.uml2.uml.StructuredActivityNode>()
        val work = ArrayDeque<Triple<org.eclipse.uml2.uml.ActivityNode, String?, Int>>()
        // Wave D8: the nesting depth of the actions owned by action input pins (they are imported flat, next to their owner).
        val fromDepth = IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, Int>()
        emf.ownedNodes
            .filterNot { it.eIsProxy() }
            .asReversed()
            .forEach { work.addLast(Triple(it, null, 0)) }
        while (work.isNotEmpty()) {
            val (node, parentNodeId, depth) = work.removeLast()
            if (nodes.size >= UmlActivity.MAX_NODES) {
                logger.warn {
                    "Activity '${activityId.take(
                        MAX_LOG_ID,
                    )}' has more than ${UmlActivity.MAX_NODES} nodes; the rest were skipped"
                }
                break
            }
            // Expansion nodes belong to their region (read there); without an imported region they are dropped.
            if (node is org.eclipse.uml2.uml.ExpansionNode) continue
            if (node is org.eclipse.uml2.uml.ActivityParameterNode) {
                if (parentNodeId != null) {
                    skippedNodes++
                    continue
                }
                val target = node.parameter?.takeIf { !it.eIsProxy() }
                val converted = target?.let { t -> parameters.firstOrNull { it.first === t }?.second }
                if (converted == null) {
                    logger.warn { "Skipping an activity parameter node of '${activityId.take(MAX_LOG_ID)}': its parameter is missing" }
                    continue
                }
                val id = freshId(explicitXmiId(node) ?: "$activityId.node.${node.name ?: converted.name}")
                nodeIdByEmf[node] = id
                nodes +=
                    UmlActivityNode(
                        id = id,
                        name = (node.name ?: converted.name).take(MAX_TYPE_NAME),
                        kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                        parameterId = converted.id,
                    )
                continue
            }
            var kind = activityNodeKind(node)
            if (kind == null) {
                skippedNodes++
                if (node is org.eclipse.uml2.uml.StructuredActivityNode) skippedChildren += node.nodes.size
                continue
            }
            val isControl = kind != null && kind.isStructuredControlKind
            // A control node is always structured (KUML-UML-E084 requires it).
            val isStructured = isImportedStructure(node) || isControl
            // UML-0083: only a call of an activity is a call behavior action; any other behavior (or none) stays a plain action.
            var calledActivityId: String? = null
            if (node is org.eclipse.uml2.uml.CallBehaviorAction) {
                val behavior = node.behavior?.takeIf { !it.eIsProxy() }
                if (behavior is org.eclipse.uml2.uml.Activity) {
                    calledActivityId = idOf(behavior)
                } else {
                    kind = UmlActivityNodeKind.ACTION
                    logger.warn {
                        "Call behavior action '${(node.name ?: "").take(MAX_LOG_ID)}' of '${activityId.take(
                            MAX_LOG_ID,
                        )}' without an activity behavior imported as action"
                    }
                }
            }
            // Wave 79: the signal of a send signal action, the signal or time expression of the first trigger of an
            // accept event action. Without one (or with another event kind) the node stays a plain action.
            val eventText = eventActionText(node)
            if ((
                    kind == UmlActivityNodeKind.SEND_SIGNAL ||
                        kind == UmlActivityNodeKind.ACCEPT_EVENT ||
                        kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT
                ) &&
                eventText == null
            ) {
                kind = UmlActivityNodeKind.ACTION
            }
            // Wave D3: the payload of a create object, value specification or broadcast signal action; without it the node
            // stays a plain action (the pins are still imported).
            val simple = simplePayload(node)
            if ((
                    kind == UmlActivityNodeKind.CREATE_OBJECT ||
                        kind == UmlActivityNodeKind.VALUE_SPECIFICATION ||
                        kind == UmlActivityNodeKind.BROADCAST_SIGNAL
                ) &&
                simple == null
            ) {
                kind = UmlActivityNodeKind.ACTION
            }
            // Wave D4: a variable action needs its variable; without it the node stays a plain action.
            val variableId =
                (node as? org.eclipse.uml2.uml.VariableAction)
                    ?.variable
                    ?.takeIf { !it.eIsProxy() }
                    ?.let { v -> variables.firstOrNull { it.first === v }?.second?.id }
            if (kind.isVariableAction && variableId == null) kind = UmlActivityNodeKind.ACTION
            // Wave D5: a structural feature action needs its feature (owning class and attribute); without it the node stays a plain action.
            val emfFeature =
                (node as? org.eclipse.uml2.uml.StructuralFeatureAction)?.structuralFeature?.takeIf { !it.eIsProxy() }
            val featureOwner = (emfFeature?.eContainer() as? org.eclipse.uml2.uml.NamedElement)?.name?.takeIf { it.isNotBlank() }
            val featureName = emfFeature?.name?.takeIf { it.isNotBlank() }
            if (kind.isStructuralFeatureAction && (featureOwner == null || featureName == null)) kind = UmlActivityNodeKind.ACTION
            val id = nodeIdByEmf[node] ?: freshId(explicitXmiId(node) ?: "$activityId.node.${node.name ?: kind.name.lowercase()}")
            nodeIdByEmf[node] = id
            // UML-0089: an opaque action keeps its pins in inputValue/outputValue, a call behavior action in argument/result
            // (also when it is imported as a plain action because it has no activity behavior).
            val pins =
                if (node is org.eclipse.uml2.uml.OpaqueAction ||
                    node is org.eclipse.uml2.uml.CallBehaviorAction ||
                    (
                        node is org.eclipse.uml2.uml.Action &&
                            (
                                isSimpleEmfAction(node) ||
                                    isVariableEmfAction(node) ||
                                    kind.isStructuralFeatureAction ||
                                    kind.isAssociationAction
                            )
                    )
                ) {
                    convertPins(
                        node = node,
                        nodeId = id,
                        pinIdByEmf = pinIdByEmf,
                        pinOwnerByEmf = pinOwnerByEmf,
                        freshId = ::freshId,
                        decorate = { emfPin, imported ->
                            when (emfPin) {
                                is org.eclipse.uml2.uml.ValuePin -> {
                                    val text = valueSpecificationText(emfPin.value)
                                    if (text != null && text.length > UmlActivityNode.MAX_EVENT_TEXT_CHARS) {
                                        logger.warn {
                                            "Value of pin '${imported.id.take(
                                                MAX_LOG_ID,
                                            )}' is longer than ${UmlActivityNode.MAX_EVENT_TEXT_CHARS} characters and was shortened"
                                        }
                                    }
                                    imported.copy(valueText = (text ?: "").take(UmlActivityNode.MAX_EVENT_TEXT_CHARS))
                                }
                                is org.eclipse.uml2.uml.ActionInputPin -> {
                                    val owned = emfPin.fromAction?.takeIf { !it.eIsProxy() }
                                    val depth = (fromDepth[node] ?: 0) + 1
                                    if (owned == null ||
                                        owned in nodeIdByEmf ||
                                        owned in fromDepth ||
                                        depth > dev.kuml.uml.UmlPin.MAX_FROM_ACTION_DEPTH
                                    ) {
                                        logger.warn {
                                            "Action input pin '${imported.id.take(
                                                MAX_LOG_ID,
                                            )}' has no usable fromAction (missing, repeated or deeper than ${dev.kuml.uml.UmlPin.MAX_FROM_ACTION_DEPTH}); imported as a plain pin"
                                        }
                                        imported
                                    } else {
                                        val ownedId = freshId(explicitXmiId(owned) ?: "${imported.id}.from")
                                        nodeIdByEmf[owned] = ownedId
                                        fromDepth[owned] = depth
                                        work.addLast(Triple(owned, null, 0))
                                        imported.copy(fromActionId = ownedId)
                                    }
                                }
                                else -> imported
                            }
                        },
                    )
                } else {
                    emptyList()
                }
            // Wave D6: the association and the end data of an association action. An association that cannot be named leaves
            // `associationName` null (validation reports it); qualifier values are not supported and dropped with a warning.
            val emfAssociation =
                (node as? org.eclipse.uml2.uml.ClearAssociationAction)?.association?.takeIf { !it.eIsProxy() }
                    ?: (node as? org.eclipse.uml2.uml.LinkAction)
                        ?.endData
                        ?.firstNotNullOfOrNull { it.end?.takeIf { e -> !e.eIsProxy() }?.association }
            val associationName = emfAssociation?.name?.takeIf { it.isNotBlank() }?.take(MAX_TYPE_NAME)
            val linkEnds = if (kind.isAssociationAction) importLinkEnds(node = node, pinIdByEmf = pinIdByEmf) else emptyList()
            nodes +=
                UmlActivityNode(
                    id = id,
                    name = (node.name ?: "").take(MAX_TYPE_NAME),
                    kind = kind,
                    pins = pins,
                    calledActivityId = calledActivityId,
                    signalName =
                        eventText.takeIf { kind == UmlActivityNodeKind.SEND_SIGNAL || kind == UmlActivityNodeKind.ACCEPT_EVENT }
                            ?: simple.takeIf { kind == UmlActivityNodeKind.BROADCAST_SIGNAL },
                    timeExpression = eventText.takeIf { kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT },
                    isStructured = isStructured,
                    isAssured = (node as? org.eclipse.uml2.uml.ConditionalNode)?.isAssured ?: false,
                    isDeterminate = (node as? org.eclipse.uml2.uml.ConditionalNode)?.isDeterminate ?: false,
                    isTestedFirst = (node as? org.eclipse.uml2.uml.LoopNode)?.isTestedFirst ?: false,
                    parentNodeId = parentNodeId,
                    classifierName = simple.takeIf { kind == UmlActivityNodeKind.CREATE_OBJECT },
                    valueText = simple.takeIf { kind == UmlActivityNodeKind.VALUE_SPECIFICATION },
                    isDestroyLinks =
                        kind == UmlActivityNodeKind.DESTROY_OBJECT && (node as org.eclipse.uml2.uml.DestroyObjectAction).isDestroyLinks,
                    isDestroyOwnedObjects =
                        kind == UmlActivityNodeKind.DESTROY_OBJECT &&
                            (node as org.eclipse.uml2.uml.DestroyObjectAction).isDestroyOwnedObjects,
                    variableId = variableId.takeIf { kind.isVariableAction },
                    isReplaceAll =
                        kind == UmlActivityNodeKind.ADD_VARIABLE_VALUE &&
                            (node as org.eclipse.uml2.uml.AddVariableValueAction).isReplaceAll ||
                            kind == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE &&
                            (node as org.eclipse.uml2.uml.AddStructuralFeatureValueAction).isReplaceAll,
                    isRemoveDuplicates =
                        kind == UmlActivityNodeKind.REMOVE_VARIABLE_VALUE &&
                            (node as org.eclipse.uml2.uml.RemoveVariableValueAction).isRemoveDuplicates ||
                            kind == UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE &&
                            (node as org.eclipse.uml2.uml.RemoveStructuralFeatureValueAction).isRemoveDuplicates,
                    featuringClassifierName = featureOwner?.take(MAX_TYPE_NAME).takeIf { kind.isStructuralFeatureAction },
                    structuralFeatureName = featureName?.take(MAX_TYPE_NAME).takeIf { kind.isStructuralFeatureAction },
                    associationName = associationName.takeIf { kind.isAssociationAction },
                    linkEnds = linkEnds,
                )
            if (node is org.eclipse.uml2.uml.ExpansionRegion) {
                val expansionNodes =
                    convertExpansionNodes(region = node, regionId = id, expansionByEmf = expansionByEmf, freshId = ::freshId)
                nodes[nodes.lastIndex] =
                    nodes.last().copy(expansionMode = importExpansionMode(node), expansionNodes = expansionNodes)
            }
            if (isStructured && node is org.eclipse.uml2.uml.StructuredActivityNode) {
                importedStructures += node
                if (depth + 1 > UmlActivityNode.MAX_STRUCTURE_DEPTH) {
                    tooDeepChildren += node.nodes.size
                } else {
                    node.nodes
                        .filterNot { it.eIsProxy() }
                        .asReversed()
                        .forEach { work.addLast(Triple(it, id, depth + 1)) }
                }
            }
        }
        if (skippedNodes > 0) {
            logger.warn {
                "Skipped $skippedNodes node(s) of activity '${activityId.take(
                    MAX_LOG_ID,
                )}' of a kind that is not supported (UML-0090: conditional, loop and sequence nodes)" +
                    if (skippedChildren > 0) "; $skippedChildren child node(s) inside were not imported" else ""
            }
        }
        if (tooDeepChildren > 0) {
            logger.warn {
                "Activity '${activityId.take(MAX_LOG_ID)}': $tooDeepChildren node(s) nested deeper than " +
                    "${UmlActivityNode.MAX_STRUCTURE_DEPTH} levels in structured nodes were not imported"
            }
        }
        val edges = mutableListOf<dev.kuml.uml.UmlActivityEdge>()
        val edgeIdByEmf = IdentityHashMap<org.eclipse.uml2.uml.ActivityEdge, String>()
        val edgeSources = IdentityHashMap<org.eclipse.uml2.uml.ActivityEdge, Boolean>()
        val allEmfEdges = mutableListOf<org.eclipse.uml2.uml.ActivityEdge>()
        for (candidate in emf.edges + importedStructures.flatMap { it.edges }) {
            if (!candidate.eIsProxy() && edgeSources.put(candidate, true) == null) allEmfEdges += candidate
        }
        for (edge in allEmfEdges) {
            if (edges.size >= UmlActivity.MAX_EDGES) {
                logger.warn {
                    "Activity '${activityId.take(
                        MAX_LOG_ID,
                    )}' has more than ${UmlActivity.MAX_EDGES} edges; the rest were skipped"
                }
                break
            }
            if (edge !is org.eclipse.uml2.uml.ControlFlow && edge !is org.eclipse.uml2.uml.ObjectFlow) {
                logger.warn { "Skipping an edge of '${activityId.take(MAX_LOG_ID)}' that is neither a control nor an object flow" }
                continue
            }
            val source =
                expansionByEmf[edge.source]
                    ?: edgeEnd(end = edge.source, nodeIdByEmf = nodeIdByEmf, pinIdByEmf = pinIdByEmf, pinOwnerByEmf = pinOwnerByEmf)
            val target =
                expansionByEmf[edge.target]
                    ?: edgeEnd(end = edge.target, nodeIdByEmf = nodeIdByEmf, pinIdByEmf = pinIdByEmf, pinOwnerByEmf = pinOwnerByEmf)
            if (source == null || target == null) {
                logger.warn { "Skipping an edge of '${activityId.take(MAX_LOG_ID)}': its source or target is not an imported node or pin" }
                continue
            }
            val guard =
                ((edge.guard as? org.eclipse.uml2.uml.OpaqueExpression)?.bodies?.firstOrNull() ?: edge.guard?.stringValue())
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.take(MAX_TYPE_NAME)
            val edgeId = freshId(explicitXmiId(edge) ?: "$activityId.edge.${edges.size + 1}")
            edgeIdByEmf[edge] = edgeId
            edges +=
                dev.kuml.uml.UmlActivityEdge(
                    id = edgeId,
                    sourceId = source.first,
                    targetId = target.first,
                    guard = guard,
                    isObjectFlow = edge is org.eclipse.uml2.uml.ObjectFlow,
                    sourcePinId = source.second,
                    targetPinId = target.second,
                    weight = importWeight(edge = edge, activityId = activityId),
                )
        }
        val partitions =
            importPartitions(
                emf = emf,
                activityId = activityId,
                nodes = nodes,
                nodeIdByEmf = nodeIdByEmf,
                edgeIdByEmf = edgeIdByEmf,
                freshId = ::freshId,
            )
        val regions =
            importRegions(
                emf = emf,
                activityId = activityId,
                nodes = nodes,
                nodeIdByEmf = nodeIdByEmf,
                edgeIdByEmf = edgeIdByEmf,
                freshId = ::freshId,
            )
        val handlers =
            importExceptionHandlers(
                nodes = nodes,
                nodeIdByEmf = nodeIdByEmf,
                pinIdByEmf = pinIdByEmf,
                activityId = activityId,
                freshId = ::freshId,
            )
        val activity =
            UmlActivity(
                id = activityId,
                name = (emf.name ?: "Unnamed").take(MAX_TYPE_NAME),
                visibility = convertVisibility(emf),
                parameters = parameters.map { it.second },
                partitions = partitions,
                regions = regions,
                exceptionHandlers = handlers,
                variables = variables.map { it.second },
            )
        assignInoutRoles(parameters = parameters.map { it.second }, nodes = nodes, edges = edges)
        return listOf<KumlElement>(activity) + nodes + edges
    }

    /**
     * UML-0082: the partitions of [emf] (at most [UmlActivity.MAX_PARTITIONS]) and, written back into [nodes], the
     * membership of every node that is one of the imported nodes of this activity. The partition owns the membership in
     * XMI (`ActivityPartition.node`). Sub-partitions are read in preorder, at most [MAX_IMPORT_PARTITION_DEPTH] levels
     * deep (validation reports more than the metamodel allows). `edge`, `represents` and the dimension/external flags are
     * read too (UML-0090); neither an edge nor a `represents` reference is ever resolved if it points outside the file.
     * A member that was not imported (for example a loop node or an expansion node) is dropped.
     */
    private fun importPartitions(
        emf: org.eclipse.uml2.uml.Activity,
        activityId: String,
        nodes: MutableList<UmlActivityNode>,
        nodeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, String>,
        edgeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityEdge, String>,
        freshId: (String) -> String,
    ): List<dev.kuml.uml.UmlActivityPartition> {
        val members = HashMap<String, MutableList<String>>()
        var unresolved = 0
        var unresolvedEdges = 0
        var truncatedEdges = false
        var externalRepresents = 0
        var tooDeep = false
        var tooMany = false
        val result = mutableListOf<dev.kuml.uml.UmlActivityPartition>()
        // UML-0090: iterative preorder over the sub-partitions; (partition, ID of its super partition, depth).
        val stack = ArrayDeque<Triple<org.eclipse.uml2.uml.ActivityPartition, String?, Int>>()
        val visited = IdentityHashMap<org.eclipse.uml2.uml.ActivityPartition, Boolean>()

        fun push(
            partitions: List<org.eclipse.uml2.uml.ActivityPartition>,
            superId: String?,
            depth: Int,
        ) {
            if (partitions.size > UmlActivity.MAX_PARTITIONS) tooMany = true
            for (p in partitions.take(UmlActivity.MAX_PARTITIONS).asReversed()) stack.addLast(Triple(p, superId, depth))
        }
        push(partitions = emf.partitions.filter { !it.eIsProxy() && it.superPartition == null }, superId = null, depth = 0)
        while (stack.isNotEmpty()) {
            val (p, superId, depth) = stack.removeLast()
            if (visited.put(p, true) != null) continue
            if (result.size >= UmlActivity.MAX_PARTITIONS) {
                tooMany = true
                break
            }
            val name = (p.name ?: "Partition").take(dev.kuml.uml.UmlActivityPartition.MAX_NAME_CHARS)
            val id = freshId(explicitXmiId(p) ?: "$activityId.partition.$name")
            // UML-0090: `basicList` and `eGet(..., false)` return proxies as they are; resolving one would load whatever
            // file or URL the foreign XMI names.
            val edgeIds = LinkedHashSet<String>()

            @Suppress("UNCHECKED_CAST")
            val rawEdges = (p.edges as org.eclipse.emf.ecore.util.InternalEList<org.eclipse.uml2.uml.ActivityEdge>).basicList()
            for (edge in rawEdges) {
                val edgeId = if (edge.eIsProxy()) null else edgeIdByEmf[edge]
                if (edgeId == null) {
                    unresolvedEdges++
                } else if (edgeIds.size < dev.kuml.uml.UmlActivityPartition.MAX_EDGES_PER_PARTITION) {
                    edgeIds += edgeId
                } else if (edgeId !in edgeIds) {
                    truncatedEdges = true
                }
            }
            val represented = p.eGet(UMLPackage.Literals.ACTIVITY_PARTITION__REPRESENTS, false) as? EObject
            var representsId: String? = null
            if (represented != null) {
                if (represented.eIsProxy()) {
                    externalRepresents++
                } else {
                    representsId = representedIdOf(element = represented, nodeIdByEmf = nodeIdByEmf)
                }
            }
            result +=
                dev.kuml.uml.UmlActivityPartition(
                    id = id,
                    name = name,
                    superPartitionId = superId,
                    isDimension = p.isDimension,
                    isExternal = p.isExternal,
                    representsId = representsId,
                    edgeIds = edgeIds.toList(),
                )
            val children = p.subpartitions.filterNot { it.eIsProxy() }
            if (depth >= MAX_IMPORT_PARTITION_DEPTH) {
                if (children.isNotEmpty()) tooDeep = true
            } else {
                push(partitions = children, superId = id, depth = depth + 1)
            }
            for (member in p.nodes.filterNot { it.eIsProxy() }.take(UmlActivity.MAX_NODES)) {
                val nodeId = nodeIdByEmf[member]
                if (nodeId == null) {
                    unresolved++
                } else {
                    members.getOrPut(nodeId) { mutableListOf() } += id
                }
            }
        }
        if (unresolvedEdges > 0) {
            logger.warn {
                "$unresolvedEdges partition edge(s) of activity '${activityId.take(MAX_LOG_ID)}' are not imported edges and were dropped"
            }
        }
        if (truncatedEdges) {
            logger.warn {
                "Partitions of activity '${activityId.take(MAX_LOG_ID)}' have more than " +
                    "${dev.kuml.uml.UmlActivityPartition.MAX_EDGES_PER_PARTITION} edges; the rest were skipped"
            }
        }
        if (externalRepresents > 0) {
            logger.warn {
                "$externalRepresents partition(s) of activity '${activityId.take(MAX_LOG_ID)}' represent an element outside " +
                    "the file; left out"
            }
        }
        if (unresolved > 0) {
            logger.warn {
                "$unresolved partition member(s) of activity '${activityId.take(MAX_LOG_ID)}' are not imported nodes and were dropped"
            }
        }
        if (members.isNotEmpty()) {
            for (i in nodes.indices) {
                val ids = members[nodes[i].id] ?: continue
                nodes[i] = nodes[i].copy(partitionIds = ids.distinct().take(UmlActivityNode.MAX_PARTITIONS_PER_NODE))
            }
        }
        if (tooMany) {
            logger.warn {
                "Activity '${activityId.take(MAX_LOG_ID)}' has more than ${UmlActivity.MAX_PARTITIONS} partitions; the rest were skipped"
            }
        }
        if (tooDeep) {
            logger.warn {
                "Sub-partitions of activity '${activityId.take(MAX_LOG_ID)}' below level $MAX_IMPORT_PARTITION_DEPTH were skipped"
            }
        }
        return result
    }

    /**
     * Wave D1: the exception handlers of the imported executable nodes, in the order of [nodes] (so the result does not
     * depend on hash order). A handler whose body or input pin was not imported, or that has no usable exception type, is
     * dropped with one warning. At most [dev.kuml.uml.UmlExceptionHandler.MAX_PER_ACTIVITY] handlers.
     */
    private fun importExceptionHandlers(
        nodes: List<UmlActivityNode>,
        nodeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, String>,
        pinIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.Pin, String>,
        activityId: String,
        freshId: (String) -> String,
    ): List<dev.kuml.uml.UmlExceptionHandler> {
        val emfById = HashMap<String, org.eclipse.uml2.uml.ActivityNode>()
        for ((emfNode, id) in nodeIdByEmf) emfById[id] = emfNode
        val limit = dev.kuml.uml.UmlExceptionHandler.MAX_PER_ACTIVITY
        val result = mutableListOf<dev.kuml.uml.UmlExceptionHandler>()
        var dropped = 0
        for (node in nodes) {
            val emfNode = emfById[node.id] as? org.eclipse.uml2.uml.ExecutableNode ?: continue
            for (h in emfNode.handlers.filterNot { it.eIsProxy() }) {
                val bodyId = h.handlerBody?.takeIf { !it.eIsProxy() }?.let { nodeIdByEmf[it] }
                val pinId = (h.exceptionInput as? org.eclipse.uml2.uml.Pin)?.takeIf { !it.eIsProxy() }?.let { pinIdByEmf[it] }
                val types =
                    h.exceptionTypes
                        .filterNot { it.eIsProxy() }
                        .mapNotNull { it.name?.takeIf(String::isNotBlank)?.take(dev.kuml.uml.UmlExceptionHandler.MAX_TYPE_NAME_CHARS) }
                        .distinct()
                        .take(dev.kuml.uml.UmlExceptionHandler.MAX_EXCEPTION_TYPES)
                if (bodyId == null || pinId == null || types.isEmpty() || result.size >= limit) {
                    dropped++
                    continue
                }
                result +=
                    dev.kuml.uml.UmlExceptionHandler(
                        id = freshId(explicitXmiId(h) ?: "$activityId.handler.${node.id}->$bodyId"),
                        protectedNodeId = node.id,
                        handlerBodyId = bodyId,
                        exceptionInputPinId = pinId,
                        exceptionTypes = types,
                    )
            }
        }
        if (dropped > 0) {
            logger.warn { "$dropped exception handler(s) of activity '${activityId.take(MAX_LOG_ID)}' are not importable and were dropped" }
        }
        return result
    }

    /**
     * UML-0090: the interruptible regions of [emf] (at most [UmlActivity.MAX_REGIONS]), written back into [nodes] as
     * `regionIds`, with their interrupting edges. The region owns the membership in XMI. Members that were not imported are
     * dropped with one warning; interrupting edges that were not imported are dropped.
     */
    private fun importRegions(
        emf: org.eclipse.uml2.uml.Activity,
        activityId: String,
        nodes: MutableList<UmlActivityNode>,
        nodeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, String>,
        edgeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityEdge, String>,
        freshId: (String) -> String,
    ): List<dev.kuml.uml.UmlInterruptibleRegion> {
        val emfRegions =
            emf.ownedGroups
                .filterIsInstance<org.eclipse.uml2.uml.InterruptibleActivityRegion>()
                .filterNot { it.eIsProxy() }
        if (emfRegions.size > UmlActivity.MAX_REGIONS) {
            logger.warn {
                "Activity '${activityId.take(MAX_LOG_ID)}' has more than ${UmlActivity.MAX_REGIONS} regions; the rest were skipped"
            }
        }
        val members = HashMap<String, MutableList<String>>()
        var unresolved = 0
        var unresolvedEdges = 0
        val result = mutableListOf<dev.kuml.uml.UmlInterruptibleRegion>()
        for (r in emfRegions.take(UmlActivity.MAX_REGIONS)) {
            val name = (r.name ?: "Region").take(dev.kuml.uml.UmlInterruptibleRegion.MAX_NAME_CHARS)
            val id = freshId(explicitXmiId(r) ?: "$activityId.region.$name")
            val interrupting = mutableListOf<String>()
            for (e in r.interruptingEdges.filterNot { it.eIsProxy() }.take(dev.kuml.uml.UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES)) {
                val edgeId = edgeIdByEmf[e]
                if (edgeId == null) unresolvedEdges++ else interrupting += edgeId
            }
            result += dev.kuml.uml.UmlInterruptibleRegion(id = id, name = name, interruptingEdgeIds = interrupting.distinct())
            for (member in r.nodes.filterNot { it.eIsProxy() }.take(UmlActivity.MAX_NODES)) {
                val nodeId = nodeIdByEmf[member]
                if (nodeId == null) {
                    unresolved++
                } else {
                    members.getOrPut(nodeId) { mutableListOf() } += id
                }
            }
        }
        if (unresolved > 0) {
            logger.warn {
                "$unresolved region member(s) of activity '${activityId.take(MAX_LOG_ID)}' are not imported nodes and were dropped"
            }
        }
        if (unresolvedEdges > 0) {
            logger.warn {
                "$unresolvedEdges interrupting edge(s) of activity '${activityId.take(MAX_LOG_ID)}' are not imported edges and were dropped"
            }
        }
        if (members.isNotEmpty()) {
            for (i in nodes.indices) {
                val ids = members[nodes[i].id] ?: continue
                nodes[i] = nodes[i].copy(regionIds = ids.distinct().take(UmlActivityNode.MAX_REGIONS_PER_NODE))
            }
        }
        return result
    }

    /**
     * UML-0082: the weight of [edge] as text (`*` or a positive integer up to [dev.kuml.uml.UmlActivityEdge.MAX_WEIGHT]),
     * or `null` if the edge has none or the value is outside that grammar (then a warning, no raw text).
     */
    private fun importWeight(
        edge: org.eclipse.uml2.uml.ActivityEdge,
        activityId: String,
    ): String? {
        val spec = edge.weight?.takeIf { !it.eIsProxy() } ?: return null
        val text =
            when (spec) {
                is org.eclipse.uml2.uml.LiteralUnlimitedNatural ->
                    if (spec.value <
                        0
                    ) {
                        dev.kuml.uml.UmlActivityEdge.WEIGHT_ALL
                    } else {
                        spec.value.toString()
                    }
                is org.eclipse.uml2.uml.LiteralInteger -> spec.value.toString()
                is org.eclipse.uml2.uml.OpaqueExpression -> spec.bodies.firstOrNull()?.trim()
                else -> null
            }
        if (text != null &&
            dev.kuml.uml.UmlActivityEdge
                .isValidWeight(text)
        ) {
            return text
        }
        logger.warn { "Ignoring an edge weight of activity '${activityId.take(MAX_LOG_ID)}' that is not '*' or a positive integer" }
        return null
    }

    /**
     * UML-0078: XMI has no role for a parameter node. For an `INOUT` parameter shown by two or more nodes the first two
     * get a role: a node with only outgoing edges is the input, one with only incoming edges the output, otherwise the
     * document order decides (first input, second output; a heuristic). Further nodes and all nodes of other parameters
     * keep no role, so existing round trips stay unchanged and `E043` reports a third node.
     */
    private fun assignInoutRoles(
        parameters: List<dev.kuml.uml.UmlParameter>,
        nodes: MutableList<UmlActivityNode>,
        edges: List<dev.kuml.uml.UmlActivityEdge>,
    ) {
        for (parameter in parameters.filter { it.direction == dev.kuml.uml.ParameterDirection.INOUT }) {
            val indices =
                nodes.indices.filter {
                    nodes[it].kind == UmlActivityNodeKind.ACTIVITY_PARAMETER &&
                        nodes[it].parameterId == parameter.id
                }
            if (indices.size < 2) continue
            val (a, b) = indices[0] to indices[1]

            fun derived(node: UmlActivityNode): UmlParameterNodeRole? {
                val outgoing = edges.any { it.sourceId == node.id }
                val incoming = edges.any { it.targetId == node.id }
                return when {
                    outgoing && !incoming -> UmlParameterNodeRole.INPUT
                    incoming && !outgoing -> UmlParameterNodeRole.OUTPUT
                    else -> null
                }
            }

            fun opposite(role: UmlParameterNodeRole) =
                if (role == UmlParameterNodeRole.INPUT) UmlParameterNodeRole.OUTPUT else UmlParameterNodeRole.INPUT
            val roleA = derived(nodes[a])
            val roleB = derived(nodes[b])
            val (finalA, finalB) =
                when {
                    roleA != null && roleB != null && roleA != roleB -> roleA to roleB
                    roleA != null && roleB == null -> roleA to opposite(roleA)
                    roleA == null && roleB != null -> opposite(roleB) to roleB
                    else -> UmlParameterNodeRole.INPUT to UmlParameterNodeRole.OUTPUT
                }
            nodes[a] = nodes[a].copy(parameterRole = finalA)
            nodes[b] = nodes[b].copy(parameterRole = finalB)
        }
    }

    /**
     * The node kind of a foreign node, or `null` for a kind kUML does not model (the other structured kinds, UML-0090).
     * A plain `uml:StructuredActivityNode` (exact class) and a `uml:ExpansionRegion` are actions with `isStructured`.
     */
    private fun activityNodeKind(node: org.eclipse.uml2.uml.ActivityNode): UmlActivityNodeKind? =
        when (node) {
            // Wave D7: the exact classes first; each extends StructuredActivityNode.
            is org.eclipse.uml2.uml.ConditionalNode ->
                if (node.eClass() ==
                    org.eclipse.uml2.uml.UMLPackage.Literals.CONDITIONAL_NODE
                ) {
                    UmlActivityNodeKind.CONDITIONAL_NODE
                } else {
                    null
                }
            is org.eclipse.uml2.uml.LoopNode ->
                if (node.eClass() == org.eclipse.uml2.uml.UMLPackage.Literals.LOOP_NODE) UmlActivityNodeKind.LOOP_NODE else null
            is org.eclipse.uml2.uml.SequenceNode ->
                if (node.eClass() == org.eclipse.uml2.uml.UMLPackage.Literals.SEQUENCE_NODE) UmlActivityNodeKind.SEQUENCE_NODE else null
            is org.eclipse.uml2.uml.StructuredActivityNode ->
                if (isImportedStructure(node)) UmlActivityNodeKind.ACTION else null
            // Before `Action`: a call behavior action is an action too (UML-0083).
            is org.eclipse.uml2.uml.CallBehaviorAction -> UmlActivityNodeKind.CALL_BEHAVIOR
            // Wave 79: send signal and accept event actions; an accept call action stays a plain action.
            is org.eclipse.uml2.uml.SendSignalAction -> UmlActivityNodeKind.SEND_SIGNAL
            is org.eclipse.uml2.uml.AcceptCallAction -> UmlActivityNodeKind.ACTION
            // Wave D3: the six simple actions.
            is org.eclipse.uml2.uml.CreateObjectAction -> UmlActivityNodeKind.CREATE_OBJECT
            is org.eclipse.uml2.uml.DestroyObjectAction -> UmlActivityNodeKind.DESTROY_OBJECT
            is org.eclipse.uml2.uml.ReadSelfAction -> UmlActivityNodeKind.READ_SELF
            is org.eclipse.uml2.uml.ValueSpecificationAction -> UmlActivityNodeKind.VALUE_SPECIFICATION
            is org.eclipse.uml2.uml.RaiseExceptionAction -> UmlActivityNodeKind.RAISE_EXCEPTION
            is org.eclipse.uml2.uml.BroadcastSignalAction -> UmlActivityNodeKind.BROADCAST_SIGNAL
            // Wave D4: the four variable actions.
            is org.eclipse.uml2.uml.ReadVariableAction -> UmlActivityNodeKind.READ_VARIABLE
            is org.eclipse.uml2.uml.AddVariableValueAction -> UmlActivityNodeKind.ADD_VARIABLE_VALUE
            is org.eclipse.uml2.uml.RemoveVariableValueAction -> UmlActivityNodeKind.REMOVE_VARIABLE_VALUE
            is org.eclipse.uml2.uml.ClearVariableAction -> UmlActivityNodeKind.CLEAR_VARIABLE
            // Wave D5: the four structural feature actions; the abstract write action and any other subclass stay plain actions.
            is org.eclipse.uml2.uml.ReadStructuralFeatureAction -> UmlActivityNodeKind.READ_STRUCTURAL_FEATURE
            is org.eclipse.uml2.uml.ClearStructuralFeatureAction -> UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE
            is org.eclipse.uml2.uml.AddStructuralFeatureValueAction -> UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE
            is org.eclipse.uml2.uml.RemoveStructuralFeatureValueAction -> UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE
            // Wave D6: the three link actions and the clear association action; the abstract write link action stays a plain action.
            is org.eclipse.uml2.uml.ReadLinkAction -> UmlActivityNodeKind.READ_LINK
            is org.eclipse.uml2.uml.CreateLinkAction -> UmlActivityNodeKind.CREATE_LINK
            is org.eclipse.uml2.uml.DestroyLinkAction -> UmlActivityNodeKind.DESTROY_LINK
            is org.eclipse.uml2.uml.ClearAssociationAction -> UmlActivityNodeKind.CLEAR_ASSOCIATION
            is org.eclipse.uml2.uml.AcceptEventAction ->
                if (node.triggers.firstOrNull()?.event is org.eclipse.uml2.uml.TimeEvent) {
                    UmlActivityNodeKind.ACCEPT_TIME_EVENT
                } else {
                    UmlActivityNodeKind.ACCEPT_EVENT
                }
            is org.eclipse.uml2.uml.Action -> UmlActivityNodeKind.ACTION
            is org.eclipse.uml2.uml.InitialNode -> UmlActivityNodeKind.INITIAL
            is org.eclipse.uml2.uml.ActivityFinalNode -> UmlActivityNodeKind.ACTIVITY_FINAL
            is org.eclipse.uml2.uml.FlowFinalNode -> UmlActivityNodeKind.FLOW_FINAL
            is org.eclipse.uml2.uml.DecisionNode -> UmlActivityNodeKind.DECISION
            is org.eclipse.uml2.uml.MergeNode -> UmlActivityNodeKind.MERGE
            is org.eclipse.uml2.uml.ForkNode -> UmlActivityNodeKind.FORK
            is org.eclipse.uml2.uml.JoinNode -> UmlActivityNodeKind.JOIN
            // A DataStoreNode is a CentralBufferNode in the EMF type hierarchy: test it first.
            is org.eclipse.uml2.uml.DataStoreNode -> UmlActivityNodeKind.DATA_STORE
            is org.eclipse.uml2.uml.CentralBufferNode -> UmlActivityNodeKind.OBJECT
            else -> null
        }

    /**
     * Wave 79: the signal name of a send signal action, or the signal name or time expression text of the first trigger
     * of an accept event action, capped at [UmlActivityNode.MAX_EVENT_TEXT_CHARS]; `null` when there is none.
     */
    private fun eventActionText(node: org.eclipse.uml2.uml.ActivityNode): String? {
        val text =
            when (node) {
                is org.eclipse.uml2.uml.SendSignalAction -> node.signal?.takeIf { !it.eIsProxy() }?.name
                is org.eclipse.uml2.uml.AcceptCallAction -> null
                is org.eclipse.uml2.uml.AcceptEventAction ->
                    when (
                        val event =
                            node.triggers
                                .firstOrNull()
                                ?.event
                                ?.takeIf { !it.eIsProxy() }
                    ) {
                        is org.eclipse.uml2.uml.SignalEvent -> event.signal?.takeIf { !it.eIsProxy() }?.name ?: event.name
                        is org.eclipse.uml2.uml.TimeEvent -> event.`when`?.expr?.stringValue()
                        else -> null
                    }
                else -> null
            }
        return text?.trim()?.takeIf { it.isNotEmpty() }?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
    }

    private fun isVariableEmfAction(node: org.eclipse.uml2.uml.ActivityNode): Boolean =
        node is org.eclipse.uml2.uml.ReadVariableAction ||
            node is org.eclipse.uml2.uml.AddVariableValueAction ||
            node is org.eclipse.uml2.uml.RemoveVariableValueAction ||
            node is org.eclipse.uml2.uml.ClearVariableAction

    /** Wave D4: the variables of [emf] (at most [UmlActivity.MAX_VARIABLES]) with their EMF counterparts. */
    private fun importVariables(
        emf: org.eclipse.uml2.uml.Activity,
        activityId: String,
    ): List<Pair<org.eclipse.uml2.uml.Variable, dev.kuml.uml.UmlVariable>> {
        val all = emf.variables.filterNot { it.eIsProxy() }
        if (all.size > UmlActivity.MAX_VARIABLES) {
            logger.warn {
                "Activity '${activityId.take(MAX_LOG_ID)}' has more than ${UmlActivity.MAX_VARIABLES} variables; the rest were skipped"
            }
        }
        val seen = HashSet<String>()
        return all.take(UmlActivity.MAX_VARIABLES).mapNotNull { v ->
            val name = (v.name ?: "").take(MAX_TYPE_NAME)
            val id = explicitXmiId(v) ?: "$activityId.var.$name"
            if (name.isBlank() || !seen.add(id)) return@mapNotNull null
            v to
                dev.kuml.uml.UmlVariable(
                    id = id,
                    name = name,
                    type = convertTypeRef(type = v.type, typed = v).name.takeIf { it.isNotEmpty() },
                    multiplicity = dev.kuml.uml.multiplicityLabel(multiplicity = convertMultiplicity(v), explicit = false),
                    isOrdered = v.isOrdered,
                    isUnique = v.isUnique,
                )
        }
    }

    private fun isSimpleEmfAction(node: org.eclipse.uml2.uml.ActivityNode): Boolean =
        node is org.eclipse.uml2.uml.CreateObjectAction ||
            node is org.eclipse.uml2.uml.DestroyObjectAction ||
            node is org.eclipse.uml2.uml.ReadSelfAction ||
            node is org.eclipse.uml2.uml.ValueSpecificationAction ||
            node is org.eclipse.uml2.uml.RaiseExceptionAction ||
            node is org.eclipse.uml2.uml.BroadcastSignalAction

    /**
     * Wave D3: the classifier name of a create object action, the string of a value specification action's literal, or
     * the signal name of a broadcast signal action, capped at [UmlActivityNode.MAX_EVENT_TEXT_CHARS]; `null` when none.
     */
    private fun simplePayload(node: org.eclipse.uml2.uml.ActivityNode): String? {
        val text =
            when (node) {
                is org.eclipse.uml2.uml.CreateObjectAction -> node.classifier?.takeIf { !it.eIsProxy() }?.name
                is org.eclipse.uml2.uml.ValueSpecificationAction -> node.value?.takeIf { !it.eIsProxy() }?.stringValue()
                is org.eclipse.uml2.uml.BroadcastSignalAction -> node.signal?.takeIf { !it.eIsProxy() }?.name
                else -> null
            }
        return text?.trim()?.takeIf { it.isNotEmpty() }?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
    }

    private fun isImportedStructure(node: org.eclipse.uml2.uml.ActivityNode): Boolean =
        node.eClass() == org.eclipse.uml2.uml.UMLPackage.Literals.STRUCTURED_ACTIVITY_NODE ||
            node.eClass() == org.eclipse.uml2.uml.UMLPackage.Literals.EXPANSION_REGION

    private fun importExpansionMode(region: org.eclipse.uml2.uml.ExpansionRegion): dev.kuml.uml.UmlExpansionKind =
        when (region.mode) {
            org.eclipse.uml2.uml.ExpansionKind.PARALLEL_LITERAL -> dev.kuml.uml.UmlExpansionKind.PARALLEL
            org.eclipse.uml2.uml.ExpansionKind.STREAM_LITERAL -> dev.kuml.uml.UmlExpansionKind.STREAM
            else -> dev.kuml.uml.UmlExpansionKind.ITERATIVE
        }

    /** UML-0090: `inputElement` / `outputElement` of a region, at most [dev.kuml.uml.UmlExpansionNode.MAX_EXPANSION_NODES]. */
    private fun convertExpansionNodes(
        region: org.eclipse.uml2.uml.ExpansionRegion,
        regionId: String,
        expansionByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, Pair<String, String>>,
        freshId: (String) -> String,
    ): List<dev.kuml.uml.UmlExpansionNode> {
        val limit = dev.kuml.uml.UmlExpansionNode.MAX_EXPANSION_NODES
        val all =
            region.inputElements.filterNot { it.eIsProxy() }.map { it to dev.kuml.uml.UmlPinDirection.IN } +
                region.outputElements.filterNot { it.eIsProxy() }.map { it to dev.kuml.uml.UmlPinDirection.OUT }
        if (all.size > limit) {
            logger.warn { "Expansion region '${regionId.take(MAX_LOG_ID)}' has more than $limit expansion nodes; the rest were skipped" }
        }
        val result = mutableListOf<dev.kuml.uml.UmlExpansionNode>()
        for ((emfExpansion, direction) in all) {
            if (result.size >= limit) break
            if (emfExpansion in expansionByEmf) continue
            val name = (emfExpansion.name ?: "").take(MAX_TYPE_NAME)
            val id = freshId(explicitXmiId(emfExpansion) ?: "$regionId.$name")
            expansionByEmf[emfExpansion] = regionId to id
            result +=
                dev.kuml.uml.UmlExpansionNode(
                    id = id,
                    name = name,
                    direction = direction,
                    type = convertTypeRef(type = emfExpansion.type, typed = emfExpansion).name.takeIf { it.isNotEmpty() },
                )
        }
        return result
    }

    /**
     * Wave D6: the end data of an imported link action as [dev.kuml.uml.UmlLinkEndData], at most
     * [dev.kuml.uml.UmlLinkEndData.MAX_PER_ACTION]. The end is named by its role, else by the name of its type; an end
     * that has neither is left out. Qualifier values are dropped with a warning. Pin IDs come from [pinIdByEmf], so the pins
     * must already be converted.
     */
    private fun importLinkEnds(
        node: org.eclipse.uml2.uml.ActivityNode,
        pinIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.Pin, String>,
    ): List<dev.kuml.uml.UmlLinkEndData> {
        val action = node as? org.eclipse.uml2.uml.LinkAction ?: return emptyList()
        val result = mutableListOf<dev.kuml.uml.UmlLinkEndData>()
        for (data in action.endData.filterNot { it.eIsProxy() }.take(dev.kuml.uml.UmlLinkEndData.MAX_PER_ACTION)) {
            val end = data.end?.takeIf { !it.eIsProxy() }
            val name = (end?.name?.takeIf { it.isNotBlank() } ?: end?.type?.name?.takeIf { it.isNotBlank() })?.take(MAX_TYPE_NAME)
            if (name == null) {
                logger.warn { "A link end data of a link action names no end; it was left out" }
                continue
            }
            if (data.qualifiers.isNotEmpty()) logger.warn { "Qualifier values of a link end data were left out: they are not supported" }
            result +=
                dev.kuml.uml.UmlLinkEndData(
                    endName = name,
                    valuePinId = data.value?.let { pinIdByEmf[it] },
                    positionPinId =
                        when (data) {
                            is org.eclipse.uml2.uml.LinkEndCreationData -> data.insertAt?.let { pinIdByEmf[it] }
                            is org.eclipse.uml2.uml.LinkEndDestructionData -> data.destroyAt?.let { pinIdByEmf[it] }
                            else -> null
                        },
                    isReplaceAll = (data as? org.eclipse.uml2.uml.LinkEndCreationData)?.isReplaceAll == true,
                    isDestroyDuplicates = (data as? org.eclipse.uml2.uml.LinkEndDestructionData)?.isDestroyDuplicates == true,
                )
        }
        return result
    }

    private fun convertPins(
        node: org.eclipse.uml2.uml.Action,
        nodeId: String,
        pinIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.Pin, String>,
        pinOwnerByEmf: IdentityHashMap<org.eclipse.uml2.uml.Pin, String>,
        freshId: (String) -> String,
        decorate: (org.eclipse.uml2.uml.Pin, dev.kuml.uml.UmlPin) -> dev.kuml.uml.UmlPin = { _, imported -> imported },
    ): List<dev.kuml.uml.UmlPin> {
        val inputs: List<org.eclipse.uml2.uml.Pin> =
            when (node) {
                is org.eclipse.uml2.uml.OpaqueAction -> node.inputValues
                is org.eclipse.uml2.uml.CallBehaviorAction -> node.arguments
                is org.eclipse.uml2.uml.DestroyObjectAction -> listOfNotNull(node.target)
                is org.eclipse.uml2.uml.RaiseExceptionAction -> listOfNotNull(node.exception)
                is org.eclipse.uml2.uml.BroadcastSignalAction -> node.arguments
                is org.eclipse.uml2.uml.AddVariableValueAction -> listOfNotNull(node.value, node.insertAt)
                is org.eclipse.uml2.uml.RemoveVariableValueAction -> listOfNotNull(node.value, node.removeAt)
                is org.eclipse.uml2.uml.ReadStructuralFeatureAction -> listOfNotNull(node.`object`)
                is org.eclipse.uml2.uml.ClearStructuralFeatureAction -> listOfNotNull(node.`object`)
                is org.eclipse.uml2.uml.AddStructuralFeatureValueAction -> listOfNotNull(node.`object`, node.value, node.insertAt)
                is org.eclipse.uml2.uml.RemoveStructuralFeatureValueAction -> listOfNotNull(node.`object`, node.value, node.removeAt)
                is org.eclipse.uml2.uml.LinkAction -> node.inputValues
                is org.eclipse.uml2.uml.ClearAssociationAction -> listOfNotNull(node.`object`)
                else -> emptyList()
            }
        val outputs: List<org.eclipse.uml2.uml.Pin> =
            when (node) {
                is org.eclipse.uml2.uml.OpaqueAction -> node.outputValues
                is org.eclipse.uml2.uml.CallBehaviorAction -> node.results
                is org.eclipse.uml2.uml.CreateObjectAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.ReadSelfAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.ValueSpecificationAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.ReadVariableAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.ReadStructuralFeatureAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.ClearStructuralFeatureAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.WriteStructuralFeatureAction -> listOfNotNull(node.result)
                is org.eclipse.uml2.uml.ReadLinkAction -> listOfNotNull(node.result)
                else -> emptyList()
            }
        val all =
            inputs.filterNot { it.eIsProxy() }.map { it to dev.kuml.uml.UmlPinDirection.IN } +
                outputs.filterNot { it.eIsProxy() }.map { it to dev.kuml.uml.UmlPinDirection.OUT }
        if (all.size > dev.kuml.uml.UmlPin.MAX_PER_ACTION) {
            logger.warn {
                "Action '${nodeId.take(
                    MAX_LOG_ID,
                )}' has more than ${dev.kuml.uml.UmlPin.MAX_PER_ACTION} pins; the rest were skipped"
            }
        }
        return all.take(dev.kuml.uml.UmlPin.MAX_PER_ACTION).map { (emfPin, direction) ->
            val id = freshId(explicitXmiId(emfPin) ?: "$nodeId.pin.${emfPin.name ?: "?"}")
            pinIdByEmf[emfPin] = id
            pinOwnerByEmf[emfPin] = nodeId
            val flags = pinFlags(emfPin)
            val built =
                dev.kuml.uml.UmlPin(
                    id = id,
                    name = (emfPin.name ?: "").take(MAX_TYPE_NAME),
                    direction = direction,
                    type = convertTypeRef(type = emfPin.type, typed = emfPin).name.takeIf { it.isNotEmpty() },
                    multiplicity = dev.kuml.uml.multiplicityLabel(multiplicity = convertMultiplicity(emfPin), explicit = false),
                    effect = flags.effect,
                    isException = flags.isException && direction == dev.kuml.uml.UmlPinDirection.OUT,
                    isStream = flags.isStream,
                )
            decorate(emfPin, built)
        }
    }

    /** The text of the value of a value pin: the first body of an opaque expression, `null` for a null literal, else the literal text. */
    private fun valueSpecificationText(value: org.eclipse.uml2.uml.ValueSpecification?): String? =
        when {
            value == null || value.eIsProxy() -> null
            value is org.eclipse.uml2.uml.OpaqueExpression -> value.bodies.firstOrNull()
            value is org.eclipse.uml2.uml.LiteralNull -> "null"
            else -> value.stringValue()
        }

    private class PinFlags(
        val effect: ParameterEffectKind?,
        val isStream: Boolean,
        val isException: Boolean,
    )

    /** The flags kept in a `kuml:pin-flags=` comment; unknown tokens are ignored. */
    private fun pinFlags(emfPin: org.eclipse.uml2.uml.Pin): PinFlags {
        val body =
            emfPin.ownedComments
                .firstNotNullOfOrNull { c -> c.body?.takeIf { it.startsWith(PIN_FLAGS_COMMENT_PREFIX) } }
                ?.removePrefix(PIN_FLAGS_COMMENT_PREFIX)
                ?.take(MAX_TYPE_NAME)
                .orEmpty()
        val tokens = body.split(';').map { it.trim() }
        val effect =
            tokens
                .firstOrNull { it.startsWith("effect=") }
                ?.removePrefix("effect=")
                ?.let { name -> ParameterEffectKind.entries.firstOrNull { it.name == name } }
        return PinFlags(effect = effect, isStream = "stream" in tokens, isException = "exception" in tokens)
    }

    /** Node id and pin id of an edge end; `null` if the end is missing or not imported. */
    private fun edgeEnd(
        end: org.eclipse.uml2.uml.ActivityNode?,
        nodeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, String>,
        pinIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.Pin, String>,
        pinOwnerByEmf: IdentityHashMap<org.eclipse.uml2.uml.Pin, String>,
    ): Pair<String, String?>? {
        if (end == null || end.eIsProxy()) return null
        if (end is org.eclipse.uml2.uml.Pin) {
            val pinId = pinIdByEmf[end] ?: return null
            val owner = pinOwnerByEmf[end] ?: return null
            return owner to pinId
        }
        val id = nodeIdByEmf[end] ?: return null
        return id to null
    }

    private fun convertParameterSet(
        emfOp: Operation,
        emfSet: org.eclipse.uml2.uml.ParameterSet,
    ): dev.kuml.uml.UmlParameterSet =
        dev.kuml.uml.UmlParameterSet(
            id = "${emfOp.name ?: "?"}.set-${emfSet.name ?: "?"}",
            name = emfSet.name ?: "unnamed",
            parameterIds = emfSet.parameters.filterNot { it.eIsProxy() }.map { "${emfOp.name ?: "?"}.${it.name ?: "?"}" },
            conditions =
                emfSet.conditions.mapNotNull { condition ->
                    (condition.specification as? org.eclipse.uml2.uml.OpaqueExpression)?.bodies?.firstOrNull()
                        ?: condition.specification?.stringValue()
                },
        )

    /** The kUML id of the element a partition `represents` (UML-0090), as the importer assigns it; `null` if it has none. */
    private fun representedIdOf(
        element: EObject,
        nodeIdByEmf: IdentityHashMap<org.eclipse.uml2.uml.ActivityNode, String>,
    ): String? =
        when {
            element is InstanceSpecification -> instanceIdByEmf[element]
            element is Property && element in partProperties -> partIdOf(element)
            element is Property && element.owner is org.eclipse.uml2.uml.Collaboration -> roleIdOf(element)
            element is Property -> featureIdOf(element)
            element is org.eclipse.uml2.uml.Operation -> featureIdOf(element)
            ImportIds.isIdentified(element) -> idOf(element)
            element is org.eclipse.uml2.uml.ActivityNode -> nodeIdByEmf[element] ?: explicitXmiId(element)
            else -> explicitXmiId(element)
        }

    private fun featureIdOf(feature: NamedElement): String = "${ownerIdOf(feature.owner)}.${feature.name ?: "?"}"

    private fun convertConcurrency(kind: org.eclipse.uml2.uml.CallConcurrencyKind?): CallConcurrencyKind =
        when (kind) {
            org.eclipse.uml2.uml.CallConcurrencyKind.GUARDED_LITERAL -> CallConcurrencyKind.GUARDED
            org.eclipse.uml2.uml.CallConcurrencyKind.CONCURRENT_LITERAL -> CallConcurrencyKind.CONCURRENT
            else -> CallConcurrencyKind.SEQUENTIAL
        }

    private fun convertEffect(kind: org.eclipse.uml2.uml.ParameterEffectKind?): ParameterEffectKind? =
        when (kind) {
            org.eclipse.uml2.uml.ParameterEffectKind.CREATE_LITERAL -> ParameterEffectKind.CREATE
            org.eclipse.uml2.uml.ParameterEffectKind.READ_LITERAL -> ParameterEffectKind.READ
            org.eclipse.uml2.uml.ParameterEffectKind.UPDATE_LITERAL -> ParameterEffectKind.UPDATE
            org.eclipse.uml2.uml.ParameterEffectKind.DELETE_LITERAL -> ParameterEffectKind.DELETE
            else -> null
        }

    private fun convertParameter(
        emfParam: Parameter,
        id: String = "${emfParam.operation?.name ?: "?"}.${emfParam.name ?: "?"}",
    ): UmlParameter =
        UmlParameter(
            id = id,
            name = emfParam.name ?: "unnamed",
            type = convertTypeRef(type = emfParam.type, typed = emfParam),
            direction = convertDirection(emfParam.direction),
            defaultValue = emfParam.default?.takeIf { it.isNotBlank() },
            multiplicity = convertMultiplicity(emfParam),
            isOrdered = emfParam.isOrdered,
            isUnique = emfParam.isUnique,
            effect = convertEffect(emfParam.effect),
            isException = emfParam.isException,
            isStream = emfParam.isStream,
        )

    // ── Relationship converters ────────────────────────────────────────────────

    public fun convertAssociation(emfAssoc: Association): UmlAssociation {
        // Older exports named the association `assoc::a-->b`, which broke the memberEnd references on load.
        val memberEnds = emfAssoc.memberEnds.ifEmpty { emfAssoc.ownedEnds }
        if (memberEnds.size < 2) {
            logger.warn { "Association '${idOf(emfAssoc).take(MAX_LOG_ID)}' has ${memberEnds.size} resolvable end(s)" }
        }
        val end0 = memberEnds.getOrNull(0)
        val end1 = memberEnds.getOrNull(1)
        // UML-0053: every member end is kept, an n-ary association has more than two.
        val ends =
            memberEnds.map { prop ->
                UmlAssociationEnd(
                    typeId = typeIdOf(prop.type),
                    role = prop.name?.takeIf { it.isNotBlank() },
                    multiplicity = convertMultiplicity(prop),
                    navigable = emfAssoc.navigableOwnedEnds.contains(prop) || prop.owner !is Association,
                    ownedByClassifier = prop.owner != null && prop.owner !is Association,
                    qualifiers = convertQualifiers(prop = prop, associationId = idOf(emfAssoc), position = memberEnds.indexOf(prop)),
                )
            }
        // Determine aggregation from the ends: first COMPOSITE or SHARED end wins
        val aggregation =
            listOfNotNull(end0, end1)
                .map { convertAggregation(it.aggregation) }
                .firstOrNull { it != AggregationKind.NONE } ?: AggregationKind.NONE
        return UmlAssociation(
            id = idOf(emfAssoc),
            name = emfAssoc.name?.takeIf { it.isNotBlank() },
            ends = ends,
            aggregation = aggregation,
        )
    }

    /**
     * UML-0051: the `ownedQualifier` of an end property, in file order. They are imported with the end and never as
     * attributes; a classifier-owned property that [isFullyCoveredByAssociationEnd] drops as attribute keeps them here.
     */
    private fun convertQualifiers(
        prop: Property,
        associationId: String,
        position: Int,
    ): List<UmlProperty> =
        prop.qualifiers.map { q ->
            val name = q.name ?: "unnamed"
            UmlProperty(
                id = explicitXmiId(q) ?: "$associationId-e$position-q-$name",
                name = name,
                type = convertTypeRef(type = q.type, typed = q),
            )
        }

    /** `null` if one of the two ends is missing or unnamed. */
    private fun convertRealization(
        realization: org.eclipse.uml2.uml.Realization,
        uniqueId: (String) -> String,
    ): dev.kuml.uml.UmlRealization? {
        val client =
            realization.clients
                .firstOrNull()
                ?.let { (it as? Type)?.let(::typeIdOf) ?: it.name }
                ?.takeIf { it.isNotBlank() } ?: return null
        val supplier =
            realization.suppliers
                .firstOrNull()
                ?.let { (it as? Type)?.let(::typeIdOf) ?: it.name }
                ?.takeIf { it.isNotBlank() }
                ?: return null
        return dev.kuml.uml.UmlRealization(
            id = uniqueId(explicitXmiId(realization) ?: "$client-realize-$supplier"),
            clientId = client,
            supplierId = supplier,
        )
    }

    /** `null` if one of the two ends is missing or unnamed. */
    private fun convertSubstitution(substitution: Substitution): UmlSubstitution? {
        val client = substitution.substitutingClassifier?.let { typeIdOf(it) }?.takeIf { it.isNotBlank() } ?: return null
        val supplier = substitution.contract?.let { typeIdOf(it) }?.takeIf { it.isNotBlank() } ?: return null
        return UmlSubstitution(id = "$client-sub-$supplier", clientId = client, supplierId = supplier)
    }

    public fun convertDependency(emfDep: Dependency): UmlDependency {
        // UML-0055: a «deploy» between instances.
        val clientInstance = (emfDep.clients.firstOrNull() as? InstanceSpecification)?.let { instanceIdByEmf[it] }
        val supplierInstance = (emfDep.suppliers.firstOrNull() as? InstanceSpecification)?.let { instanceIdByEmf[it] }
        if (clientInstance != null || supplierInstance != null) {
            val client =
                clientInstance ?: emfDep.clients
                    .firstOrNull()
                    ?.name
                    .orEmpty()
            val supplier =
                supplierInstance ?: emfDep.suppliers
                    .firstOrNull()
                    ?.name
                    .orEmpty()
            val name = emfDep.name?.takeIf { it.isNotBlank() }
            return UmlDependency(
                id = if (name == "«deploy»") "deploy::$client-->$supplier" else "dep-$client-$supplier",
                clientId = client,
                supplierId = supplier,
                name = name,
            )
        }
        val client = (emfDep.clients.firstOrNull() as? Type)?.let { typeIdOf(it) } ?: emfDep.clients.firstOrNull()?.name ?: ""
        val supplier = (emfDep.suppliers.firstOrNull() as? Type)?.let { typeIdOf(it) } ?: emfDep.suppliers.firstOrNull()?.name ?: ""
        return UmlDependency(
            id = emfDep.name?.takeIf { it.isNotBlank() } ?: "dep-$client-$supplier",
            clientId = client,
            supplierId = supplier,
            name = emfDep.name?.takeIf { it.isNotBlank() },
        )
    }

    // ── Templates ──────────────────────────────────────────────────────────────

    /**
     * UML-0041: kUML derives inherited template parameters from the generalization, so an `extendedSignature` between
     * classifiers that no generalization joins cannot be kept; it is reported, not stored.
     */
    private fun warnExtendedSignatureWithoutGeneralization(classifier: org.eclipse.uml2.uml.Classifier) {
        val signature = classifier.ownedTemplateSignature as? org.eclipse.uml2.uml.RedefinableTemplateSignature ?: return
        val generals = classifier.generalizations.mapNotNull { it.general }
        for (extended in signature.extendedSignatures) {
            val parent = extended.classifier
            if (parent == null || parent.eIsProxy() || parent !in generals) {
                logger.warn {
                    "Extended template signature of '${idOf(
                        classifier,
                    ).take(MAX_LOG_ID)}' has no generalization to its classifier and was not kept"
                }
            }
        }
    }

    private fun convertTemplateParameters(owner: TemplateableElement): List<UmlTemplateParameter> =
        owner.ownedTemplateSignature?.ownedParameters.orEmpty().map { p ->
            if (p is org.eclipse.uml2.uml.OperationTemplateParameter) {
                val element = p.parameteredElement as? Operation
                // Only an operation that is not owned by the parameter itself is a reference to an operation of the model.
                val referenced = element?.takeIf { p.ownedParameteredElement == null && !it.eIsProxy() }
                return@map UmlTemplateParameter(
                    name = element?.name.orEmpty(),
                    default = (p.default as? NamedElement)?.name,
                    kind = dev.kuml.uml.UmlTemplateParameterKind.OPERATION,
                    parameteredElementId = referenced?.let { featureIdOf(it) },
                )
            }
            val classifierParameter = p as? org.eclipse.uml2.uml.ClassifierTemplateParameter
            val constraining = classifierParameter?.constrainingClassifiers.orEmpty().filter { !it.eIsProxy() }
            UmlTemplateParameter(
                name = (p.parameteredElement as? NamedElement)?.name.orEmpty(),
                constrainingType = constraining.mapNotNull { it.name }.joinToString(", ").ifEmpty { null },
                default = (p.default as? NamedElement)?.name,
                allowSubstitutable = classifierParameter?.isAllowSubstitutable ?: true,
                constrainingClassifierIds = constraining.map { typeIdOf(it) },
            )
        }

    private fun convertTemplateBinding(
        binding: org.eclipse.uml2.uml.TemplateBinding,
        bound: Classifier,
        uniqueId: (String) -> String,
    ): UmlTemplateBinding? {
        val template = binding.signature?.template
        if (template == null || template.eIsProxy()) {
            logger.warn { "Skipping template binding of '${idOf(bound).take(MAX_LOG_ID)}': template signature unresolved" }
            return null
        }
        val templateId = idOf(template)
        val boundId = idOf(bound)
        return UmlTemplateBinding(
            id = uniqueId("$boundId-bind-$templateId"),
            boundId = boundId,
            templateId = templateId,
            substitutions =
                binding.parameterSubstitutions.mapNotNull { sub ->
                    val formal = (sub.formal?.parameteredElement as? NamedElement)?.name ?: return@mapNotNull null
                    val actual = (sub.actual as? NamedElement)?.name ?: return@mapNotNull null
                    UmlTemplateSubstitution(formal = formal, actual = actual)
                },
        )
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private fun convertVisibility(element: NamedElement): Visibility =
        if (commentValue(element = element, prefix = VISIBILITY_COMMENT_PREFIX) == VISIBILITY_UNSPECIFIED) {
            Visibility.UNSPECIFIED
        } else {
            convertVisibility(element.visibility)
        }

    private fun convertVisibility(vis: VisibilityKind): Visibility =
        when (vis) {
            VisibilityKind.PRIVATE_LITERAL -> Visibility.PRIVATE
            VisibilityKind.PROTECTED_LITERAL -> Visibility.PROTECTED
            VisibilityKind.PACKAGE_LITERAL -> Visibility.PACKAGE
            else -> Visibility.PUBLIC
        }

    /** The type's name; for an unset type the name the export kept as a comment (UML-0062), else empty. */
    private fun convertTypeRef(
        type: Type?,
        typed: Element? = null,
    ): UmlTypeRef {
        if (type != null) {
            // F1: an imported classifier is referenced by its id too, so same-named classifiers stay apart.
            val referencedId = if (ImportIds.isIdentified(type)) idOf(type).takeIf { it.isNotEmpty() } else null
            return UmlTypeRef(name = type.name ?: "", referencedId = referencedId)
        }
        val kept =
            typed
                ?.ownedComments
                ?.firstNotNullOfOrNull { comment -> comment.body?.takeIf { it.startsWith(TYPE_COMMENT_PREFIX) } }
                ?.removePrefix(TYPE_COMMENT_PREFIX)
                ?.trim()
                ?.take(MAX_TYPE_NAME)
        return UmlTypeRef(name = kept.orEmpty())
    }

    private fun convertMultiplicity(elem: org.eclipse.uml2.uml.MultiplicityElement): Multiplicity {
        val lowerSymbol = symbolOf(elem.lowerValue)
        val upperSymbol = symbolOf(elem.upperValue)
        val lower = if (lowerSymbol != null) 0 else elem.lower
        val upperRaw = elem.upper
        val upper = if (upperSymbol != null || upperRaw == LiteralUnlimitedNatural.UNLIMITED) null else upperRaw
        return Multiplicity(lower = lower, upper = upper, lowerSymbol = lowerSymbol, upperSymbol = upperSymbol)
    }

    /**
     * The symbol of a non-integer bound (OpaqueExpression, LiteralString, Expression), or `null` for a numeric or
     * missing bound. A symbol that is not an acceptable multiplicity symbol is dropped, so the bound falls back to
     * its numeric default instead of failing the import.
     */
    private fun symbolOf(value: org.eclipse.uml2.uml.ValueSpecification?): String? {
        val raw =
            when (value) {
                is org.eclipse.uml2.uml.OpaqueExpression -> value.bodies.firstOrNull()
                is org.eclipse.uml2.uml.LiteralString -> value.value
                is org.eclipse.uml2.uml.Expression -> value.symbol
                else -> null
            }
        return raw?.trim()?.takeIf { isValidMultiplicitySymbol(it) }
    }

    private fun convertDirection(dir: ParameterDirectionKind): ParameterDirection =
        when (dir) {
            ParameterDirectionKind.OUT_LITERAL -> ParameterDirection.OUT
            ParameterDirectionKind.INOUT_LITERAL -> ParameterDirection.INOUT
            ParameterDirectionKind.RETURN_LITERAL -> ParameterDirection.RETURN
            else -> ParameterDirection.IN
        }

    private fun convertAggregation(kind: EmfAggregationKind): AggregationKind =
        when (kind) {
            EmfAggregationKind.SHARED_LITERAL -> AggregationKind.SHARED
            EmfAggregationKind.COMPOSITE_LITERAL -> AggregationKind.COMPOSITE
            else -> AggregationKind.NONE
        }
}

private val logger = KotlinLogging.logger {}
private const val MAX_LOG_ID = 80

/** Limits for the package tree of an import (hostile input): nesting depth and number of packages. */
private const val MAX_PACKAGE_DEPTH = 64
private const val MAX_PACKAGES = 10_000
private const val MAX_IMPORT_PARTITION_DEPTH = 16
private const val MAX_TYPE_NAME = 200

/** Deepest `deployedInstances` nesting the import builds; deeper instances stay on the top level. */
private const val MAX_INSTANCE_NESTING_DEPTH = 64

/** Cap on the uses, bindings and roles read from one foreign element (UML-0045). */
private const val MAX_COLLABORATION_USES = 1000
