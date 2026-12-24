package dev.kuml.codegen.java

import dev.kuml.codegen.api.KumlCodeGenerator
import dev.kuml.codegen.api.SafeOutput
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.withOwnedEndAttributes
import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.File

private val logger = KotlinLogging.logger {}

/**
 * V1.1.4 — Java POJO Code Generator.
 *
 * Optionen via `options`-Map:
 *  - `package`    — Java-Paket (z.B. `com.example.domain`). Default: kein Paket (flach).
 *  - `java-style` — `pojo` (default) / `records` / `lombok`.
 *
 * Schreibt für jede `UmlClass`/`UmlInterface`/`UmlEnumeration` eine `.java`-
 * Datei in eine echte Paket-Verzeichnisstruktur (`outputDir/com/example/User.java`).
 *
 * Klasseneigene Assoziationsenden (`ownedByClassifier`) werden zu Feldern der besitzenden Klasse.
 *
 * Stereotyp-aware: JavaEE-Stereotypen werden als JPA-Annotations ausgegeben.
 * `«Transient»`/`«Internal»` schließen Properties aus.
 */
public class JavaCodeGenerator : KumlCodeGenerator {
    override val id: String = "java"
    override val displayName: String = "Java (POJOs, Records, or Lombok)"

    override fun generate(
        diagram: KumlDiagram,
        outputDir: File,
        options: Map<String, String>,
    ): List<File> {
        val pkg = options["package"]?.takeIf { it.isNotBlank() }?.let(SafeOutput::requirePackageName)
        val style = JavaStyle.from(options["java-style"] ?: "pojo")

        outputDir.mkdirs()
        val index = ModelIndex.build(roots = diagram.elements, rootPackage = pkg)

        val written = mutableListOf<File>()
        // Collaboration uses and representation (UML-0045) and node and artifact instances (UML-0055) are modelling-level
        // notation and are deliberately not generated. Classifiers inside packages get their own package directory.
        for (placed in index.placed) {
            val packageDir =
                placed.packageName?.let {
                    SafeOutput.resolveInside(root = outputDir, relative = placed.pkg.joinToString(File.separator))
                } ?: outputDir
            packageDir.mkdirs()
            val ctx = Ctx(index = index, placed = placed, packageDir = packageDir, style = style)
            val file: File =
                when (val element = placed.element) {
                    is UmlClass -> renderClass(cls = element.withOwnedEndAttributes(diagram.elements), ctx = ctx)
                    // A data type is generated like a value class: a record, a POJO or a Lombok class by [style].
                    is UmlDataType -> renderClass(cls = element.asClass(), ctx = ctx)
                    is UmlInterface -> renderInterface(iface = element, ctx = ctx)
                    is UmlEnumeration -> renderEnum(en = element, ctx = ctx)
                    else -> continue
                }
            written += file
        }
        return written
    }

    /** Everything one rendered file needs to know about the model around it. */
    private class Ctx(
        val index: ModelIndex,
        val placed: Placed,
        val packageDir: File,
        val style: JavaStyle,
    )

    private fun UmlDataType.asClass(): UmlClass =
        UmlClass(
            id = id,
            name = name,
            visibility = visibility,
            isAbstract = isAbstract,
            attributes = attributes,
            operations = operations,
            constraints = constraints,
            stereotypes = stereotypes,
            appliedStereotypes = appliedStereotypes,
        )

    private fun opKey(op: UmlOperation): String =
        op.name + op.parameters.filter { it.direction != ParameterDirection.RETURN }.joinToString(",", "(", ")") { it.type.name }

    private fun fileFor(ctx: Ctx): File =
        SafeOutput.resolveInside(
            root = ctx.packageDir,
            relative = "${SafeOutput.requireIdentifier(name = ctx.placed.name, what = "class name")}.java",
        )

    /** `package` and `import` lines; imports are only generated for classifiers of other packages. */
    private fun StringBuilder.appendPackageAndImports(
        ctx: Ctx,
        types: List<UmlTypeRef>,
    ) {
        ctx.placed.packageName?.let { appendLine("package $it;").appendLine() }
        val imports = sortedSetOf<String>()
        val taken = mutableMapOf<String, String>()
        for (t in types) {
            val target = ctx.index.resolve(t) ?: continue
            val targetPkg = target.packageName ?: continue
            if (targetPkg == ctx.placed.packageName) continue
            val qualified = target.qualifiedName
            val previous = taken.putIfAbsent(target.name, qualified)
            if (previous == null) imports += qualified
        }
        if (imports.isNotEmpty()) {
            imports.forEach { appendLine("import $it;") }
            appendLine()
        }
    }

    private fun typeRefsOf(ops: List<UmlOperation>): List<UmlTypeRef> =
        ops.flatMap { op -> listOfNotNull(op.returnType) + op.parameters.map { it.type } }

    // ── Class ────────────────────────────────────────────────────────────────

    private fun renderClass(
        cls: UmlClass,
        ctx: Ctx,
    ): File {
        val style = ctx.style
        val index = ctx.index
        val placed = ctx.placed
        val visibleAttrs =
            cls.attributes.filterNot { JavaStereotypeMapper.isExcluded(it.appliedStereotypes) }
        val file = fileFor(ctx)

        val superClass = if (style == JavaStyle.RECORDS) null else index.superClass(placed)
        val ignored =
            index.ignoredSuperClasses(placed) +
                (if (style == JavaStyle.RECORDS) listOfNotNull(index.superClass(placed)) else emptyList())
        val interfaces = index.interfaces(placed)
        val ancestors = index.superClassChain(placed)
        val declared = cls.operations.map(::opKey).toSet() + ancestors.flatMap { a -> a.operations.map(::opKey) }
        val interfaceOps = index.inheritedInterfaceOperations(placed)
        val interfaceKeys = interfaceOps.map(::opKey).toSet()
        val publicInherited = ancestors.flatMap { a -> a.operations.filter { it.visibility == Visibility.PUBLIC }.map(::opKey) }.toSet()
        val stubs =
            if (cls.isAbstract) {
                emptyList()
            } else {
                interfaceOps.filter { opKey(it) !in declared }.distinctBy(::opKey)
            }

        val sb = StringBuilder()
        sb.appendLine("// Generated by kUML — do not edit by hand.")
        val types =
            visibleAttrs.map { it.type } + typeRefsOf(cls.operations) + typeRefsOf(stubs) +
                listOfNotNull(superClass?.let { UmlTypeRef(name = it.name, referencedId = it.id) }) +
                interfaces.map { UmlTypeRef(name = it.name, referencedId = it.id) }
        sb.appendPackageAndImports(ctx = ctx, types = types)

        // Class-level annotations from stereotypes
        for (stereo in cls.appliedStereotypes) {
            JavaStereotypeMapper.toAnnotation(stereo)?.let { sb.appendLine(it) }
        }
        if (style == JavaStyle.LOMBOK) {
            sb.appendLine("@lombok.Data")
            if (superClass != null) {
                sb.appendLine("@lombok.EqualsAndHashCode(callSuper = true)")
                sb.appendLine("@lombok.ToString(callSuper = true)")
            }
            sb.appendLine("@lombok.NoArgsConstructor")
            sb.appendLine("@lombok.AllArgsConstructor")
        }
        for (extra in ignored) {
            sb.appendLine("// kUML: additional superclass ${extra.name} ignored (${style.ignoreReason()})")
        }
        if (ignored.isNotEmpty()) logger.warn { "Class '${placed.name.take(64)}': ${ignored.size} additional superclass(es) ignored." }

        val implementsClause = if (interfaces.isEmpty()) "" else " implements " + interfaces.joinToString(", ") { it.name }
        val extendsClause = superClass?.let { " extends ${it.name}" }.orEmpty()
        val publicKeys = interfaceKeys + publicInherited

        // Class declaration — records get a different head
        val abstractMod = if (cls.isAbstract) "abstract " else ""
        if (style == JavaStyle.RECORDS) {
            // Records can't be abstract; if isAbstract, fall back to POJO style declaration
            // (we keep behavior simple and still emit a record — abstract is rare for value types).
            val params =
                visibleAttrs.joinToString(", ") {
                    "${JavaTypeMapper.toJavaType(typeRef = it.type, multiplicity = it.multiplicity)} ${it.name}"
                }
            val needsBody = stubs.isNotEmpty() || cls.operations.any { opKey(it) in interfaceKeys }
            if (needsBody) {
                sb.appendLine("public record ${cls.name}($params)$implementsClause {").appendLine()
                renderOperations(sb = sb, operations = cls.operations.filter { opKey(it) in interfaceKeys }, publicKeys = publicKeys)
                renderStubs(sb = sb, stubs = stubs)
                sb.appendLine("}")
            } else {
                sb.appendLine("public record ${cls.name}($params)$implementsClause {}")
            }
        } else {
            sb.append("public ${abstractMod}class ${cls.name}$extendsClause$implementsClause")
            sb.appendLine(" {").appendLine()
            when (style) {
                JavaStyle.POJO -> renderPojoBody(sb = sb, cls = cls, attrs = visibleAttrs)
                JavaStyle.LOMBOK -> renderLombokBody(sb = sb, attrs = visibleAttrs)
                JavaStyle.RECORDS -> Unit // already emitted above
            }
            // Operations as TODO method stubs
            renderOperations(sb = sb, operations = cls.operations, publicKeys = publicKeys)
            renderStubs(sb = sb, stubs = stubs)
            sb.appendLine("}")
        }

        file.writeText(sb.toString())
        return file
    }

    private fun JavaStyle.ignoreReason(): String =
        if (this ==
            JavaStyle.RECORDS
        ) {
            "records cannot extend a class"
        } else {
            "Java has single inheritance"
        }

    private fun renderPojoBody(
        sb: StringBuilder,
        cls: UmlClass,
        attrs: List<UmlProperty>,
    ) {
        // Fields
        for (attr in attrs) {
            for (stereo in attr.appliedStereotypes) {
                JavaStereotypeMapper.toAnnotation(stereo)?.let { sb.appendLine("    $it") }
            }
            val type = JavaTypeMapper.toJavaType(typeRef = attr.type, multiplicity = attr.multiplicity)
            sb.appendLine("    private $type ${attr.name};")
        }
        sb.appendLine()

        // No-args constructor
        sb.appendLine("    public ${cls.name}() {}").appendLine()

        // All-args constructor
        if (attrs.isNotEmpty()) {
            val params =
                attrs.joinToString(", ") {
                    "${JavaTypeMapper.toJavaType(typeRef = it.type, multiplicity = it.multiplicity)} ${it.name}"
                }
            sb.appendLine("    public ${cls.name}($params) {")
            for (a in attrs) sb.appendLine("        this.${a.name} = ${a.name};")
            sb.appendLine("    }").appendLine()
        }

        // Getters / Setters
        for (attr in attrs) {
            val type = JavaTypeMapper.toJavaType(typeRef = attr.type, multiplicity = attr.multiplicity)
            val cap = attr.name.replaceFirstChar { it.uppercaseChar() }
            sb.appendLine("    public $type get$cap() { return ${attr.name}; }")
            sb.appendLine("    public void set$cap($type ${attr.name}) { this.${attr.name} = ${attr.name}; }")
            sb.appendLine()
        }
    }

    private fun renderLombokBody(
        sb: StringBuilder,
        attrs: List<UmlProperty>,
    ) {
        sb.appendLine("    // @lombok.Data generates getters, setters, equals, hashCode, toString")
        for (attr in attrs) {
            for (stereo in attr.appliedStereotypes) {
                JavaStereotypeMapper.toAnnotation(stereo)?.let { sb.appendLine("    $it") }
            }
            val type = JavaTypeMapper.toJavaType(typeRef = attr.type, multiplicity = attr.multiplicity)
            sb.appendLine("    private $type ${attr.name};")
        }
        sb.appendLine()
    }

    private fun renderOperations(
        sb: StringBuilder,
        operations: List<UmlOperation>,
        publicKeys: Set<String> = emptySet(),
    ) {
        for (op in operations) {
            // An operation that implements or overrides a public one must not weaken its access.
            val modifier =
                when {
                    opKey(op) in publicKeys -> "public "
                    op.visibility == Visibility.UNSPECIFIED -> ""
                    else -> "${op.visibility.toJavaModifier()} "
                }
            appendStub(sb = sb, op = op, modifier = modifier)
        }
    }

    /** Stubs for interface operations a concrete class does not declare itself. */
    private fun renderStubs(
        sb: StringBuilder,
        stubs: List<UmlOperation>,
    ) {
        for (op in stubs) appendStub(sb = sb, op = op, modifier = "public ")
    }

    private fun appendStub(
        sb: StringBuilder,
        op: UmlOperation,
        modifier: String,
    ) {
        sb.appendLine("    $modifier${javaReturnType(op)} ${op.name}(${javaParams(op)}) {")
        sb.appendLine("        throw new UnsupportedOperationException(\"Not implemented yet\");")
        sb.appendLine("    }").appendLine()
    }

    private fun javaReturnType(op: UmlOperation): String =
        if (op.returnType == null) {
            "void"
        } else {
            JavaTypeMapper.toJavaType(typeRef = op.returnType!!, multiplicity = Multiplicity(lower = 1, upper = 1))
        }

    private fun javaParams(op: UmlOperation): String =
        op.parameters
            .filter { it.direction != ParameterDirection.RETURN }
            .joinToString(", ") {
                "${JavaTypeMapper.toJavaType(typeRef = it.type, multiplicity = Multiplicity(lower = 1, upper = 1))} ${it.name}"
            }

    // ── Interface ────────────────────────────────────────────────────────────

    private fun renderInterface(
        iface: UmlInterface,
        ctx: Ctx,
    ): File {
        val file = fileFor(ctx)
        val parents = ctx.index.interfaces(ctx.placed)
        val sb = StringBuilder()
        sb.appendLine("// Generated by kUML — do not edit by hand.")
        sb.appendPackageAndImports(
            ctx = ctx,
            types = typeRefsOf(iface.operations) + parents.map { UmlTypeRef(name = it.name, referencedId = it.id) },
        )
        for (stereo in iface.appliedStereotypes) {
            JavaStereotypeMapper.toAnnotation(stereo)?.let { sb.appendLine(it) }
        }
        val extendsClause = if (parents.isEmpty()) "" else " extends " + parents.joinToString(", ") { it.name }
        sb.appendLine("public interface ${iface.name}$extendsClause {").appendLine()
        for (op in iface.operations) {
            sb.appendLine("    ${javaReturnType(op)} ${op.name}(${javaParams(op)});")
        }
        sb.appendLine("}")
        file.writeText(sb.toString())
        return file
    }

    // ── Enum ─────────────────────────────────────────────────────────────────

    private fun renderEnum(
        en: UmlEnumeration,
        ctx: Ctx,
    ): File {
        val file = fileFor(ctx)
        val sb = StringBuilder()
        sb.appendLine("// Generated by kUML — do not edit by hand.")
        ctx.placed.packageName?.let { sb.appendLine("package $it;").appendLine() }
        sb.appendLine("public enum ${en.name} {")
        sb.appendLine(en.literals.joinToString(",\n") { "    ${it.name}" })
        sb.appendLine("}")
        file.writeText(sb.toString())
        return file
    }

    private fun Visibility.toJavaModifier(): String =
        when (this) {
            Visibility.PUBLIC -> "public"
            Visibility.PROTECTED -> "protected"
            Visibility.PRIVATE -> "private"
            Visibility.PACKAGE -> "" // package-private: no modifier
            Visibility.UNSPECIFIED -> "" // no modifier: effectively package-private in Java
        }
}

internal enum class JavaStyle {
    POJO,
    RECORDS,
    LOMBOK,
    ;

    companion object {
        fun from(raw: String): JavaStyle =
            when (raw.lowercase()) {
                "pojo" -> POJO
                "records", "record" -> RECORDS
                "lombok" -> LOMBOK
                else -> error("Unknown java-style: '$raw'. Allowed: pojo, records, lombok.")
            }
    }
}
