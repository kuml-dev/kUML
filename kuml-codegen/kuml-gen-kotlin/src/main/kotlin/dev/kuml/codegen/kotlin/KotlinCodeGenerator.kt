package dev.kuml.codegen.kotlin

import dev.kuml.codegen.api.KumlCodeGenerator
import dev.kuml.codegen.api.SafeOutput
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.Multiplicity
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
 * Built-in Kotlin code generator for kUML class diagrams.
 *
 * Generates idiomatic Kotlin source files from UML classifiers:
 * - [UmlClass] → `data class` / `class` / `abstract class`
 * - [UmlInterface] → `interface`
 * - [UmlEnumeration] → `enum class`
 *
 * Relationships:
 * - [UmlGeneralization] → `: SuperClass()` / `: SuperInterface`
 * - [UmlInterfaceRealization] → `: Interface`
 *
 * Association ends owned by a class ([dev.kuml.uml.UmlAssociationEnd.ownedByClassifier]) become properties of it.
 *
 * Multiplicity:
 * - `(1,1)` → `TypeName`
 * - `(0,1)` → `TypeName?`
 * - `(0,*)` or `(1,*)` → `List<TypeName>`
 */
public class KotlinCodeGenerator : KumlCodeGenerator {
    override val id: String = "kotlin"
    override val displayName: String = "Kotlin (Data Classes)"

    override fun generate(
        diagram: KumlDiagram,
        outputDir: File,
        options: Map<String, String>,
    ): List<File> {
        val packageName = options["package"]?.takeIf { it.isNotBlank() }?.let(SafeOutput::requirePackageName)
        outputDir.mkdirs()

        val index = ModelIndex.build(roots = diagram.elements, rootPackage = packageName)

        // The classes as they are generated (owned association ends included), by ID: the constructor of a subclass
        // passes the parameters of its superclass through, so the superclass has to be known before rendering.
        val effective: Map<String, UmlClass> =
            index.placed
                .mapNotNull { p ->
                    when (val e = p.element) {
                        is UmlClass -> p.id to e.withOwnedEndAttributes(diagram.elements)
                        is UmlDataType -> p.id to e.asClass()
                        else -> null
                    }
                }.toMap()
        val parentIds = index.placed.mapNotNull { index.superClass(it)?.id }.toSet()
        val model = Model(index = index, effective = effective, hasChildren = parentIds)

        val written = mutableListOf<File>()

        // Collaboration uses and representation (UML-0045) and node and artifact instances (UML-0055) are modelling-level
        // notation and are deliberately not generated.
        for (placed in index.placed) {
            val code =
                when (val element = placed.element) {
                    is UmlClass, is UmlDataType ->
                        generateClass(
                            cls = effective.getValue(placed.id),
                            placed = placed,
                            model = model,
                            allowDataClass = element is UmlClass || index.superClass(placed) == null,
                        )
                    is UmlInterface -> generateInterface(iface = element, placed = placed, model = model)
                    is UmlEnumeration -> generateEnum(enum = element, packageName = placed.packageName)
                    else -> continue
                }
            val fileBase = SafeOutput.requireIdentifier(name = placed.name.capitalizeFirst(), what = "class name of element '${placed.id}'")
            // Classifiers in model packages get a package directory; the `package` option alone keeps the flat layout.
            val dir =
                if (placed.modelDepth > 0) {
                    SafeOutput.resolveInside(root = outputDir, relative = placed.pkg.joinToString(File.separator)).also { it.mkdirs() }
                } else {
                    outputDir
                }
            val file = SafeOutput.resolveInside(root = dir, relative = "$fileBase.kt")
            file.writeText(code)
            written += file
        }

        return written
    }

    /** What the rendering of one classifier needs to know about the model around it. */
    private class Model(
        val index: ModelIndex,
        val effective: Map<String, UmlClass>,
        val hasChildren: Set<String>,
    )

    /** A constructor parameter: [passThrough] ones belong to a superclass and are only handed on. */
    private class CtorParam(
        val prop: UmlProperty,
        val passThrough: Boolean,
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

    private fun opKey(op: UmlOperation): String = op.name + op.parameters.joinToString(",", "(", ")") { it.type.name }

    /** All constructor parameters of [placed]: those of its superclass (passed through) first, then its own attributes. */
    private fun ctorParams(
        placed: Placed,
        model: Model,
    ): List<CtorParam> {
        val inherited =
            model.index
                .superClass(placed)
                ?.let { sup ->
                    ctorParams(placed = sup, model = model).map { CtorParam(prop = it.prop, passThrough = true) }
                }.orEmpty()
        val taken = inherited.map { it.prop.name }.toSet()
        val own =
            model.effective
                .getValue(
                    placed.id,
                ).attributes
                .filter { it.name !in taken }
                .map { CtorParam(prop = it, passThrough = false) }
        return inherited + own
    }

    private fun generateClass(
        cls: UmlClass,
        placed: Placed,
        model: Model,
        allowDataClass: Boolean,
    ): String {
        val index = model.index
        val superClass = index.superClass(placed)
        val ignored = index.ignoredSuperClasses(placed)
        val interfaces = index.interfaces(placed)
        val ancestors = index.superClassChain(placed)
        val params = ctorParams(placed = placed, model = model)
        val inheritedParams = params.filter { it.passThrough }
        val hasChildren = placed.id in model.hasChildren

        val ancestorOps = ancestors.flatMap { it.operations }.map(::opKey).toSet()
        val interfaceOps = index.inheritedInterfaceOperations(placed)
        val interfaceKeys = interfaceOps.map(::opKey).toSet()
        val declared = cls.operations.map(::opKey).toSet() + ancestorOps
        val stubs =
            if (cls.isAbstract) emptyList() else interfaceOps.filter { opKey(it) !in declared }.distinctBy(::opKey)
        val overridden = ancestorOps + interfaceKeys

        val isDataClass =
            allowDataClass &&
                !cls.isAbstract &&
                !hasChildren &&
                inheritedParams.isEmpty() &&
                cls.attributes.isNotEmpty() &&
                cls.operations.isEmpty() &&
                stubs.isEmpty()
        val classKeyword =
            when {
                cls.isAbstract -> "abstract class"
                isDataClass -> "data class"
                hasChildren -> "open class"
                else -> "class"
            }

        val sb = StringBuilder()
        sb.append(fileHeader(placed.packageName))

        val visStr = cls.visibility.toKotlin()

        // Collect imports: built-in mappings and classifiers of other packages
        val imports = sortedSetOf<String>()
        val typeRefs =
            params.map { it.prop.type } + typeRefsOf(cls.operations) + typeRefsOf(stubs) +
                listOfNotNull(superClass?.let { UmlTypeRef(name = it.name, referencedId = it.id) }) +
                interfaces.map { UmlTypeRef(name = it.name, referencedId = it.id) }
        typeRefs.forEach { t -> KotlinImportCollector.collectForType(t.name)?.let { imports += it } }
        imports += modelImports(placed = placed, model = model, types = typeRefs)
        if (imports.isNotEmpty()) {
            imports.forEach { sb.appendLine("import $it") }
            sb.appendLine()
        }
        for (extra in ignored) {
            sb.appendLine("// kUML: additional superclass ${extra.name} ignored (Kotlin has single class inheritance)")
        }
        if (ignored.isNotEmpty()) logger.warn { "Class '${placed.name.take(64)}': ${ignored.size} additional superclass(es) ignored." }

        // Class declaration
        if (isDataClass) {
            sb.append("${visStr.asPrefix()}$classKeyword ${cls.name}(")
            val ctorParamsText =
                cls.attributes.joinToString(",\n    ") { prop ->
                    val type = KotlinTypeMapper.toKotlinType(typeRef = prop.type, multiplicity = prop.multiplicity)
                    "    val ${prop.name}: $type" + (if (prop.defaultValue != null) " = ${prop.defaultValue}" else "")
                }
            if (cls.attributes.size > 1) {
                sb.appendLine("\n$ctorParamsText,")
                sb.append(")")
            } else if (cls.attributes.size == 1) {
                sb.append("\n$ctorParamsText\n)")
            }
        } else {
            sb.append("${visStr.asPrefix()}$classKeyword ${cls.name}")
            if (params.isNotEmpty()) {
                sb.append("(\n")
                params.forEach { param ->
                    val prop = param.prop
                    val type = KotlinTypeMapper.toKotlinType(typeRef = prop.type, multiplicity = prop.multiplicity)
                    if (param.passThrough) {
                        sb.appendLine("    ${prop.name}: $type${prop.defaultValue?.let { " = $it" }.orEmpty()},")
                    } else {
                        val valOrVar = if (prop.isReadOnly) "val" else "var"
                        sb.appendLine("    $valOrVar ${prop.name}: $type,")
                    }
                }
                sb.append(")")
            }
        }

        // Inheritance: the superclass call hands the inherited parameters on
        val parents = mutableListOf<String>()
        if (superClass != null) parents += "${superClass.name}(${inheritedParams.joinToString(", ") { it.prop.name }})"
        interfaces.forEach { parents += it.name }
        if (parents.isNotEmpty()) {
            sb.append(" : ${parents.joinToString(", ")}")
        }

        // Body
        if (cls.operations.isNotEmpty() || stubs.isNotEmpty() || (!isDataClass && params.isEmpty())) {
            sb.appendLine(" {")
            cls.operations.forEach { op ->
                sb.append(generateOperation(op = op, indent = "    ", isOverride = opKey(op) in overridden, makeOpen = hasChildren))
            }
            stubs.forEach { op -> sb.append(generateOperation(op = op, indent = "    ", isOverride = true, makeOpen = false)) }
            sb.appendLine("}")
        } else {
            sb.appendLine()
        }

        return sb.toString()
    }

    private fun typeRefsOf(ops: List<UmlOperation>): List<UmlTypeRef> =
        ops.flatMap { op -> listOfNotNull(op.returnType) + op.parameters.map { it.type } }

    /** `import` targets for classifiers of other packages that [types] refer to. */
    private fun modelImports(
        placed: Placed,
        model: Model,
        types: List<UmlTypeRef>,
    ): Set<String> {
        val out = sortedSetOf<String>()
        val taken = mutableMapOf<String, String>()
        for (t in types) {
            val target = model.index.resolve(t) ?: continue
            val targetPkg = target.packageName ?: continue
            if (targetPkg == placed.packageName) continue
            if (taken.putIfAbsent(target.name, target.qualifiedName) == null) out += target.qualifiedName
        }
        return out
    }

    private fun generateInterface(
        iface: UmlInterface,
        placed: Placed,
        model: Model,
    ): String {
        val sb = StringBuilder()
        sb.append(fileHeader(placed.packageName))

        val visStr = iface.visibility.toKotlin()
        val parents = model.index.interfaces(placed)
        val imports =
            modelImports(
                placed = placed,
                model = model,
                types = typeRefsOf(iface.operations) + parents.map { UmlTypeRef(name = it.name, referencedId = it.id) },
            )
        if (imports.isNotEmpty()) {
            imports.forEach { sb.appendLine("import $it") }
            sb.appendLine()
        }

        sb.append("${visStr.asPrefix()}interface ${iface.name}")
        if (parents.isNotEmpty()) sb.append(" : ${parents.joinToString(", ") { it.name }}")
        sb.appendLine(" {")

        iface.operations.forEach { op ->
            val returnType = KotlinTypeMapper.toKotlinReturnType(op.returnType)
            val params =
                op.parameters.joinToString(", ") { p ->
                    "${p.name}: ${KotlinTypeMapper.toKotlinType(typeRef = p.type, multiplicity = Multiplicity())}"
                }
            sb.appendLine("    fun ${op.name}($params): $returnType")
        }

        sb.appendLine("}")
        return sb.toString()
    }

    private fun generateEnum(
        enum: UmlEnumeration,
        packageName: String?,
    ): String {
        val sb = StringBuilder()
        sb.append(fileHeader(packageName))
        sb.appendLine("enum class ${enum.name} {")
        enum.literals.forEach { lit ->
            sb.appendLine("    ${lit.name.uppercase()},")
        }
        sb.appendLine("}")
        return sb.toString()
    }

    private fun generateOperation(
        op: UmlOperation,
        indent: String,
        isOverride: Boolean = false,
        makeOpen: Boolean = false,
    ): String {
        val sb = StringBuilder()
        val returnType = KotlinTypeMapper.toKotlinReturnType(op.returnType)
        val params =
            op.parameters.joinToString(", ") { p ->
                "${p.name}: ${KotlinTypeMapper.toKotlinType(typeRef = p.type, multiplicity = Multiplicity())}"
            }
        // An override inherits its visibility: a weaker explicit modifier would not compile.
        val modifiers =
            when {
                isOverride -> "override "
                op.isAbstract -> "${op.visibility.toKotlin().asPrefix()}abstract "
                makeOpen && op.visibility != Visibility.PRIVATE -> "${op.visibility.toKotlin().asPrefix()}open "
                else -> op.visibility.toKotlin().asPrefix()
            }

        sb.append("$indent${modifiers}fun ${op.name}($params): $returnType")
        if (op.isAbstract && !isOverride) {
            sb.appendLine()
        } else {
            sb.appendLine(" {")
            sb.appendLine("$indent    TODO(\"Not yet implemented\")")
            sb.appendLine("$indent}")
        }
        return sb.toString()
    }

    private fun fileHeader(packageName: String?): String =
        buildString {
            appendLine("// Generated by kuml-gen-kotlin — do not edit manually.")
            appendLine()
            if (packageName != null) {
                appendLine("package $packageName")
                appendLine()
            }
        }

    private fun String.capitalizeFirst(): String = replaceFirstChar { it.uppercase() }

    /** A modifier followed by a space, or nothing for an empty modifier ([Visibility.UNSPECIFIED]). */
    private fun String.asPrefix(): String = if (isEmpty()) "" else "$this "

    private fun Visibility.toKotlin(): String =
        when (this) {
            Visibility.PUBLIC -> "public"
            Visibility.PROTECTED -> "protected"
            Visibility.PRIVATE -> "private"
            Visibility.PACKAGE -> "internal"
            Visibility.UNSPECIFIED -> "" // no modifier: effectively public in Kotlin
        }
}
