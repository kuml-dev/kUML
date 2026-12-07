package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.isValidMultiplicitySymbol
import io.github.oshai.kotlinlogging.KotlinLogging
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.uml2.uml.Association
import org.eclipse.uml2.uml.Dependency
import org.eclipse.uml2.uml.Enumeration
import org.eclipse.uml2.uml.LiteralUnlimitedNatural
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.Operation
import org.eclipse.uml2.uml.Parameter
import org.eclipse.uml2.uml.ParameterDirectionKind
import org.eclipse.uml2.uml.Property
import org.eclipse.uml2.uml.Substitution
import org.eclipse.uml2.uml.TemplateParameter
import org.eclipse.uml2.uml.Type
import org.eclipse.uml2.uml.VisibilityKind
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

    public fun convert(emfModel: EmfModel): KumlModel {
        EmfBootstrap.init()
        ids = ImportIds(emfModel)
        try {
            return convertModel(emfModel)
        } finally {
            ids = null
        }
    }

    private fun convertModel(emfModel: EmfModel): KumlModel {
        val allElements = emfModel.allOwnedElements().toList()
        val elements = mutableListOf<KumlElement>()
        val classes = allElements.filterIsInstance<EmfClass>().filter { it.owner !is TemplateParameter }

        // ── Classifier ──────────────────────────────────────────────────────────
        classes.mapTo(elements) { convertClass(it) }
        allElements.filterIsInstance<EmfInterface>().mapTo(elements) { convertInterface(it) }
        allElements.filterIsInstance<Enumeration>().mapTo(elements) { convertEnumeration(it) }

        // ── Relationships ───────────────────────────────────────────────────────
        // Association: owned by the package/model namespace
        allElements.filterIsInstance<Association>().mapTo(elements) { convertAssociation(it) }

        // Generalization & InterfaceRealization: owned by the specific class,
        // not by the model namespace — traverse all Classes to extract them.
        val relationshipIds = HashSet<String>()

        fun uniqueId(base: String): String {
            if (relationshipIds.add(base)) return base
            var n = 1
            while (!relationshipIds.add("$base#$n")) n++
            return "$base#$n"
        }
        classes.forEach { emfClass ->
            val specificId = idOf(emfClass)
            emfClass.generalizations.forEach { gen ->
                val general = gen.general
                if (general == null || general.eIsProxy()) {
                    logger.warn { "Skipping generalization of '${specificId.take(MAX_LOG_ID)}': general classifier missing or unresolved" }
                    return@forEach
                }
                val generalId = typeIdOf(general)
                elements.add(UmlGeneralization(id = uniqueId("$specificId-gen-$generalId"), specificId = specificId, generalId = generalId))
            }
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
        }

        // Substitution (UML-0017): owned by the substituting classifier.
        allElements.filterIsInstance<Substitution>().mapNotNullTo(elements) { convertSubstitution(it) }

        // Dependency: owned by the model namespace
        allElements
            .filterIsInstance<Dependency>()
            // InterfaceRealization and Substitution are subtypes of Dependency and are converted above
            .filter { it !is org.eclipse.uml2.uml.InterfaceRealization && it !is Substitution }
            .mapTo(elements) { convertDependency(it) }

        val diagram =
            KumlDiagram(
                id = emfModel.name ?: "emf-import",
                name = emfModel.name ?: "EMF Import",
                type = DiagramType.CLASS,
                elements = elements,
            )
        return KumlModel(
            root = diagram,
            language = ModelingLanguage.UML,
            level = ModelLevel.PIM,
            name = emfModel.name ?: "EMF Import",
        )
    }

    // ── Classifier converters ──────────────────────────────────────────────────

    public fun convertClass(emfClass: EmfClass): UmlClass =
        UmlClass(
            id = idOf(emfClass),
            name = emfClass.name ?: "Unnamed",
            templateParameters = convertTemplateParameters(emfClass),
            isAbstract = emfClass.isAbstract,
            visibility = convertVisibility(emfClass.visibility),
            attributes = emfClass.ownedAttributes.filterNot { it.isFullyCoveredByAssociationEnd() }.map { convertProperty(it) },
            operations = emfClass.ownedOperations.map { convertOperation(it) },
        )

    public fun convertInterface(emfInterface: EmfInterface): UmlInterface =
        UmlInterface(
            id = idOf(emfInterface),
            name = emfInterface.name ?: "Unnamed",
            visibility = convertVisibility(emfInterface.visibility),
            attributes = emfInterface.ownedAttributes.filterNot { it.isFullyCoveredByAssociationEnd() }.map { convertProperty(it) },
            operations = emfInterface.ownedOperations.map { convertOperation(it) },
        )

    public fun convertEnumeration(emfEnum: Enumeration): UmlEnumeration =
        UmlEnumeration(
            id = idOf(emfEnum),
            name = emfEnum.name ?: "Unnamed",
            visibility = convertVisibility(emfEnum.visibility),
            literals =
                emfEnum.ownedLiterals.map { lit ->
                    UmlEnumerationLiteral(
                        id = "${idOf(emfEnum)}_${lit.name ?: "?"}",
                        name = lit.name ?: "Unnamed",
                        visibility = convertVisibility(lit.visibility),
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
            (endType is EmfClass || endType is EmfInterface || endType is Enumeration) &&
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
            id = "${ownerIdOf(emfProp.owner)}.${emfProp.name ?: "?"}",
            name = emfProp.name ?: "unnamed",
            visibility = convertVisibility(emfProp.visibility),
            type = convertTypeRef(emfProp.type),
            multiplicity = convertMultiplicity(emfProp),
            defaultValue = emfProp.default?.takeIf { it.isNotBlank() },
            isStatic = emfProp.isStatic,
            isReadOnly = emfProp.isReadOnly,
            isDerived = emfProp.isDerived,
        )

    private fun ownerIdOf(owner: EObject?): String =
        when {
            owner == null -> "?"
            owner is EmfClass && owner.owner !is TemplateParameter || owner is EmfInterface || owner is Enumeration -> idOf(owner)
            else -> (owner as? NamedElement)?.name ?: "?"
        }

    public fun convertOperation(emfOp: Operation): UmlOperation {
        val returnParam = emfOp.getReturnResult()
        val inParams =
            emfOp.ownedParameters
                .filter { it.direction != ParameterDirectionKind.RETURN_LITERAL }
                .map { convertParameter(it) }
        val returnType = returnParam?.let { convertTypeRef(it.type) }
        return UmlOperation(
            id = "${ownerIdOf(emfOp.owner)}.${emfOp.name ?: "?"}",
            name = emfOp.name ?: "unnamed",
            visibility = convertVisibility(emfOp.visibility),
            parameters = inParams,
            returnType = returnType,
            isAbstract = emfOp.isAbstract,
            isStatic = emfOp.isStatic,
        )
    }

    private fun convertParameter(emfParam: Parameter): UmlParameter =
        UmlParameter(
            id = "${emfParam.operation?.name ?: "?"}.${emfParam.name ?: "?"}",
            name = emfParam.name ?: "unnamed",
            type = convertTypeRef(emfParam.type),
            direction = convertDirection(emfParam.direction),
            defaultValue = emfParam.default?.takeIf { it.isNotBlank() },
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
        val ends =
            listOfNotNull(end0, end1).map { prop ->
                UmlAssociationEnd(
                    typeId = typeIdOf(prop.type),
                    role = prop.name?.takeIf { it.isNotBlank() },
                    multiplicity = convertMultiplicity(prop),
                    navigable = emfAssoc.navigableOwnedEnds.contains(prop) || prop.owner !is Association,
                    ownedByClassifier = prop.owner != null && prop.owner !is Association,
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

    /** `null` if one of the two ends is missing or unnamed. */
    private fun convertSubstitution(substitution: Substitution): UmlSubstitution? {
        val client = substitution.substitutingClassifier?.let { typeIdOf(it) }?.takeIf { it.isNotBlank() } ?: return null
        val supplier = substitution.contract?.let { typeIdOf(it) }?.takeIf { it.isNotBlank() } ?: return null
        return UmlSubstitution(id = "$client-sub-$supplier", clientId = client, supplierId = supplier)
    }

    public fun convertDependency(emfDep: Dependency): UmlDependency {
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

    private fun convertTemplateParameters(emfClass: EmfClass): List<UmlTemplateParameter> =
        emfClass.ownedTemplateSignature?.ownedParameters.orEmpty().map { p ->
            UmlTemplateParameter(
                name = (p.parameteredElement as? NamedElement)?.name.orEmpty(),
                constrainingType =
                    (p as? org.eclipse.uml2.uml.ClassifierTemplateParameter)
                        ?.constrainingClassifiers
                        ?.firstOrNull()
                        ?.name,
                default = (p.default as? NamedElement)?.name,
            )
        }

    private fun convertTemplateBinding(
        binding: org.eclipse.uml2.uml.TemplateBinding,
        bound: EmfClass,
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

    private fun convertVisibility(vis: VisibilityKind): Visibility =
        when (vis) {
            VisibilityKind.PRIVATE_LITERAL -> Visibility.PRIVATE
            VisibilityKind.PROTECTED_LITERAL -> Visibility.PROTECTED
            VisibilityKind.PACKAGE_LITERAL -> Visibility.PACKAGE
            else -> Visibility.PUBLIC
        }

    private fun convertTypeRef(type: Type?): UmlTypeRef = UmlTypeRef(name = type?.name ?: "")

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
