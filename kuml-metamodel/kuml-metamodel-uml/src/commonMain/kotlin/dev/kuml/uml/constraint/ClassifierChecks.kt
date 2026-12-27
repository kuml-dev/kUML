package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty

/**
 * Rule checks for classifier, property and parameter flags (UML-0043, UML-0050, UML-0052). All findings are errors
 * (`KUML-UML-E001` to `E006`).
 */
public object ClassifierChecks {
    private const val MAX_NAME_CHARS = 80

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val classifiers = classifiersOf(elements)
        return UmlReferenceChecks.capped(
            findings = finalParents(elements = elements, classifiers = classifiers),
            code = UmlFindingCodes.CLASSIFIER_FINAL_PARENT,
        ) +
            UmlReferenceChecks.capped(
                findings = dataTypeGeneralizations(elements = elements, classifiers = classifiers),
                code = UmlFindingCodes.CLASSIFIER_DATATYPE_GENERALIZATION,
            ) +
            propertyFindings(classifiers) +
            parameterFindings(classifiers)
    }

    private fun finalParents(
        elements: List<KumlElement>,
        classifiers: List<UmlClassifier>,
    ): List<UmlReferenceFinding> {
        val byId = classifiers.associateBy { it.id }
        return GeneralizationSets.generalizationsById(elements).values.mapNotNull { generalization ->
            val parent = byId[generalization.generalId] ?: return@mapNotNull null
            if (!parent.isFinalSpecialization) return@mapNotNull null
            error(
                code = UmlFindingCodes.CLASSIFIER_FINAL_PARENT,
                subjectId = generalization.id,
                message =
                    "Generalization '${safe(generalization.id)}' specializes '${safe(parent.name.ifBlank { parent.id })}', " +
                        "which is a final specialization.",
            )
        }
    }

    /** UML 2.5.1 §10.2: a data type may only generalize another data type, and no other classifier may generalize one. */
    private fun dataTypeGeneralizations(
        elements: List<KumlElement>,
        classifiers: List<UmlClassifier>,
    ): List<UmlReferenceFinding> {
        val byId = classifiers.associateBy { it.id }
        return GeneralizationSets.generalizationsById(elements).values.mapNotNull { generalization ->
            val specific = byId[generalization.specificId] ?: return@mapNotNull null
            val general = byId[generalization.generalId] ?: return@mapNotNull null
            if ((specific is UmlDataType) == (general is UmlDataType)) return@mapNotNull null
            error(
                code = UmlFindingCodes.CLASSIFIER_DATATYPE_GENERALIZATION,
                subjectId = generalization.id,
                message =
                    "Generalization '${safe(generalization.id)}' joins '${safe(specific.name.ifBlank { specific.id })}' and " +
                        "'${safe(
                            general.name.ifBlank { general.id },
                        )}'. A DataType may only generalize another DataType (UML 2.5.1 §10.2).",
            )
        }
    }

    private fun propertyFindings(classifiers: List<UmlClassifier>): List<UmlReferenceFinding> {
        val derivedNotSet = mutableListOf<UmlReferenceFinding>()
        val notReadOnly = mutableListOf<UmlReferenceFinding>()
        for (owner in classifiers) {
            for (property in attributesOf(owner).filter { it.isDerivedUnion }) {
                val label = "'${safe(owner.name.ifBlank { owner.id })}.${safe(property.name)}'"
                if (!property.isDerived) {
                    derivedNotSet +=
                        error(
                            code = UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_DERIVED,
                            subjectId = property.id,
                            message = "Derived union $label is not derived.",
                        )
                }
                if (!property.isReadOnly) {
                    notReadOnly +=
                        error(
                            code = UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_READONLY,
                            subjectId = property.id,
                            message = "Derived union $label is not read-only.",
                        )
                }
            }
        }
        return UmlReferenceChecks.capped(findings = derivedNotSet, code = UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_DERIVED) +
            UmlReferenceChecks.capped(findings = notReadOnly, code = UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_READONLY)
    }

    private fun parameterFindings(classifiers: List<UmlClassifier>): List<UmlReferenceFinding> {
        val effect = mutableListOf<UmlReferenceFinding>()
        val input = mutableListOf<UmlReferenceFinding>()
        val stream = mutableListOf<UmlReferenceFinding>()
        for (owner in classifiers) {
            for (operation in operationsOf(owner)) {
                for (parameter in operation.parameters) {
                    val label = "'${safe(owner.name.ifBlank { owner.id })}.${safe(operation.name)}' parameter '${safe(parameter.name)}'"
                    val direction = parameter.direction
                    val badEffect =
                        when (parameter.effect) {
                            ParameterEffectKind.DELETE -> direction !in setOf(ParameterDirection.IN, ParameterDirection.INOUT)
                            ParameterEffectKind.CREATE ->
                                direction !in setOf(ParameterDirection.OUT, ParameterDirection.INOUT, ParameterDirection.RETURN)
                            else -> false
                        }
                    if (badEffect) {
                        effect +=
                            error(
                                code = UmlFindingCodes.PARAM_EFFECT_DIRECTION,
                                subjectId = parameter.id,
                                message = "$label has effect ${parameter.effect} that does not fit its direction $direction.",
                            )
                    }
                    if (parameter.isException && (direction == ParameterDirection.IN || direction == ParameterDirection.INOUT)) {
                        input +=
                            error(
                                code = UmlFindingCodes.PARAM_INPUT_EXCEPTION,
                                subjectId = parameter.id,
                                message = "$label is an exception but has direction $direction.",
                            )
                    }
                    if (parameter.isException && parameter.isStream) {
                        stream +=
                            error(
                                code = UmlFindingCodes.PARAM_STREAM_AND_EXCEPTION,
                                subjectId = parameter.id,
                                message = "$label is both a stream and an exception.",
                            )
                    }
                }
            }
        }
        return UmlReferenceChecks.capped(findings = effect, code = UmlFindingCodes.PARAM_EFFECT_DIRECTION) +
            UmlReferenceChecks.capped(findings = input, code = UmlFindingCodes.PARAM_INPUT_EXCEPTION) +
            UmlReferenceChecks.capped(findings = stream, code = UmlFindingCodes.PARAM_STREAM_AND_EXCEPTION)
    }

    private fun attributesOf(classifier: UmlClassifier): List<UmlProperty> = UmlModelWalk.attributesOf(classifier)

    private fun operationsOf(classifier: UmlClassifier): List<UmlOperation> = UmlModelWalk.operationsOf(classifier)

    private fun classifiersOf(elements: List<KumlElement>): List<UmlClassifier> = UmlModelWalk.classifiersOf(elements)

    private fun error(
        code: String,
        subjectId: String,
        message: String,
    ) = UmlReferenceFinding(code = code, subjectId = subjectId, message = message, isError = true)

    private fun safe(text: String): String =
        text
            .take(MAX_NAME_CHARS)
            .map { if (it.isISOControl() || it == ' ' || it == ' ') ' ' else it }
            .joinToString("")
}
