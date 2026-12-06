package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.boundNameTitle
import dev.kuml.uml.isBoundName

/**
 * The drawn view of a diagram whose template bindings use the bound-name style (UML-0027): the bound class is titled
 * `Template<T -> Actual>`, the `«bind»` arrow is gone, and a template that only served such bindings is not drawn.
 *
 * The layout bridge, the size provider and every renderer apply [apply] to the diagram they get, so all of them agree
 * on the same nodes, edges and titles. The model, the JSON and the XMI keep the binding and the real class name.
 */
public object UmlBoundNameView {
    /** The ID of the bound class and the template of every binding that is drawn as a title. */
    private data class Drawn(
        val binding: UmlTemplateBinding,
        val template: UmlClass,
    )

    /** Marker on a class of the drawn view whose title was built from a binding (UML-0037); not part of the model. */
    private const val BOUND_TITLE_KEY: String = "kuml.layout.boundNameTitle"

    /** `true` for a class of the view that [apply] titled `Name : Template<...>`; its box has no empty compartments. */
    public fun isBoundTitle(c: UmlClass): Boolean = c.metadata.containsKey(BOUND_TITLE_KEY)

    /** Returns [diagram] unchanged when it has no bound-name binding that can be drawn as a title. */
    public fun apply(diagram: KumlDiagram): KumlDiagram {
        val bindings = collect(elements = diagram.elements, out = mutableListOf<UmlTemplateBinding>()).filter { it.isBoundName() }
        if (bindings.isEmpty()) return diagram
        val classes = classesById(elements = diagram.elements, out = mutableMapOf())
        // Only the first bound-name binding of a class counts (a second one is a validation error); both ends must be classes.
        val drawn = LinkedHashMap<String, Drawn>()
        for (b in bindings) {
            val template = classes[b.templateId] ?: continue
            if (b.substitutions.isEmpty() || classes[b.boundId] == null || b.boundId == b.templateId) continue
            if (b.boundId !in drawn) drawn[b.boundId] = Drawn(binding = b, template = template)
        }
        if (drawn.isEmpty()) return diagram
        val hiddenBindings = drawn.values.map { it.binding.id }.toSet()
        val hiddenTemplates = hiddenTemplateIds(diagram = diagram, drawn = drawn.values.toList(), hiddenBindings = hiddenBindings)
        val titles =
            drawn.mapValues { (boundId, d) -> d.binding.boundNameTitle(template = d.template, boundName = classes.getValue(boundId).name) }
        return diagram.copy(
            elements = rewrite(elements = diagram.elements, titles = titles, hiddenIds = hiddenTemplates, hiddenBindings = hiddenBindings),
        )
    }

    /** IDs of the templates that are hidden: every relationship of the diagram that touches them is a drawn binding. */
    private fun hiddenTemplateIds(
        diagram: KumlDiagram,
        drawn: List<Drawn>,
        hiddenBindings: Set<String>,
    ): Set<String> {
        val candidates = drawn.map { it.template.id }.toMutableSet()
        val all = collect(elements = diagram.elements, out = mutableListOf<UmlRelationship>())
        for (rel in all) {
            if (rel.id in hiddenBindings) continue
            for (end in endsOf(rel)) candidates -= end
        }
        for (set in collect(elements = diagram.elements, out = mutableListOf<UmlGeneralizationSet>())) {
            set.powertypeId?.let { candidates -= it }
        }
        return candidates
    }

    private fun endsOf(rel: UmlRelationship): List<String> =
        when (rel) {
            is UmlAssociation -> rel.ends.map { it.typeId }
            else -> EndpointResolver.resolve(rel)?.toList().orEmpty()
        }

    private fun rewrite(
        elements: List<KumlElement>,
        titles: Map<String, String>,
        hiddenIds: Set<String>,
        hiddenBindings: Set<String>,
    ): List<KumlElement> =
        elements.mapNotNull { element ->
            when {
                element.id in hiddenIds || element.id in hiddenBindings -> null
                element is UmlClass ->
                    titles[element.id]?.let {
                        element.copy(
                            name = it,
                            metadata =
                                element.metadata + (BOUND_TITLE_KEY to KumlMetaValue.Flag(true)),
                        )
                    }
                        ?: element
                element is UmlPackage ->
                    element.copy(
                        members =
                            rewrite(
                                elements = element.members,
                                titles = titles,
                                hiddenIds = hiddenIds,
                                hiddenBindings = hiddenBindings,
                            ).filterIsInstance<UmlNamedElement>(),
                    )
                else -> element
            }
        }

    private fun classesById(
        elements: List<KumlElement>,
        out: MutableMap<String, UmlClass>,
    ): Map<String, UmlClass> {
        for (e in elements) {
            when (e) {
                is UmlClass -> out[e.id] = e
                is UmlPackage -> classesById(elements = e.members, out = out)
                else -> {}
            }
        }
        return out
    }

    private inline fun <reified T : KumlElement> collect(
        elements: List<KumlElement>,
        out: MutableList<T>,
    ): List<T> {
        for (e in flatten(elements)) if (e is T) out += e
        return out
    }

    /** [elements] with the members of nested packages, in declaration order. */
    private fun flatten(elements: List<KumlElement>): List<KumlElement> {
        val out = mutableListOf<KumlElement>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            val e = pending.removeFirst()
            out += e
            if (e is UmlPackage) e.members.asReversed().forEach { pending.addFirst(it) }
        }
        return out
    }
}
