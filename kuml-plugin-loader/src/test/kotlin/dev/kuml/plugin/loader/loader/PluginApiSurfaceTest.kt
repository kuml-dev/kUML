@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.layout.DiagramKind
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EdgeRouteStyle
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutCapabilities
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.plugin.api.codegen.GeneratedFile
import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginCapability
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginPermission
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.renderer.RendererCapabilities
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput
import dev.kuml.plugin.api.reverse.SourceFile
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.renderer.theme.core.KumlBorders
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlColors
import dev.kuml.renderer.theme.core.KumlFont
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlTypography
import dev.kuml.renderer.theme.core.StereotypeTheme
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.lang.reflect.GenericArrayType
import java.lang.reflect.Member
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.TypeVariable
import java.lang.reflect.WildcardType

private val SPI_CLASSES =
    listOf(
        KumlPlugin::class,
        KumlPluginApi::class,
        PluginDescriptor::class,
        PluginVersion::class,
        KumlVersionRange::class,
        PluginCapability::class,
        PluginPermission::class,
        ExperimentalKumlPluginApi::class,
        KumlThemePlugin::class,
        KumlLayoutPlugin::class,
        KumlCodegenPlugin::class,
        KumlPluginGenerator::class,
        GeneratedFile::class,
        KumlReversePlugin::class,
        KumlPluginReverseEngine::class,
        ReverseInput::class,
        ReverseOutput::class,
        SourceFile::class,
        KumlRendererPlugin::class,
        RendererCapabilities::class,
    ).map { it.java }

/** The host types named in ADR-0018 (a). */
private val ADR_ROOTS =
    listOf(
        KumlTheme::class,
        KumlColors::class,
        KumlColor::class,
        KumlTypography::class,
        KumlFont::class,
        KumlBorders::class,
        StereotypeTheme::class,
        KumlLayoutEngine::class,
        LayoutCapabilities::class,
        DiagramKind::class,
        EdgeRouteStyle::class,
        EdgeRoute::class,
        LayoutGraph::class,
        LayoutHints::class,
        LayoutResult::class,
        NodeLayout::class,
        Rect::class,
        Point::class,
        Size::class,
        CodeGenerationException::class,
        KumlDiagram::class,
        KumlElement::class,
        ReverseDiagnostic::class,
        KumlModel::class,
        DiagramType::class,
        ModelingLanguage::class,
        ModelLevel::class,
        UmlNamedElement::class,
        UmlClass::class,
        UmlInterface::class,
        UmlEnumeration::class,
        UmlEnumerationLiteral::class,
        UmlDataType::class,
        UmlPackage::class,
        UmlProperty::class,
        UmlOperation::class,
        UmlParameter::class,
        UmlTypeRef::class,
        UmlAssociation::class,
        UmlAssociationEnd::class,
        UmlGeneralization::class,
        UmlInterfaceRealization::class,
        Multiplicity::class,
        Visibility::class,
    ).map { it.java } +
        // Value class: erased to String in signatures, so it is only reachable as a root.
        Class.forName("dev.kuml.layout.LayoutEngineId")

private fun Member.isApi(): Boolean = !isSynthetic && (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers))

/** All `dev.kuml` classes reachable from the public and protected signatures of [roots]. */
private fun reachable(roots: List<Class<*>>): Set<Class<*>> {
    val seen = mutableSetOf<Class<*>>()
    val seenTypes = mutableSetOf<Type>()
    val queue = ArrayDeque<Class<*>>()

    fun visit(type: Type?) {
        if (type == null || !seenTypes.add(type)) return
        when (type) {
            is Class<*> ->
                if (type.isArray) {
                    visit(type.componentType)
                } else if (type.name.startsWith("dev.kuml.") && seen.add(type)) {
                    queue += type
                }
            is ParameterizedType -> {
                visit(type.rawType)
                type.actualTypeArguments.forEach { visit(it) }
            }
            is WildcardType -> (type.upperBounds + type.lowerBounds).forEach { visit(it) }
            is TypeVariable<*> -> type.bounds.forEach { visit(it) }
            is GenericArrayType -> visit(type.genericComponentType)
        }
    }
    roots.forEach { visit(it) }
    while (queue.isNotEmpty()) {
        val c = queue.removeFirst()
        c.typeParameters.forEach { visit(it) }
        visit(c.genericSuperclass)
        c.genericInterfaces.forEach { visit(it) }
        c.declaredConstructors.filter { it.isApi() }.forEach { ctor -> ctor.genericParameterTypes.forEach { visit(it) } }
        c.declaredMethods.filter { it.isApi() && !it.isBridge }.forEach { method ->
            visit(method.genericReturnType)
            method.genericParameterTypes.forEach { visit(it) }
            method.genericExceptionTypes.forEach { visit(it) }
        }
        c.declaredFields.filter { it.isApi() }.forEach { visit(it.genericType) }
        c.declaredClasses
            .filter { !it.isSynthetic && (Modifier.isPublic(it.modifiers) || Modifier.isProtected(it.modifiers)) }
            .forEach { visit(it) }
    }
    return seen
}

class PluginApiSurfaceTest :
    FunSpec({

        test("the allowlist is exactly the host types reachable from the plugin API") {
            val expected =
                reachable(roots = SPI_CLASSES + ADR_ROOTS)
                    .map { it.name.substringBefore('$') }
                    .filterNot { it.startsWith("dev.kuml.plugin.api.") }
                    .toSortedSet()
            (expected - PluginApiSurface.hostClasses) shouldBe emptySet()
            (PluginApiSurface.hostClasses - expected) shouldBe emptySet()
        }

        test("every entry of the allowlist exists on the host") {
            PluginApiSurface.hostClasses.forEach { Class.forName(it) }
        }

        test("types that are not plugin API stay hidden") {
            listOf(
                "dev.kuml.codegen.api.KumlCodeGenerator",
                "dev.kuml.codegen.reverse.KumlReverseEngine",
                "dev.kuml.codegen.reverse.ReverseRequest",
                "dev.kuml.codegen.reverse.ReverseResult",
                "dev.kuml.codegen.reverse.SourceFileFilter",
                "dev.kuml.layout.LayoutEngineRegistry",
                "dev.kuml.renderer.theme.core.ThemeRegistry",
                "dev.kuml.codegen.api.CodeGenRegistry",
                "dev.kuml.layout.elk.ElkLayoutEngine",
                "dev.kuml.layout.elk.ElkLayoutEngineProvider",
                "dev.kuml.plugin.loader.loader.PluginLoader",
                "kotlin.script.experimental.api.ScriptDiagnostic",
                "kotlinx.serialization.KSerializer",
                "kotlinx.coroutines.Dispatchers",
            ).forEach { PluginApiSurface.isVisibleClass(name = it) shouldBe false }
        }

        test("similar names stay hidden") {
            listOf("dev.kuml.uml.UmlClassX", "kotlinfoo.X", "dev.kuml.plugin.api.corefoo.X", "dev.kuml.plugin.api.core.sub.X")
                .forEach { PluginApiSurface.isVisibleClass(name = it) shouldBe false }
        }

        test("nested classes of visible classes are visible") {
            PluginApiSurface.isVisibleClass(name = "dev.kuml.layout.EdgeRoute\$Direct") shouldBe true
            PluginApiSurface.isVisibleClass(name = "kotlin.Pair") shouldBe true
        }

        test("only class files of visible classes are visible resources") {
            PluginApiSurface.isVisibleResource(path = "dev/kuml/uml/UmlClass.class") shouldBe true
            listOf(
                "dev/kuml/uml/UmlClass",
                "kotlin/../dev/kuml/cli/X.class",
                "kotlin/./Pair.class",
                "kotlin//Pair.class",
                "/kotlin/Pair.class",
                "kotlin\\..\\X.class",
                "dev.kuml.uml/UmlClass.class",
                "META-INF/services/dev.kuml.renderer.theme.core.KumlThemeProvider",
                "kuml-plugin.schema.json",
            ).forEach { PluginApiSurface.isVisibleResource(path = it) shouldBe false }
        }
    })
