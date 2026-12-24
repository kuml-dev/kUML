package dev.kuml.io.emf

import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.xmi.XMLResource
import org.eclipse.uml2.uml.Association
import org.eclipse.uml2.uml.Enumeration
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.TemplateParameter
import org.eclipse.uml2.uml.Type
import java.util.IdentityHashMap
import org.eclipse.uml2.uml.Class as EmfClass
import org.eclipse.uml2.uml.Interface as EmfInterface
import org.eclipse.uml2.uml.Model as EmfModel

/**
 * Assigns every imported classifier and association a unique kUML id.
 *
 * Preference: the element's `xmi:id`, then its name, then `Name#n` (smallest free counter). The assignment is made
 * once, up front, in document order, so the result does not depend on the order of later lookups. Ids come from
 * foreign input and are only ever used as strings.
 */
internal class ImportIds(
    root: EmfModel,
) {
    private val ids = IdentityHashMap<EObject, String>()
    private val used = HashSet<String>()
    private val counters = HashMap<String, Int>()

    init {
        val candidates =
            root
                .allOwnedElements()
                .filter { isIdentified(it) }
        // Pass 1: explicit xmi:ids win over names.
        for (element in candidates) {
            val xmiId = xmiIdOf(element)
            if (xmiId != null && used.add(xmiId)) ids[element] = xmiId
        }
        // Pass 2: names, then a counter.
        for (element in candidates) {
            if (ids.containsKey(element)) continue
            val name = (element as? NamedElement)?.name?.takeIf { it.isNotBlank() }
            ids[element] = if (name != null && used.add(name)) name else nextFree(name ?: "Unnamed")
        }
    }

    private fun nextFree(base: String): String {
        var n = counters.getOrDefault(base, 0)
        var candidate: String
        do {
            n++
            candidate = "$base#$n"
        } while (!used.add(candidate))
        counters[base] = n
        return candidate
    }

    private fun xmiIdOf(element: EObject): String? = explicitXmiId(element)

    /** The id of an imported classifier or association; `null` for anything else. */
    fun idOf(element: EObject?): String? = element?.let { ids[it] }

    /** The id of an imported classifier, otherwise the name of the type (data type, primitive type, external); `null` if unnamed. */
    fun typeRef(type: Type?): String? = type?.let { ids[it] ?: it.name?.takeIf { n -> n.isNotBlank() } }

    companion object {
        /** `true` for a plain UML `Class` (not one of its many subtypes such as Component, Node or StateMachine). */
        fun isClassProper(element: EmfClass): Boolean = element.eClass() == org.eclipse.uml2.uml.UMLPackage.Literals.CLASS

        /** A plain `uml:Package` below the model: no model, profile or other Package subtype, and not inside a profile. */
        fun isPlainPackage(element: org.eclipse.uml2.uml.Package): Boolean {
            if (element.eClass() != org.eclipse.uml2.uml.UMLPackage.Literals.PACKAGE) return false
            var parent: EObject? = element.eContainer()
            var depth = 0
            while (parent != null && depth++ < MAX_NESTING) {
                if (parent is org.eclipse.uml2.uml.Package &&
                    parent !is EmfModel &&
                    parent.eClass() != org.eclipse.uml2.uml.UMLPackage.Literals.PACKAGE
                ) {
                    return false
                }
                parent = parent.eContainer()
            }
            return true
        }

        private const val MAX_NESTING = 256

        fun isIdentified(element: EObject): Boolean =
            when (element) {
                is org.eclipse.uml2.uml.Package -> isPlainPackage(element)
                // F1: a Component, Node, StateMachine ... is a UML2 Class, but no kUML class: it gets no id.
                // An Activity is imported as an activity, an AssociationClass as an association: both keep their ids.
                is EmfClass ->
                    element.owner !is TemplateParameter &&
                        (isClassProper(element) || element is Association || element is org.eclipse.uml2.uml.Activity)
                is EmfInterface, is Enumeration, is Association, is org.eclipse.uml2.uml.Collaboration -> true
                // An Enumeration and a PrimitiveType are UML2 DataTypes too: only a plain data type is a kUML data type.
                is org.eclipse.uml2.uml.PrimitiveType -> false
                is org.eclipse.uml2.uml.DataType -> true
                else -> false
            }
    }
}

/** The decoded `xmi:id` of [element], or `null` if the file gave it none. Foreign input: only ever used as a string. */
internal fun explicitXmiId(element: EObject): String? =
    (element.eResource() as? XMLResource)?.getID(element)?.takeIf { it.isNotBlank() }?.let { XmiIdCodec.decode(it) }

/**
 * Makes a kUML id safe to write as `xmi:id` (EMF neither escapes `<`/`&` there nor tolerates spaces in references).
 * An id with unsafe characters is written as `kuml~` plus its percent-encoding and decoded again on import;
 * ids made of `A-Z a-z 0-9 . _ -` pass through unchanged. (`:` and `#` are encoded too: EMF does not resolve an IDREF
 * such as `Car::engine` for a connector end role and reads `Person#1` as a fragment reference.)
 */
internal object XmiIdCodec {
    private const val PREFIX = "kuml~"
    private val safe = Regex("[A-Za-z0-9._\\-]+")

    fun encode(id: String): String =
        if (safe.matches(id) && !id.startsWith(PREFIX)) {
            id
        } else {
            PREFIX +
                java.net.URLEncoder
                    .encode(id, Charsets.UTF_8)
                    .replace("+", "%20")
        }

    fun decode(xmiId: String): String =
        if (xmiId.startsWith(PREFIX)) {
            runCatching { java.net.URLDecoder.decode(xmiId.removePrefix(PREFIX), Charsets.UTF_8) }.getOrDefault(xmiId)
        } else {
            xmiId
        }
}
