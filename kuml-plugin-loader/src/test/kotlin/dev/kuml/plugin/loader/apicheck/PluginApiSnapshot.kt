package dev.kuml.plugin.loader.apicheck

import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.plugin.loader.loader.PluginApiSurface
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarFile
import kotlin.reflect.KCallable
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KMutableProperty
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty
import kotlin.reflect.KType
import kotlin.reflect.KTypeParameter
import kotlin.reflect.KVariance
import kotlin.reflect.KVisibility
import kotlin.reflect.full.declaredMembers
import kotlin.reflect.jvm.javaField

/**
 * One line of the plugin API snapshot. [owner] is the binary class name. [requiredOfImplementers] marks what an
 * existing implementation of [owner] would not fulfil if the line were new: an abstract member or a supertype of
 * a non-sealed interface or abstract class.
 */
internal data class ApiLine(
    val owner: String,
    val signature: String,
    val requiredOfImplementers: Boolean,
)

/** One anchor per plugin API module; its package is one of the six plugin API packages. */
@OptIn(ExperimentalKumlPluginApi::class)
internal val PLUGIN_API_ANCHORS: List<Class<*>> =
    listOf(
        KumlPlugin::class.java,
        KumlThemePlugin::class.java,
        KumlLayoutPlugin::class.java,
        KumlCodegenPlugin::class.java,
        KumlReversePlugin::class.java,
        KumlRendererPlugin::class.java,
    )

private val API_PACKAGES: Set<String> = PLUGIN_API_ANCHORS.map { it.packageName }.toSet()

// Kinds of kotlin.Metadata.
private const val KIND_CLASS = 1
private const val KIND_SYNTHETIC = 3
private const val KIND_MULTI_FILE_PART = 5

private val VISIBLE = setOf(KVisibility.PUBLIC, KVisibility.PROTECTED)

/** All classes of the plugin API: the listed host types, the six API packages and their nested classes. */
internal fun pluginApiClasses(): List<Class<*>> {
    val loader = KumlPlugin::class.java.classLoader
    val scanned =
        PLUGIN_API_ANCHORS.flatMap { anchor ->
            val location =
                Path.of(
                    anchor.protectionDomain.codeSource.location
                        .toURI(),
                )
            val names = topLevelClassNames(location = location, packages = API_PACKAGES)
            check(names.isNotEmpty()) { "No plugin API classes found in $location" }
            names
        }
    val roots = (PluginApiSurface.hostClasses + scanned).map { Class.forName(it, false, loader) }
    return roots.flatMap { withNested(it) }.distinct().sortedBy { it.name }
}

/** Names of the top-level class files of [packages] in [location], a JAR or a class directory. */
internal fun topLevelClassNames(
    location: Path,
    packages: Set<String>,
): Set<String> {
    val paths: List<String> =
        if (Files.isDirectory(location)) {
            Files.walk(location).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .map { file -> location.relativize(file).joinToString(separator = "/") }
                    .toList()
            }
        } else {
            JarFile(location.toFile()).use { jar ->
                jar
                    .entries()
                    .asSequence()
                    .map { it.name }
                    .toList()
            }
        }
    return paths
        .filter { it.endsWith(".class") }
        .map { it.removeSuffix(".class").replace(oldChar = '/', newChar = '.') }
        .filter { '$' !in it && it.substringBeforeLast(delimiter = '.', missingDelimiterValue = "") in packages }
        .toSet()
}

private fun withNested(type: Class<*>): List<Class<*>> =
    if (!isPartOfApi(type)) {
        emptyList()
    } else {
        listOf(type) + type.declaredClasses.flatMap { withNested(it) }
    }

private fun isPartOfApi(type: Class<*>): Boolean {
    val generated =
        type.isSynthetic ||
            type.isAnonymousClass ||
            type.isLocalClass ||
            type.name.endsWith("\$DefaultImpls") ||
            type.name.endsWith("\$\$serializer") ||
            "ComposableSingletons" in type.name
    if (generated) return false
    return when (type.getAnnotation(Metadata::class.java)?.kind) {
        KIND_CLASS -> type.kotlin.visibility in VISIBLE
        KIND_SYNTHETIC, KIND_MULTI_FILE_PART -> false
        // File facades (and Java classes): top-level declarations of host packages are invisible to plugins.
        else -> type.packageName in API_PACKAGES && Modifier.isPublic(type.modifiers)
    }
}

internal fun snapshotOf(classes: Collection<Class<*>>): Set<ApiLine> =
    classes
        .flatMap { type ->
            if (type.getAnnotation(Metadata::class.java)?.kind == KIND_CLASS) {
                kotlinClassLines(type.kotlin)
            } else {
                jvmClassLines(type)
            }
        }.toSet()

/** File facades: `KClass.visibility` does not work for them, so the generic JVM signatures are used. */
private fun jvmClassLines(type: Class<*>): List<ApiLine> {
    fun visible(modifiers: Int) = Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)
    val signatures =
        listOf("file facade") +
            type.declaredMethods.filter { visible(it.modifiers) && !it.isSynthetic }.map { it.toGenericString() } +
            type.declaredConstructors.filter { visible(it.modifiers) && !it.isSynthetic }.map { it.toGenericString() } +
            type.declaredFields.filter { visible(it.modifiers) && !it.isSynthetic }.map { it.toGenericString() }
    return signatures.map { ApiLine(owner = type.name, signature = it, requiredOfImplementers = false) }
}

private fun kotlinClassLines(type: KClass<*>): List<ApiLine> {
    val java = type.java
    val owner = java.name
    val implementable = !type.isSealed && (java.isInterface || type.isAbstract) && !java.isAnnotation

    fun line(
        signature: String,
        required: Boolean = false,
    ) = ApiLine(owner = owner, signature = signature, requiredOfImplementers = required)

    val header = line(signature = header(type))
    val supertypes =
        type.supertypes
            .filter { it.classifier != Any::class }
            .map { line(signature = "supertype ${renderType(it)}", required = implementable) }
    val constructors =
        type.constructors
            .filter { it.visibility in VISIBLE }
            .map { line(signature = "${visibilityPrefix(it)}constructor(${parameterList(it.parameters)})") }
    val members =
        type.declaredMembers
            .filter { it.visibility in VISIBLE }
            .map { member ->
                line(signature = memberSignature(owner = owner, member = member), required = implementable && member.isAbstract)
            }
    val enumConstants =
        java.declaredFields.filter { it.isEnumConstant }.map { line(signature = "enum constant ${it.name}") }
    return listOf(header) + supertypes + constructors + members + enumConstants
}

private fun header(type: KClass<*>): String {
    val java = type.java
    val kind =
        when {
            java.isAnnotation -> "annotation"
            java.isInterface -> "interface"
            java.isEnum -> "enum"
            type.isCompanion || type.objectInstance != null -> "object"
            else -> "class"
        }
    val flags =
        listOfNotNull(
            if (type.visibility == KVisibility.PROTECTED) "protected" else null,
            when {
                type.isSealed -> "sealed"
                type.isAbstract -> "abstract"
                type.isOpen -> "open"
                else -> "final"
            },
            if (type.isData) "data" else null,
            if (type.isValue) "value" else null,
            if (type.isFun) "fun" else null,
            if (type.isInner) "inner" else null,
        )
    return "${flags.joinToString(separator = " ")} $kind${typeParameterList(type.typeParameters)}"
}

private fun visibilityPrefix(callable: KCallable<*>): String = if (callable.visibility == KVisibility.PROTECTED) "protected " else ""

private fun modality(callable: KCallable<*>): String =
    when {
        callable.isAbstract -> "abstract"
        callable.isOpen -> "open"
        else -> "final"
    }

private fun memberSignature(
    owner: String,
    member: KCallable<*>,
): String {
    val prefix = "${visibilityPrefix(member)}${modality(member)} "
    val receiver =
        member.parameters
            .firstOrNull { it.kind == KParameter.Kind.EXTENSION_RECEIVER }
            ?.let { "${renderType(it.type)}." }
            .orEmpty()
    val typeParameters = typeParameterList(member.typeParameters)
    return when (member) {
        is KProperty<*> -> {
            val setter = (member as? KMutableProperty<*>)?.setter
            val keyword =
                when (setter?.visibility) {
                    KVisibility.PUBLIC -> "var"
                    KVisibility.PROTECTED -> "var(protected set)"
                    else -> "val"
                }
            val flags = (if (member.isConst) "const " else "") + (if (member.isLateinit) "lateinit " else "")
            "$prefix$flags$keyword$typeParameters $receiver${member.name}: ${renderType(member.returnType)}" +
                constantValue(owner = owner, property = member)
        }
        is KFunction<*> -> {
            val flags =
                (if (member.isSuspend) "suspend " else "") +
                    (if (member.isOperator) "operator " else "") +
                    (if (member.isInfix) "infix " else "")
            "$prefix${flags}fun$typeParameters $receiver${member.name}(${parameterList(member.parameters)}): " +
                renderType(member.returnType)
        }
        else -> error("Unknown member kind: $owner.${member.name}")
    }
}

/** The value of a `const`, because plugins inline it. Not for the API version, which every bump changes. */
private fun constantValue(
    owner: String,
    property: KProperty<*>,
): String {
    if (!property.isConst) return ""
    if (owner == KumlPluginApi::class.java.name && property.name == "VERSION") return ""
    val field = checkNotNull(property.javaField) { "No field for const $owner.${property.name}" }
    field.isAccessible = true
    return " = ${literal(field.get(null))}"
}

private fun literal(value: Any?): String {
    if (value !is String && value !is Char) return value.toString()
    val escaped =
        value.toString().map { char ->
            when {
                char == '\\' || char == '"' -> "\\$char"
                char.code in PRINTABLE_ASCII -> char.toString()
                else -> "\\u%04x".format(char.code)
            }
        }
    return escaped.joinToString(separator = "", prefix = "\"", postfix = "\"")
}

private val PRINTABLE_ASCII = 0x20..0x7e

private fun parameterList(parameters: List<KParameter>): String =
    parameters
        .filter { it.kind == KParameter.Kind.VALUE }
        .joinToString(separator = ", ") { parameter ->
            val vararg = if (parameter.isVararg) "vararg " else ""
            val optional = if (parameter.isOptional) " = ..." else ""
            "$vararg${parameter.name}: ${renderType(parameter.type)}$optional"
        }

private fun typeParameterList(parameters: List<KTypeParameter>): String {
    if (parameters.isEmpty()) return ""
    return parameters.joinToString(separator = ", ", prefix = "<", postfix = ">") { parameter ->
        val variance = variancePrefix(parameter.variance)
        val bounds = parameter.upperBounds.joinToString(separator = " & ") { renderType(it) }
        "$variance${parameter.name} : $bounds"
    }
}

private fun variancePrefix(variance: KVariance): String =
    when (variance) {
        KVariance.INVARIANT -> ""
        KVariance.IN -> "in "
        KVariance.OUT -> "out "
    }

/** Own rendering, so that the snapshot does not depend on the format of `KType.toString()`. */
internal fun renderType(type: KType): String {
    val name =
        when (val classifier = type.classifier) {
            is KClass<*> -> checkNotNull(classifier.qualifiedName) { "Type without a name: $type" }
            is KTypeParameter -> classifier.name
            else -> error("Type that cannot be denoted: $type")
        }
    val arguments =
        if (type.arguments.isEmpty()) {
            ""
        } else {
            type.arguments.joinToString(separator = ", ", prefix = "<", postfix = ">") { argument ->
                val variance = argument.variance
                val argumentType = argument.type
                if (variance == null || argumentType == null) "*" else variancePrefix(variance) + renderType(argumentType)
            }
        }
    val nullable = if (type.isMarkedNullable) "?" else ""
    return "$name$arguments$nullable"
}
