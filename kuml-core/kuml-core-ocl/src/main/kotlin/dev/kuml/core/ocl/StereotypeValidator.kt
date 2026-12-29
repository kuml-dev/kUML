package dev.kuml.core.ocl

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.profile.KumlProfile
import dev.kuml.profile.KumlStereotype
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.ProfileRegistry
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.Stereotypable
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine

/** The applied profile is not registered, so the stereotype could not be checked. */
private const val CODE_PROFILE_NOT_REGISTERED = "KUML-PROFILE-E001"

/** The profile is registered but does not define the applied stereotype, so it could not be checked. */
private const val CODE_STEREOTYPE_NOT_DEFINED = "KUML-PROFILE-E002"

/**
 * Runtime validator for stereotype applications in a [KumlDiagram].
 *
 * Looks at every [Stereotypable] element of the diagram, including those nested in packages, components,
 * deployment nodes, deployment instances and state machines (states and transitions). An application whose profile is not registered (`KUML-PROFILE-E001`) or whose profile does not
 * define the stereotype (`KUML-PROFILE-E002`) is a violation: it was not checked and must not look like success.
 *
 * Resolved applications on classes, interfaces, data types and enumerations are then checked in three passes.
 * Other element kinds (for example components or states) are only checked for resolution:
 *
 * 1. **Required-property check**: every `required = true` property must have
 *    a corresponding tag value in the application.
 * 2. **Target-metaclass check** (defensive): the stereotype's [UmlMetaclass]
 *    must match the element type at runtime.
 * 3. **Stereotype OCL check**: for each [dev.kuml.profile.OclConstraint] on
 *    the stereotype, delegates to [OclValidator.validateWithExpressions].
 *
 * Violations from all passes are merged into a single [KumlValidationResult].
 * Uses [ProfileRegistry] to resolve profile namespace → [KumlStereotype].
 */
public object StereotypeValidator {
    /**
     * Validate all stereotype applications in [diagram].
     *
     * Returns a [KumlValidationResult] with all violations found. Stereotype definitions come from
     * [ProfileRegistry]; an application that cannot be resolved there is reported as `KUML-PROFILE-E001`/`E002`.
     */
    public fun validate(diagram: KumlDiagram): KumlValidationResult {
        val violations = mutableListOf<KumlViolation>()
        // Also the OCL navigation model: association targets may sit in packages.
        val elements = allElements(diagram.elements)

        for (element in elements) {
            if (element !is Stereotypable) continue
            val stereotypable = element as Stereotypable

            for (app in stereotypable.appliedStereotypes) {
                if (app !is KumlStereotypeApplication) continue

                // Resolve stereotype definition from registry
                val profile = ProfileRegistry.get(app.profileNamespace)
                val stereotype = profile?.stereotype(app.stereotypeName)
                if (stereotype == null) {
                    violations += unresolved(app = app, element = element, profile = profile)
                    continue
                }

                // Determine element id/name and metaclass
                val (elementId, elementName, elementMetaclass) = elementInfo(element) ?: continue

                // Pass 1: required-property check
                violations +=
                    checkRequiredProperties(app = app, stereotype = stereotype, elementId = elementId, elementName = elementName)

                // Pass 2: target-metaclass check (defensive)
                violations +=
                    checkTargetMetaclass(
                        app = app,
                        stereotype = stereotype,
                        elementId = elementId,
                        elementName = elementName,
                        elementMetaclass = elementMetaclass,
                    )

                // Pass 3: stereotype OCL constraints
                violations +=
                    checkOclConstraints(
                        element = element,
                        app = app,
                        stereotype = stereotype,
                        elementId = elementId,
                        elementName = elementName,
                        model = elements,
                    )
            }
        }

        return KumlValidationResult(valid = violations.isEmpty(), violations = violations)
    }

    // ── Nested elements and unresolved applications ──────────────────────────

    /**
     * [roots] with everything nested in packages, components, deployment nodes, deployment instances and state
     * machines, in declaration order.
     * Iterative, so deeply nested models cannot overflow the stack.
     */
    private fun allElements(roots: List<KumlElement>): List<KumlElement> {
        val out = mutableListOf<KumlElement>()
        val pending = ArrayDeque<KumlElement>(roots)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            out += element
            val children: List<KumlElement> =
                when (element) {
                    is UmlPackage -> element.members
                    is UmlComponent -> element.nestedComponents
                    is UmlNode -> element.children + element.artifacts
                    is UmlInstanceSpecification -> element.deployedInstances
                    is UmlStateMachine -> element.vertices + element.transitions
                    is UmlState -> element.substates + element.regions.flatMap { it.vertices }
                    else -> emptyList()
                }
            for (child in children.asReversed()) pending.addFirst(child)
        }
        return out
    }

    /** The violation for an application that cannot be checked: [profile] is `null` or lacks the stereotype. */
    private fun unresolved(
        app: KumlStereotypeApplication,
        element: KumlElement,
        profile: KumlProfile?,
    ): KumlViolation {
        val elementName = (element as? UmlNamedElement)?.name ?: element.id
        val subject = "Stereotype '${app.stereotypeName}' on '$elementName' was not checked: "
        val code: String
        val message: String
        if (profile == null) {
            code = CODE_PROFILE_NOT_REGISTERED
            message =
                subject + "no profile with namespace '${app.profileNamespace}' is registered. " +
                "Apply the profile object in the script (applyProfile(profile = ...)) or install a profile " +
                "with this namespace (see `kuml profile list`)."
        } else {
            code = CODE_STEREOTYPE_NOT_DEFINED
            message =
                subject + "profile '${app.profileNamespace}' does not define a stereotype of this name. " +
                "Defined: ${profile.stereotypes.map { it.name }}."
        }
        return KumlViolation(
            constraintId = "${element.id}::stereotype::${app.stereotypeName}::$code",
            constraintName = code,
            classifierId = element.id,
            classifierName = elementName,
            oclExpression = "",
            message = message,
        )
    }

    // ── Pass 1: Required properties ───────────────────────────────────────────

    private fun checkRequiredProperties(
        app: KumlStereotypeApplication,
        stereotype: KumlStereotype,
        elementId: String,
        elementName: String,
    ): List<KumlViolation> {
        val violations = mutableListOf<KumlViolation>()
        for (prop in stereotype.properties) {
            if (!prop.required) continue
            val hasValue = app.tags.containsKey(prop.name)
            val hasDefault = prop.default != null
            if (!hasValue && !hasDefault) {
                violations +=
                    KumlViolation(
                        constraintId = "$elementId::stereotype::${stereotype.name}::required::${prop.name}",
                        constraintName = "required-property:${prop.name}",
                        classifierId = elementId,
                        classifierName = elementName,
                        oclExpression = "",
                        message =
                            "Stereotype '${stereotype.name}' on '$elementName' requires property " +
                                "'${prop.name}' — no value provided",
                    )
            }
        }
        return violations
    }

    // ── Pass 2: Target-metaclass defensive check ──────────────────────────────

    private fun checkTargetMetaclass(
        app: KumlStereotypeApplication,
        stereotype: KumlStereotype,
        elementId: String,
        elementName: String,
        elementMetaclass: UmlMetaclass,
    ): List<KumlViolation> {
        if (stereotype.targetMetaclass == elementMetaclass) return emptyList()
        return listOf(
            KumlViolation(
                constraintId = "$elementId::stereotype::${stereotype.name}::metaclass",
                constraintName = "target-metaclass",
                classifierId = elementId,
                classifierName = elementName,
                oclExpression = "",
                message =
                    "Stereotype '${stereotype.name}' targets ${stereotype.targetMetaclass}, " +
                        "but was applied to $elementMetaclass '$elementName'",
            ),
        )
    }

    // ── Pass 3: Stereotype OCL constraints ───────────────────────────────────

    private fun checkOclConstraints(
        element: Any,
        app: KumlStereotypeApplication,
        stereotype: KumlStereotype,
        elementId: String,
        elementName: String,
        model: List<Any>,
    ): List<KumlViolation> {
        if (stereotype.constraints.isEmpty()) return emptyList()
        val constraintBodies = stereotype.constraints.associate { it.name to it.body }
        val result =
            OclValidator.validateWithExpressions(
                self = element,
                elementId = elementId,
                elementName = elementName,
                constraintBodies = constraintBodies,
                model = model,
            )
        // Annotate violations with the stereotype context
        return result.violations.map { v ->
            v.copy(
                constraintName = "stereotype:${stereotype.name}:${v.constraintName}",
                message = "[Stereotype '${stereotype.name}' on '${app.profileNamespace}'] ${v.message}",
            )
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Returns (id, name, metaclass) for a stereotypable element, or null for
     * element types we do not yet know how to map to a [UmlMetaclass].
     */
    private fun elementInfo(element: Any): Triple<String, String, UmlMetaclass>? =
        when (element) {
            is UmlClass -> Triple(element.id, element.name, UmlMetaclass.Class)
            is UmlInterface -> Triple(element.id, element.name, UmlMetaclass.Interface)
            is UmlDataType -> Triple(element.id, element.name, UmlMetaclass.DataType)
            is UmlEnumeration -> Triple(element.id, element.name, UmlMetaclass.Enumeration)
            else -> null
        }
}
