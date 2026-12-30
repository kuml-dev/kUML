package dev.kuml.uml.dsl.print

import dev.kuml.core.dsl.layout.LayoutMetadataKeys
import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.toDsl
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlConstraintKind
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateParameterKind
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.hasRowParts
import dev.kuml.uml.isBoundName
import dev.kuml.uml.multiplicityLabel

/**
 * Pretty-prints a [KumlModel] (rooted at a [KumlDiagram]) as a `*.kuml.kts`
 * source string.
 *
 * The output is **re-parseable**: feeding it back through [dev.kuml.core.script.KumlScriptHost]
 * reconstructs an equivalent model. This is the load-bearing contract for the
 * server-side grid-hint endpoint (`POST /api/layout/hint`) — it round-trips a
 * script through parse → [dev.kuml.layout.bridge.LayoutHintWriter] → print and
 * hands the result back to the client for re-rendering.
 *
 * ## DSL dialect
 *
 * This printer emits the **compiler dialect** (string-ID relationships,
 * `classOf(name=, id=)` without `val` bindings) — the dialect accepted by
 * [dev.kuml.core.script.InProcessScriptEvaluator] / `KumlScriptHost`, the
 * production default. It is **not** guaranteed to round-trip through the
 * experimental `InterpreterScriptEvaluator`, which only accepts a stricter
 * subset (no string-ID relationships, no constraint `kind`/`contextOperation`,
 * no parameter `direction`/`defaultValue`, no multi-anchor comments, no
 * `packageOf`). See `UmlModelDslPrinter`-adjacent round-trip tests in
 * `kuml-core-script` for the compiler-path contract this file guarantees.
 *
 * ## Multi-line text formatting
 *
 * Constraint bodies and comment text may contain newlines. Rather than using
 * Kotlin raw triple-quoted strings (which cannot escape `$`/`"""` and cannot
 * cleanly represent a trailing `"`), this printer keeps every string literal
 * on a single output line and escapes `\n`/`\r`/`\t` via [quote]. This is
 * lower-risk and fully re-parses to the exact original string.
 *
 * ## Known non-round-tripping fields (not expressible via the DSL builders)
 *
 * - [UmlConstraint.language] — always re-parses as `"OCL"` regardless of the
 *   original value; no DSL parameter exists for it.
 * - Visibility on [dev.kuml.uml.UmlEnumerationLiteral], [UmlConstraint], and
 *   [UmlParameter] — none of the corresponding builder calls (`literal`,
 *   `constraint`, `parameter`) expose a visibility parameter.
 * - [dev.kuml.uml.AppliedStereotype] (profile-validated stereotype
 *   applications) — the only DSL path (`stereotype(name) { }`) requires the
 *   originating [dev.kuml.profile.KumlProfile] to be registered and applied
 *   at diagram scope via `applyProfile(...)`, which this printer does not
 *   attempt to reconstruct. The simple string `stereotypes` list (`stereotypes
 *   += "…"`) is unaffected and round-trips normally.
 * - N-ary [UmlAssociationClass] instances (`ends.size != 2`) — the
 *   `associationClass(...)` DSL builder always produces exactly two ends;
 *   there is no builder call that can express a third. An association class
 *   with fewer than two ends is printed as a `// TODO` marker, analogous to
 *   [UmlPackage] below.
 * - [dev.kuml.uml.UmlAssociationClass] built via `associationClass(...)` is
 *   always printed with `UmlMetaclass.Class` as its effective metaclass for
 *   profile validation — there is no dedicated association-class metaclass
 *   in [dev.kuml.profile.UmlMetaclass] (V1.1 scope).
 * - [UmlPackage] — out of scope for this printer (the interpreter's grammar,
 *   which defines this wave's charter, does not support `packageOf` at all;
 *   a compiler-only implementation would additionally have to contend with
 *   recursive package members and `PackageBuilder`'s documented behaviour of
 *   silently dropping inline `extends`/`implements` on packaged classes). A
 *   `UmlPackage` present in [KumlDiagram.elements] is not printed as a
 *   builder call — a `// TODO` comment is emitted instead so the data loss is
 *   visible rather than silent.
 *
 * A deployment diagram ([dev.kuml.core.model.DiagramType.DEPLOYMENT]) is printed by [DeploymentDslPrinter] as
 * `deploymentDiagram { }`, a state diagram ([dev.kuml.core.model.DiagramType.STATE]) by [StateDiagramDslPrinter] as
 * `stateDiagram { }`; other diagram types than class, deployment and state diagrams are printed as class diagrams.
 *
 * Format:
 * ```
 * classDiagram(name = "X") {
 *     enumOf(name = "Color", id = "Color") {
 *         literal("RED", id = "Color::RED")
 *     }
 *     interfaceOf(name = "Greeter", id = "Greeter") {
 *         operation(name = "greet")
 *     }
 *     classOf(name = "Person", id = "Person") {
 *         stereotypes += "data"
 *         attribute(name = "name", type = "String")
 *         constraint(name = "hasName", body = "self.name->notEmpty()")
 *         layout { col = 0; row = 0 }
 *     }
 *     generalization(specificId = "Manager", generalId = "Person")
 *     realization(implementingId = "Greeter", interfaceId = "Person")
 *     association(sourceId = "Person", targetId = "Address") {
 *         target { multiplicity("0..*") }
 *     }
 *     dependency(clientId = "Person", supplierId = "Greeter")
 *     comment(text = "Free-standing note.", id = "cmt-1")
 * }
 * ```
 *
 * Classifiers are always printed with an explicit `id = "…"` argument so that
 * their identity survives the round-trip regardless of how the ID was
 * originally derived (auto-derived from the name, or an arbitrary ID from a
 * reverse-engineering importer). Relationships and association ends reference
 * those same IDs directly — never element names — so relationships never
 * dangle after a round-trip.
 */
public object UmlModelDslPrinter {
    public fun print(model: KumlModel): String {
        val diagram =
            model.root as? KumlDiagram
                ?: return "// model root is not a KumlDiagram — cannot serialize\n"
        return print(diagram)
    }

    /** Convenience overload for callers that already have a [KumlDiagram] (no wrapping [KumlModel]). */
    public fun print(diagram: KumlDiagram): String {
        if (diagram.type == dev.kuml.core.model.DiagramType.DEPLOYMENT) return DeploymentDslPrinter.print(diagram)
        if (diagram.type == dev.kuml.core.model.DiagramType.STATE) return StateDiagramDslPrinter.print(diagram)
        val sb = StringBuilder()
        val elements = diagram.elements

        // `layout { }` lives in `dev.kuml.core.dsl.layout`, which is NOT part of the
        // kUML script host's default imports (only `dev.kuml.core.dsl.*` itself is).
        // Emit the explicit import — but only when a grid hint is actually printed —
        // so plain scripts without layout hints stay import-free.
        if (hasAnyLayoutHints(elements)) {
            sb.appendLine("import dev.kuml.core.dsl.layout.layout")
        }
        sb.appendLine("classDiagram(name = ${quote(diagram.name)}) {")
        if ((diagram.config as? ClassDiagramConfig)?.showInheritedMembers == true) sb.appendLine("    showInheritedMembers = true")
        if ((diagram.config as? ClassDiagramConfig)?.showOperationDetails == false) sb.appendLine("    showOperationDetails = false")

        elements.filterIsInstance<UmlEnumeration>().forEach { e ->
            printEnum(sb = sb, e = e)
        }
        elements.filterIsInstance<UmlInterface>().forEach { i ->
            printInterface(sb = sb, i = i)
        }
        elements.filterIsInstance<UmlDataType>().forEach { d ->
            printDataType(sb = sb, d = d)
        }
        elements.filterIsInstance<UmlClass>().forEach { c ->
            printClass(sb = sb, c = c)
        }
        elements.filterIsInstance<UmlAssociationClass>().forEach { ac ->
            printAssociationClass(sb = sb, ac = ac)
        }
        elements.filterIsInstance<UmlPackage>().forEach { pkg ->
            printPackageTodo(sb = sb, pkg = pkg)
        }
        val sets = elements.filterIsInstance<UmlGeneralizationSet>()
        // A generalization is printed inside the block of the first set that lists it.
        val inSet = sets.flatMapTo(mutableSetOf()) { it.generalizationIds }
        elements.filterIsInstance<UmlGeneralization>().filter { it.id !in inSet }.forEach { g ->
            printGeneralization(sb = sb, g = g)
        }
        elements.filterIsInstance<UmlInterfaceRealization>().forEach { r ->
            printRealization(sb = sb, r = r)
        }
        elements.filterIsInstance<dev.kuml.uml.UmlRealization>().forEach { r ->
            sb.appendLine(
                "    realizationBetween(clientId = ${quote(r.clientId)}, supplierId = ${quote(r.supplierId)}, id = ${quote(r.id)})",
            )
        }
        elements.filterIsInstance<UmlAssociation>().forEach { a ->
            printAssociation(sb = sb, a = a)
        }
        elements.filterIsInstance<UmlDependency>().forEach { d ->
            printDependency(sb = sb, d = d)
        }
        elements.filterIsInstance<UmlSubstitution>().forEach { s ->
            sb.appendLine(
                "    substitution(clientId = ${quote(s.clientId)}, supplierId = ${quote(s.supplierId)}, id = ${quote(s.id)})",
            )
        }
        elements.filterIsInstance<UmlTemplateBinding>().forEach { b ->
            printTemplateBinding(sb = sb, binding = b)
        }
        printGeneralizationSets(sb = sb, sets = sets, elements = elements)
        printComments(sb = sb, elements = elements)

        sb.appendLine("}")
        return sb.toString()
    }

    // ── classifiers ────────────────────────────────────────────────────────

    /** `isAbstract` (when [withAbstract]), `isFinalSpecialization` and `isLeaf` lines of a classifier, only those that are set. */
    private fun printClassifierFlags(
        sb: StringBuilder,
        c: UmlClassifier,
        withAbstract: Boolean,
    ) {
        if (withAbstract && c.isAbstract) sb.appendLine("        isAbstract = true")
        if (c.isFinalSpecialization) sb.appendLine("        isFinalSpecialization = true")
        if (c.isLeaf) sb.appendLine("        isLeaf = true")
    }

    private fun printEnum(
        sb: StringBuilder,
        e: UmlEnumeration,
    ) {
        sb.appendLine("    enumOf(name = ${quote(e.name)}, id = ${quote(e.id)}) {")
        if (e.visibility != Visibility.PUBLIC) sb.appendLine("        visibility = Visibility.${e.visibility.name}")
        printClassifierFlags(sb = sb, c = e, withAbstract = true)
        stereotypesLines(s = e.stereotypes, indent = "        ").forEach(sb::appendLine)
        e.literals.forEach { lit ->
            sb.appendLine("        literal(${quote(lit.name)}, id = ${quote(lit.id)})")
        }
        e.templateParameters.forEach { printTemplateParameter(sb = sb, parameter = it, indent = "        ") }
        printLayoutHints(sb = sb, element = e, indent = "        ")
        sb.appendLine("    }")
    }

    private fun printInterface(
        sb: StringBuilder,
        i: UmlInterface,
    ) {
        sb.appendLine("    interfaceOf(name = ${quote(i.name)}, id = ${quote(i.id)}) {")
        if (i.visibility != Visibility.PUBLIC) sb.appendLine("        visibility = Visibility.${i.visibility.name}")
        printClassifierFlags(sb = sb, c = i, withAbstract = true)
        stereotypesLines(s = i.stereotypes, indent = "        ").forEach(sb::appendLine)
        i.attributes.forEach { printAttribute(sb = sb, p = it, indent = "        ") }
        i.operations.forEach { printOperation(sb = sb, o = it, indent = "        ") }
        printCollaborationUses(sb = sb, owner = i, features = i.attributes.map { it.name to it.id }, indent = "        ")
        i.templateParameters.forEach { printTemplateParameter(sb = sb, parameter = it, indent = "        ") }
        i.constraints.forEach { printConstraint(sb = sb, c = it, indent = "        ") }
        printLayoutHints(sb = sb, element = i, indent = "        ")
        sb.appendLine("    }")
    }

    private fun printDataType(
        sb: StringBuilder,
        d: UmlDataType,
    ) {
        sb.appendLine("    dataType(name = ${quote(d.name)}, id = ${quote(d.id)}) {")
        if (d.visibility != Visibility.PUBLIC) sb.appendLine("        visibility = Visibility.${d.visibility.name}")
        printClassifierFlags(sb = sb, c = d, withAbstract = true)
        stereotypesLines(s = d.stereotypes, indent = "        ").forEach(sb::appendLine)
        d.attributes.forEach { printAttribute(sb = sb, p = it, indent = "        ") }
        d.operations.forEach { printOperation(sb = sb, o = it, indent = "        ") }
        d.templateParameters.forEach { printTemplateParameter(sb = sb, parameter = it, indent = "        ") }
        d.constraints.forEach { printConstraint(sb = sb, c = it, indent = "        ") }
        printLayoutHints(sb = sb, element = d, indent = "        ")
        sb.appendLine("    }")
    }

    private fun printClass(
        sb: StringBuilder,
        c: UmlClass,
    ) {
        sb.appendLine("    classOf(name = ${quote(c.name)}, id = ${quote(c.id)}) {")
        if (c.visibility != Visibility.PUBLIC) sb.appendLine("        visibility = Visibility.${c.visibility.name}")
        printClassifierFlags(sb = sb, c = c, withAbstract = true)
        stereotypesLines(s = c.stereotypes, indent = "        ").forEach(sb::appendLine)
        c.attributes.forEach { printAttribute(sb = sb, p = it, indent = "        ") }
        c.operations.forEach { printOperation(sb = sb, o = it, indent = "        ") }
        c.parts.forEach { printPart(sb = sb, part = it, indent = "        ") }
        if (c.hasRowParts()) sb.appendLine("        partsLayout(PartsLayout.ROW)")
        printCollaborationUses(
            sb = sb,
            owner = c,
            features = c.parts.map { it.name to it.id } + c.attributes.map { it.name to it.id },
            indent = "        ",
        )
        c.templateParameters.forEach { printTemplateParameter(sb = sb, parameter = it, indent = "        ") }
        c.constraints.forEach { printConstraint(sb = sb, c = it, indent = "        ") }
        printLayoutHints(sb = sb, element = c, indent = "        ")
        sb.appendLine("    }")
    }

    /**
     * Emits an `associationClass(...)` call. `ends.size != 2` (never produced
     * by the DSL, but constructible for defensive-handling tests) prints a
     * `// TODO` marker instead of a broken call — see the class KDoc "Known
     * non-round-tripping fields" section.
     */
    private fun printAssociationClass(
        sb: StringBuilder,
        ac: UmlAssociationClass,
    ) {
        if (ac.ends.size != 2) {
            sb.appendLine(
                "    // TODO: UmlAssociationClass ${quote(ac.name)} (id = ${quote(ac.id)}) has " +
                    "${ac.ends.size} end(s) — n-ary association classes are not DSL-expressible.",
            )
            return
        }
        val srcId = ac.ends[0].typeId
        val tgtId = ac.ends[1].typeId
        sb.appendLine(
            "    associationClass(name = ${quote(ac.name)}, sourceId = ${quote(srcId)}, " +
                "targetId = ${quote(tgtId)}, id = ${quote(ac.id)}) {",
        )
        if (ac.visibility != Visibility.PUBLIC) sb.appendLine("        visibility = Visibility.${ac.visibility.name}")
        printClassifierFlags(sb = sb, c = ac, withAbstract = true)
        if (ac.aggregation != AggregationKind.NONE) sb.appendLine("        aggregation = AggregationKind.${ac.aggregation.name}")
        stereotypesLines(s = ac.stereotypes, indent = "        ").forEach(sb::appendLine)
        ac.attributes.forEach { printAttribute(sb = sb, p = it, indent = "        ") }
        ac.operations.forEach { printOperation(sb = sb, o = it, indent = "        ") }
        ac.templateParameters.forEach { printTemplateParameter(sb = sb, parameter = it, indent = "        ") }
        ac.constraints.forEach { printConstraint(sb = sb, c = it, indent = "        ") }
        endBody(ac.ends[0])?.let { sb.appendLine("        source { $it }") }
        endBody(ac.ends[1])?.let { sb.appendLine("        target { $it }") }
        printLayoutHints(sb = sb, element = ac, indent = "        ")
        sb.appendLine("    }")
    }

    /**
     * [UmlPackage] serialization is out of scope (see the class KDoc "Known
     * non-round-tripping fields" section) — emit a visible marker instead of
     * silently dropping the package and its members. Counts every nested
     * member recursively (not just direct children) so the marker reflects
     * the true blast radius: a package containing a handful of classes with
     * attributes/operations/constraints can otherwise disappear behind a
     * single innocuous-looking comment line, with no indication that dozens
     * of model elements were lost, not just the package wrapper itself.
     */
    private fun printPackageTodo(
        sb: StringBuilder,
        pkg: UmlPackage,
    ) {
        val lostCount = countNestedMembers(pkg)
        sb.appendLine(
            "    // TODO: UmlPackage ${quote(pkg.name)} (id = ${quote(pkg.id)}) not serialized — " +
                "packageOf is out of scope for UmlModelDslPrinter. " +
                "$lostCount nested member(s) (classifiers/attributes/operations/constraints, recursively) are NOT represented anywhere in this output.",
        )
    }

    /**
     * Recursively counts every member lost when a package is skipped: the
     * package's direct children, each classifier's own attributes/
     * operations/constraints, and members of any nested sub-package.
     */
    private fun countNestedMembers(pkg: UmlPackage): Int =
        pkg.members.sumOf { member ->
            1 +
                when (member) {
                    is UmlPackage -> countNestedMembers(member)
                    is UmlClass ->
                        member.attributes.size + member.operations.size + member.constraints.size + member.parts.size +
                            member.templateParameters.size + member.operations.sumOf { it.templateParameters.size } +
                            member.collaborationUses.size
                    is UmlInterface ->
                        member.attributes.size + member.operations.size + member.constraints.size +
                            member.templateParameters.size + member.operations.sumOf { it.templateParameters.size }
                    is UmlDataType ->
                        member.attributes.size + member.operations.size + member.constraints.size +
                            member.templateParameters.size + member.operations.sumOf { it.templateParameters.size }
                    is UmlEnumeration -> member.literals.size + member.templateParameters.size
                    else -> 0
                }
        }

    // ── features ───────────────────────────────────────────────────────────

    private fun printAttribute(
        sb: StringBuilder,
        p: UmlProperty,
        indent: String,
    ) {
        val multExpr =
            if (p.multiplicity != Multiplicity()) {
                "parseMultiplicity(${quote(multiplicityString(p.multiplicity))})"
            } else {
                null
            }
        val visArg = if (p.visibility != Visibility.PRIVATE) "visibility = Visibility.${p.visibility.name}" else null
        if (p.stereotypes.isEmpty()) {
            // Flat, single-expression form — valid because multiplicity/defaultValue/
            // isStatic/isReadOnly/visibility are all named parameters on the no-block
            // `attribute(...)` overload.
            val args = mutableListOf("name = ${quote(p.name)}", "type = ${typeArg(p.type)}")
            visArg?.let { args += it }
            multExpr?.let { args += "multiplicity = $it" }
            p.defaultValue?.let { args += "defaultValue = ${quote(it)}" }
            if (p.isStatic) args += "isStatic = true"
            if (p.isReadOnly) args += "isReadOnly = true"
            if (p.isDerived) args += "isDerived = true"
            p.redefinedProperty?.let { args += "redefinedProperty = ${quote(it)}" }
            if (p.isDerivedUnion) args += "isDerivedUnion = true"
            if (p.isID) args += "isID = true"
            if (p.subsettedProperties.isNotEmpty()) args += "subsets = listOf(${p.subsettedProperties.joinToString(", ") { quote(it) }})"
            if (p.isOrdered) args += "isOrdered = true"
            if (!p.isUnique) args += "isUnique = false"
            if (p.isLeaf) args += "isLeaf = true"
            sb.appendLine("$indent attribute(${args.joinToString(", ")})")
        } else {
            // Block form — required because `stereotypes` is only settable inside
            // the `AttributeBuilder` body, not as a named constructor argument.
            sb.appendLine("$indent attribute(name = ${quote(p.name)}, type = ${typeArg(p.type)}) {")
            visArg?.let { sb.appendLine("$indent    $it") }
            multExpr?.let { sb.appendLine("$indent    multiplicity = $it") }
            p.defaultValue?.let { sb.appendLine("$indent    defaultValue = ${quote(it)}") }
            if (p.isStatic) sb.appendLine("$indent    isStatic = true")
            if (p.isReadOnly) sb.appendLine("$indent    isReadOnly = true")
            if (p.isDerived) sb.appendLine("$indent    isDerived = true")
            p.redefinedProperty?.let { sb.appendLine("$indent    redefinedProperty = ${quote(it)}") }
            if (p.isDerivedUnion) sb.appendLine("$indent    isDerivedUnion = true")
            if (p.isID) sb.appendLine("$indent    isID = true")
            if (p.subsettedProperties.isNotEmpty()) {
                sb.appendLine("$indent    subsets = listOf(${p.subsettedProperties.joinToString(", ") { quote(it) }})")
            }
            if (p.isOrdered) sb.appendLine("$indent    isOrdered = true")
            if (!p.isUnique) sb.appendLine("$indent    isUnique = false")
            if (p.isLeaf) sb.appendLine("$indent    isLeaf = true")
            p.stereotypes.forEach { sb.appendLine("$indent    stereotypes += ${quote(it)}") }
            sb.appendLine("$indent }")
        }
    }

    private fun printOperation(
        sb: StringBuilder,
        o: UmlOperation,
        indent: String,
    ) {
        val visArg = if (o.visibility != Visibility.PUBLIC) "visibility = Visibility.${o.visibility.name}" else null
        val hasBody =
            o.returnType != null ||
                o.isAbstract ||
                o.isStatic ||
                o.isLeaf ||
                o.isQuery ||
                o.raisedExceptions.isNotEmpty() ||
                o.redefinedOperations.isNotEmpty() ||
                o.concurrency != CallConcurrencyKind.SEQUENTIAL ||
                o.parameterSets.isNotEmpty() ||
                o.methodIds.isNotEmpty() ||
                visArg != null ||
                o.parameters.isNotEmpty() ||
                o.templateParameters.isNotEmpty() ||
                o.stereotypes.isNotEmpty()
        if (!hasBody) {
            sb.appendLine("$indent operation(name = ${quote(o.name)})")
        } else {
            sb.appendLine("$indent operation(name = ${quote(o.name)}) {")
            visArg?.let { sb.appendLine("$indent    $it") }
            if (o.isStatic) sb.appendLine("$indent    isStatic = true")
            if (o.isAbstract) sb.appendLine("$indent    isAbstract = true")
            if (o.isLeaf) sb.appendLine("$indent    isLeaf = true")
            if (o.isQuery) sb.appendLine("$indent    isQuery = true")
            if (o.raisedExceptions.isNotEmpty()) {
                sb.appendLine("$indent    raisedExceptions = listOf(${o.raisedExceptions.joinToString(", ") { quote(it.name) }})")
            }
            if (o.redefinedOperations.isNotEmpty()) {
                sb.appendLine("$indent    redefines = listOf(${o.redefinedOperations.joinToString(", ") { quote(it) }})")
            }
            if (o.concurrency != CallConcurrencyKind.SEQUENTIAL) {
                sb.appendLine("$indent    concurrency = CallConcurrencyKind.${o.concurrency.name}")
            }
            if (o.methodIds.isNotEmpty()) {
                sb.appendLine("$indent    methodIds = listOf(${o.methodIds.joinToString(", ") { quote(it) }})")
            }
            o.templateParameters.forEach { printTemplateParameter(sb = sb, parameter = it, indent = "$indent    ") }
            o.parameters.forEach { printParameter(sb = sb, p = it, indent = "$indent   ") }
            o.parameterSets.forEach { printParameterSet(sb = sb, operation = o, set = it, indent = "$indent    ") }
            o.returnType?.let { sb.appendLine("$indent    returnType = ${typeRefExpr(it)}") }
            o.stereotypes.forEach { sb.appendLine("$indent    stereotypes += ${quote(it)}") }
            sb.appendLine("$indent }")
        }
    }

    internal fun printParameterSet(
        sb: StringBuilder,
        operation: UmlOperation,
        set: dev.kuml.uml.UmlParameterSet,
        indent: String,
    ) {
        val nameOf = operation.parameters.associate { it.id to it.name }
        val args = mutableListOf(quote(set.name))
        set.parameterIds.forEach { args += quote(nameOf[it] ?: it) }
        if (set.conditions.isNotEmpty()) args += "conditions = listOf(${set.conditions.joinToString(", ") { quote(it) }})"
        sb.appendLine("$indent parameterSet(${args.joinToString(", ")})")
    }

    /**
     * Emits `collaborationUse(...)` blocks and `representation(...)` (UML-0045). The collaboration is named by its id
     * (a classDiagram declares none), roles by id, targets by name when the name resolves back to the same feature.
     */
    private fun printCollaborationUses(
        sb: StringBuilder,
        owner: UmlCollaborationUseOwner,
        features: List<Pair<String, String>>,
        indent: String,
    ) {
        fun target(id: String): String {
            val name = features.firstOrNull { it.second == id }?.first.orEmpty()
            val resolvesBack = name.isNotEmpty() && features.firstOrNull { it.first == name }?.second == id
            return quote(if (resolvesBack) name else id)
        }
        owner.collaborationUses.forEach { use ->
            val visibility = if (use.visibility != Visibility.PUBLIC) "visibility = Visibility.${use.visibility.name}" else ""
            if (use.roleBindings.isEmpty() && visibility.isEmpty()) {
                sb.appendLine("${indent}collaborationUse(${quote(use.name)}, ${quote(use.typeId)})")
            } else {
                sb.appendLine("${indent}collaborationUse(${quote(use.name)}, ${quote(use.typeId)}) {")
                if (visibility.isNotEmpty()) sb.appendLine("$indent    $visibility")
                use.roleBindings.forEach { sb.appendLine("$indent    bind(${quote(it.roleId)}, ${target(it.targetId)})") }
                sb.appendLine("$indent}")
            }
        }
        owner.representationId?.let { rep ->
            val use = owner.collaborationUses.firstOrNull { it.id == rep }
            if (use != null) {
                sb.appendLine("${indent}representation(${quote(use.name)})")
            } else {
                sb.appendLine("$indent// TODO: representation ${quote(rep)} is not one of the collaboration uses — not represented")
            }
        }
    }

    private fun printPart(
        sb: StringBuilder,
        part: UmlPart,
        indent: String,
    ) {
        val args = mutableListOf<String>()
        if (part.name.isNotEmpty()) args += "name = ${quote(part.name)}"
        args += "type = ${typeArg(part.type)}"
        if (part.multiplicity != Multiplicity()) {
            args += "multiplicity = parseMultiplicity(${quote(multiplicityString(part.multiplicity))})"
        }
        args += "id = ${quote(part.id)}"
        sb.appendLine("$indent part(${args.joinToString(", ")})")
    }

    private fun printParameter(
        sb: StringBuilder,
        p: UmlParameter,
        indent: String,
    ) {
        val args = mutableListOf("name = ${quote(p.name)}", "type = ${typeArg(p.type)}")
        if (p.direction != ParameterDirection.IN) args += "direction = ParameterDirection.${p.direction.name}"
        p.defaultValue?.let { args += "defaultValue = ${quote(it)}" }
        if (p.multiplicity != Multiplicity()) args += "multiplicity = parseMultiplicity(${quote(multiplicityString(p.multiplicity))})"
        if (p.isOrdered) args += "isOrdered = true"
        if (!p.isUnique) args += "isUnique = false"
        p.effect?.let { args += "effect = ParameterEffectKind.${it.name}" }
        if (p.isException) args += "isException = true"
        if (p.isStream) args += "isStream = true"
        sb.appendLine("$indent parameter(${args.joinToString(", ")})")
    }

    /**
     * Emits an OCL/constraint attachment on the enclosing class or interface.
     *
     * [UmlConstraint.language] and constraint-level visibility are not
     * expressible via the `constraint(...)` DSL builder and are therefore not
     * round-tripped — see the class KDoc.
     */
    private fun printConstraint(
        sb: StringBuilder,
        c: UmlConstraint,
        indent: String,
    ) {
        val args = mutableListOf("name = ${quote(c.name)}", "body = ${quote(c.body)}")
        if (c.kind != UmlConstraintKind.Invariant) args += "kind = UmlConstraintKind.${c.kind.name}"
        c.contextOperation?.let { args += "contextOperation = ${quote(it)}" }
        sb.appendLine("$indent constraint(${args.joinToString(", ")})")
    }

    // ── relationships ──────────────────────────────────────────────────────

    private fun printGeneralization(
        sb: StringBuilder,
        g: UmlGeneralization,
    ) {
        sb.appendLine(
            "    generalization(specificId = ${quote(
                g.specificId,
            )}, generalId = ${quote(g.generalId)}${labelArg(g)}${substitutableArg(g)})",
        )
    }

    /** `style`, `constraints` and `powertypeText` of [set], only those that are set. */
    private fun printSetTextArgs(
        set: UmlGeneralizationSet,
        args: MutableList<String>,
    ) {
        fun text(key: String) = (set.metadata[key] as? KumlMetaValue.Text)?.value
        when (text(LayoutMetadataKeys.GENERALIZATION_SET_STYLE)) {
            "perArrow" -> args += "style = GeneralizationSetStyle.PER_ARROW"
            "firstArrow" -> args += "style = GeneralizationSetStyle.FIRST_ARROW"
            "crossLine" -> args += "style = GeneralizationSetStyle.CROSS_LINE"
        }
        text(LayoutMetadataKeys.GENERALIZATION_SET_CONSTRAINTS)?.let { args += "constraints = ${quote(it)}" }
        text(LayoutMetadataKeys.GENERALIZATION_SET_POWERTYPE_TEXT)?.let { args += "powertypeText = ${quote(it)}" }
    }

    private fun substitutableArg(g: UmlGeneralization): String = if (g.isSubstitutable) "" else ", isSubstitutable = false"

    private fun labelArg(g: UmlGeneralization): String =
        (g.metadata[LayoutMetadataKeys.GENERALIZATION_LABEL] as? KumlMetaValue.Text)?.value?.let { ", label = ${quote(it)}" }.orEmpty()

    private fun printGeneralizationSets(
        sb: StringBuilder,
        sets: List<UmlGeneralizationSet>,
        elements: List<KumlElement>,
    ) {
        val byId = elements.filterIsInstance<UmlGeneralization>().associateBy { it.id }
        val printed = mutableSetOf<String>()
        sets.forEach { set ->
            val args = mutableListOf<String>()
            if (set.name.isNotEmpty()) args += "name = ${quote(set.name)}"
            if (set.isCovering) args += "isCovering = true"
            if (set.isDisjoint) args += "isDisjoint = true"
            set.powertypeId?.let { args += "powertypeId = ${quote(it)}" }
            (set.metadata[LayoutMetadataKeys.SHARED_TARGET] as? KumlMetaValue.Flag)?.let { args += "sharedTarget = ${it.value}" }
            printSetTextArgs(set = set, args = args)
            args += "id = ${quote(set.id)}"
            sb.appendLine("    generalizationSet(${args.joinToString(", ")}) {")
            set.generalizationIds.forEach { memberId ->
                val g = byId[memberId]
                if (g != null && printed.add(memberId)) {
                    sb.appendLine(
                        "        generalization(specificId = ${quote(g.specificId)}, generalId = ${quote(g.generalId)}, " +
                            "id = ${quote(g.id)}${labelArg(g)}${substitutableArg(g)})",
                    )
                } else {
                    sb.appendLine("        include(generalizationId = ${quote(memberId)})")
                }
            }
            sb.appendLine("    }")
        }
    }

    private fun printRealization(
        sb: StringBuilder,
        r: UmlInterfaceRealization,
    ) {
        sb.appendLine("    realization(implementingId = ${quote(r.implementingId)}, interfaceId = ${quote(r.interfaceId)})")
    }

    internal fun printDependency(
        sb: StringBuilder,
        d: UmlDependency,
    ) {
        val args = mutableListOf("clientId = ${quote(d.clientId)}", "supplierId = ${quote(d.supplierId)}")
        d.name?.let { args += "name = ${quote(it)}" }
        sb.appendLine("    dependency(${args.joinToString(", ")})")
    }

    private fun printTemplateParameter(
        sb: StringBuilder,
        parameter: UmlTemplateParameter,
        indent: String,
    ) {
        val args = mutableListOf("name = ${quote(parameter.name)}")
        if (parameter.kind == UmlTemplateParameterKind.OPERATION) {
            parameter.parameteredElementId?.let { args += "parameteredElementId = ${quote(it)}" }
            parameter.default?.let { args += "default = ${quote(it)}" }
            parameter.parameterType?.let { args += "parameterType = ${quote(it)}" }
            sb.appendLine("${indent}operationTemplateParameter(${args.joinToString(", ")})")
            return
        }
        parameter.constrainingType?.let { args += "type = ${quote(it)}" }
        parameter.default?.let { args += "default = ${quote(it)}" }
        parameter.parameterType?.let { args += "parameterType = ${quote(it)}" }
        if (parameter.constrainingClassifierIds.isNotEmpty()) {
            args += "constrainedByIds = listOf(${parameter.constrainingClassifierIds.joinToString(", ") { quote(it) }})"
        }
        if (!parameter.allowSubstitutable) args += "allowSubstitutable = false"
        sb.appendLine("${indent}templateParameter(${args.joinToString(", ")})")
    }

    private fun printTemplateBinding(
        sb: StringBuilder,
        binding: UmlTemplateBinding,
    ) {
        val args = mutableListOf("boundId = ${quote(binding.boundId)}", "templateId = ${quote(binding.templateId)}")
        if (binding.substitutions.isNotEmpty()) {
            val pairs = binding.substitutions.joinToString(", ") { "${quote(it.formal)} to ${quote(it.actual)}" }
            args += "substitutions = listOf($pairs)"
        }
        args += "id = ${quote(binding.id)}"
        if (binding.isBoundName()) args += "style = TemplateBindingStyle.BOUND_NAME"
        sb.appendLine("    templateBinding(${args.joinToString(", ")})")
    }

    private fun printAssociation(
        sb: StringBuilder,
        a: UmlAssociation,
    ) {
        if (a.ends.size < 2) return
        if (a.ends.size > 2) {
            val name = a.name?.let { "name = ${quote(it)}, " }.orEmpty()
            sb.appendLine("    naryAssociation(${name}id = ${quote(a.id)}) {")
            a.ends.forEach { end ->
                val args = mutableListOf("typeId = ${quote(end.typeId)}")
                end.role?.let { args += "role = ${quote(it)}" }
                if (end.multiplicityExplicit) args += "multiplicity = ${quote(multiplicityString(end.multiplicity))}"
                if (!end.navigable) args += "navigable = false"
                sb.appendLine("        end(${args.joinToString(", ")})")
            }
            sb.appendLine("    }")
            return
        }
        val srcId = a.ends[0].typeId
        val tgtId = a.ends[1].typeId
        val srcBody = endBody(a.ends[0])
        val tgtBody = endBody(a.ends[1])
        val hasName = a.name != null
        val hasAggregation = a.aggregation != AggregationKind.NONE
        val hasStereotypes = a.stereotypes.isNotEmpty()
        if (srcBody == null && tgtBody == null && !hasName && !hasAggregation && !hasStereotypes) {
            sb.appendLine("    association(sourceId = ${quote(srcId)}, targetId = ${quote(tgtId)})")
        } else {
            sb.appendLine("    association(sourceId = ${quote(srcId)}, targetId = ${quote(tgtId)}) {")
            if (hasName) sb.appendLine("        name = ${quote(a.name!!)}")
            if (hasAggregation) sb.appendLine("        aggregation = AggregationKind.${a.aggregation.name}")
            stereotypesLines(s = a.stereotypes, indent = "        ").forEach(sb::appendLine)
            srcBody?.let { sb.appendLine("        source { $it }") }
            tgtBody?.let { sb.appendLine("        target { $it }") }
            sb.appendLine("    }")
        }
    }

    /**
     * Builds the `source { … }` / `target { … }` body for one association end,
     * or `null` if the end is entirely default (implicit multiplicity `1`, navigable,
     * no role) and needs no block at all.
     *
     * Multiple parts are joined with `; ` onto a single line — valid Kotlin
     * (semicolon-separated statements) and keeps the existing single-line
     * `source { multiplicity("...") }` style intact for the common one-part case.
     */
    private fun endBody(end: UmlAssociationEnd): String? {
        val parts = mutableListOf<String>()
        if (end.multiplicity != Multiplicity() ||
            end.multiplicityExplicit
        ) {
            parts += "multiplicity(${quote(multiplicityString(end.multiplicity))})"
        }
        if (!end.navigable) parts += "navigable = false"
        if (end.ownedByClassifier) parts += "ownedByClassifier = true"
        end.role?.let { parts += "role = ${quote(it)}" }
        end.qualifiers.forEach { parts += "qualifier(${quote(it.name)}, ${typeArg(it.type)})" }
        return if (parts.isEmpty()) null else parts.joinToString("; ")
    }

    // ── comments ───────────────────────────────────────────────────────────

    /**
     * Emits every free-standing or anchored [UmlComment] in [elements].
     *
     * Anchors are derived by grouping the diagram's [UmlCommentLink]s by
     * `commentId`, preserving first-seen order. [UmlCommentLink] itself has no
     * standalone DSL builder — it is entirely consumed here and must **not**
     * also be dispatched as if it were a printable relationship.
     *
     * The comment `id` is always emitted explicitly: [UmlComment] IDs are
     * derived from a running index over the container's taken-ID set, so
     * omitting `id` would let re-parsing assign a different index and break
     * equality.
     *
     * Anchors are passed via the named `anchors = arrayOf(...)` parameter
     * (rather than positional vararg strings mixed with the trailing named
     * `id = ...`) — an unambiguous, fully-named call form that is guaranteed
     * legal Kotlin regardless of how many anchors are present.
     */
    internal fun printComments(
        sb: StringBuilder,
        elements: List<KumlElement>,
    ) {
        val linksByComment = elements.filterIsInstance<UmlCommentLink>().groupBy({ it.commentId }, { it.annotatedElementId })
        elements.filterIsInstance<UmlComment>().forEach { c ->
            val anchors = linksByComment[c.id].orEmpty()
            val args = mutableListOf("text = ${quote(c.body)}")
            if (anchors.isNotEmpty()) {
                args += "anchors = arrayOf(${anchors.joinToString(", ") { quote(it) }})"
            }
            args += "id = ${quote(c.id)}"
            if (c.kind != NoteKind.NOTE) args += "kind = NoteKind.${c.kind.name}"
            c.placement?.let { args += "placement = NotePlacement.${it.name}" }
            c.pin?.let { args += "pin = ${it.toDsl()}" }
            sb.appendLine("    comment(${args.joinToString(", ")})")
        }
    }

    // ── layout hints (grid drag-and-drop round-trip) ────────────────────────

    /**
     * Emits a `layout { … }` block for [element] when its metadata carries any
     * `kuml.layout.*` grid keys. Reads the same [LayoutMetadataKeys] that
     * `dev.kuml.layout.bridge.LayoutHintWriter` writes, so a script printed
     * here and re-rendered reflects the same grid placement.
     */
    private fun printLayoutHints(
        sb: StringBuilder,
        element: UmlNamedElement,
        indent: String,
    ) {
        val meta = element.metadata
        val col = meta.intValue(LayoutMetadataKeys.GRID_COL)
        val row = meta.intValue(LayoutMetadataKeys.GRID_ROW)
        val colSpan = meta.intValue(LayoutMetadataKeys.GRID_COL_SPAN)
        val rowSpan = meta.intValue(LayoutMetadataKeys.GRID_ROW_SPAN)
        val pinned = (meta[LayoutMetadataKeys.PINNED] as? KumlMetaValue.Flag)?.value ?: false
        if (col == null && row == null && colSpan == null && rowSpan == null && !pinned) return
        sb.appendLine("$indent layout {")
        col?.let { sb.appendLine("$indent    col = $it") }
        row?.let { sb.appendLine("$indent    row = $it") }
        colSpan?.let { sb.appendLine("$indent    colSpan = $it") }
        rowSpan?.let { sb.appendLine("$indent    rowSpan = $it") }
        if (pinned) sb.appendLine("$indent    pinned = true")
        sb.appendLine("$indent }")
    }

    /** `true` if any [UmlNamedElement] in [elements] carries a `kuml.layout.*` grid key. */
    private fun hasAnyLayoutHints(elements: List<KumlElement>): Boolean =
        elements.filterIsInstance<UmlNamedElement>().any { el ->
            val m = el.metadata
            m.containsKey(LayoutMetadataKeys.GRID_COL) ||
                m.containsKey(LayoutMetadataKeys.GRID_ROW) ||
                m.containsKey(LayoutMetadataKeys.GRID_COL_SPAN) ||
                m.containsKey(LayoutMetadataKeys.GRID_ROW_SPAN) ||
                m.containsKey(LayoutMetadataKeys.PINNED)
        }

    private fun Map<String, KumlMetaValue>.intValue(key: String): Int? = (this[key] as? KumlMetaValue.Integer)?.value?.toInt()

    // ── helpers ────────────────────────────────────────────────────────────

    private fun stereotypesLines(
        s: List<String>,
        indent: String,
    ): List<String> = s.map { "$indent stereotypes += ${quote(it)}" }

    private fun multiplicityString(m: Multiplicity): String = multiplicityLabel(multiplicity = m, explicit = true)!!

    /**
     * Renders a `type = …` argument value for the string-or-[UmlTypeRef]
     * overloads (`attribute`, `parameter`). Uses the plain quoted-string form
     * (matching the existing, pre-this-wave output) when [UmlTypeRef.referencedId]
     * is `null`; otherwise falls back to the explicit `typeRef(name, referencedId
     * = …)` call so a classifier-typed attribute/parameter round-trips its
     * referenced-ID link instead of silently losing it.
     */
    private fun typeArg(t: UmlTypeRef): String {
        val refId = t.referencedId
        return if (refId != null) typeRefExpr(t) else quote(t.name)
    }

    /** Renders a `typeRef(...)` expression — used for `returnType = …` and [typeArg]. */
    private fun typeRefExpr(t: UmlTypeRef): String {
        val refId = t.referencedId
        return if (refId != null) {
            "typeRef(${quote(t.name)}, referencedId = ${quote(refId)})"
        } else {
            "typeRef(${quote(t.name)})"
        }
    }

    /**
     * Quotes [s] as a Kotlin string literal, escaping backslash, double-quote,
     * `$` (template interpolation), and the common whitespace control
     * characters so free text (constraint bodies, comment text — both
     * effectively adversarial user/CRDT input) round-trips byte-identical
     * through the compiler. Other ISO control and bidi characters are written
     * as `\uXXXX`, so that a printed script cannot steer a terminal.
     */
    internal fun quote(s: String): String =
        buildString {
            append('"')
            for (ch in s) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '$' -> append("\\$")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    // Not U+2028/2029: they are harmless inside a string literal.
                    else ->
                        if (ch.isISOControl() || isBidiControl(ch)) {
                            append("\\u").append(ch.code.toString(16).padStart(length = 4, padChar = '0'))
                        } else {
                            append(ch)
                        }
                }
            }
            append('"')
        }

    private fun isBidiControl(ch: Char): Boolean =
        ch == '\u061C' || ch == '\u200E' || ch == '\u200F' || ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069'
}
