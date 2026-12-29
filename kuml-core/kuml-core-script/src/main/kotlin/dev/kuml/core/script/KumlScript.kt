package dev.kuml.core.script

import kotlin.script.experimental.annotations.KotlinScript
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.jvm.dependenciesFromCurrentContext
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvm.jvmTarget

/**
 * kUML script definition.
 *
 * Files with the extension `*.kuml.kts` are compiled and evaluated using this
 * definition. The provided [defaultImports] make the core model types, DSL
 * builders, and UML metamodel elements available without explicit imports.
 *
 * Minimal script example:
 * ```kotlin
 * // hello.kuml.kts
 * diagram(name = "Hello kUML", type = DiagramType.CLASS) {}
 * ```
 */
@KotlinScript(
    displayName = "kUML Script",
    fileExtension = "kuml.kts",
    compilationConfiguration = KumlScriptCompilationConfiguration::class,
)
public abstract class KumlScript

/**
 * Bytecode target of compiled scripts. Must match `jvmToolchain(21)` of the published modules, otherwise inline
 * functions such as `property<String>` cannot be inlined ("Cannot inline bytecode built with JVM target 21").
 * kUML only runs on JVM 21 or newer.
 */
private const val SCRIPT_JVM_TARGET = "21"

/**
 * Compilation configuration for `*.kuml.kts` scripts.
 *
 * Uses [dependenciesFromCurrentContext] so the classpath of the calling JVM
 * (which includes `kuml-core-model`, `kuml-core-dsl`, and `kuml-metamodel-uml`)
 * is available inside scripts without explicit dependency declarations.
 */
public object KumlScriptCompilationConfiguration : ScriptCompilationConfiguration({
    jvm {
        dependenciesFromCurrentContext(wholeClasspath = true)
        jvmTarget(SCRIPT_JVM_TARGET)
    }
    defaultImports(
        // Core model types
        "dev.kuml.core.model.*",
        "dev.kuml.core.model.DiagramType.*",
        // Note kinds (`comment(..., kind = NoteKind.WARNING)`)
        "dev.kuml.core.model.note.NoteKind",
        "dev.kuml.core.model.note.NotePlacement",
        "dev.kuml.core.model.note.NotePin",
        "dev.kuml.core.model.note.pin",
        // DSL entry-points (diagram, umlModel)
        "dev.kuml.core.dsl.*",
        // UML DSL builders (classOf, interfaceOf, enumOf, `package`, association, …)
        "dev.kuml.uml.dsl.*",
        // UML metamodel (Phase 1+)
        "dev.kuml.uml.*",
        "dev.kuml.uml.Visibility.*",
        "dev.kuml.uml.AggregationKind.*",
        // C4 DSL builders (c4Model, person, softwareSystem, container, component,
        //   systemContextDiagram, containerDiagram, componentDiagram,
        //   dynamicDiagram, deploymentDiagram, systemLandscapeDiagram, relationship).
        // No name collisions with UML DSL — C4 uses dedicated verbs.
        // Added in V1.0 so C4 scripts no longer need an explicit `import dev.kuml.c4.dsl.*`.
        "dev.kuml.c4.dsl.*",
        // C4 metamodel types
        "dev.kuml.c4.model.*",
        // Blueprint DSL builders (blueprint, phase, journeyDiagram, …) — V3.1.24
        "dev.kuml.blueprint.dsl.*",
        // Blueprint metamodel types (BlueprintLayer, Sentiment, ChannelKind, …)
        "dev.kuml.blueprint.model.*",
        // BPMN DSL builders — V3.1.25
        "dev.kuml.bpmn.dsl.*",
        // BPMN metamodel types
        "dev.kuml.bpmn.model.*",
        // SysML 2 DSL builders
        "dev.kuml.sysml2.dsl.*",
        // SysML 2 metamodel types
        "dev.kuml.sysml2.*",
        // ERM DSL builders (ermModel, entity, relationship, view, diagram) — V3.4.1
        "dev.kuml.erm.dsl.*",
        // ERM metamodel types (ErmDataType, ErmNotation, Cardinality, ReferentialAction, …)
        "dev.kuml.erm.model.*",
        // UI wireframe DSL (ui, screen, region, …) — ADR-0019 1d-2
        "dev.kuml.ui.*",
        "dev.kuml.ui.dsl.*",
    )
})
