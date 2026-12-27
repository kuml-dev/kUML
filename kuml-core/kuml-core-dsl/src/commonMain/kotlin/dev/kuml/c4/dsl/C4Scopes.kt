package dev.kuml.c4.dsl

import dev.kuml.c4.model.C4CodeElement
import dev.kuml.c4.model.C4Component
import dev.kuml.c4.model.C4Container
import dev.kuml.c4.model.C4DeploymentNode
import dev.kuml.c4.model.C4Element
import dev.kuml.c4.model.C4Relationship
import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsScope

/**
 * Base scope for C4 model builders.
 *
 * Provides common element and relationship tracking.
 */
@KumlDsl
public interface C4ModelScope {
    public val takenIds: MutableSet<String>
    public val elements: MutableList<C4Element>
    public val relationships: MutableList<C4Relationship>

    public fun addElement(element: C4Element) {
        elements += element
        takenIds += element.id
    }

    public fun addRelationship(relationship: C4Relationship) {
        relationships += relationship
        takenIds += relationship.id
    }
}

/**
 * Scope for building persons in a C4 model.
 *
 * Extends [LayoutHintsScope] so that `layout { … }` is available:
 * ```kotlin
 * person("Customer") {
 *     layout { col = 1; row = 1 }
 * }
 * ```
 */
@KumlDsl
public interface PersonScope : LayoutHintsScope {
    public var description: String?
    public var external: Boolean
    public var location: String?

    /** Overrides the bracketed type tag, e.g. `typeLabel = "Dokument"` renders `[Dokument]`; null keeps `[Person]`/`[Software System]`. */
    public var typeLabel: String?
}

/**
 * Scope for building software systems in a C4 model.
 *
 * Extends [LayoutHintsScope] so that `layout { … }` is available:
 * ```kotlin
 * softwareSystem("Banking System") {
 *     layout { col = 2; row = 1 }
 * }
 * ```
 */
@KumlDsl
public interface SoftwareSystemScope :
    C4ModelScope,
    LayoutHintsScope {
    public var description: String?
    public var external: Boolean
    public var location: String?

    /** Overrides the bracketed type tag, e.g. `typeLabel = "Dokument"` renders `[Dokument]`; null keeps `[Person]`/`[Software System]`. */
    public var typeLabel: String?
    public val systemId: String

    public fun container(
        name: String,
        block: ContainerScope.() -> Unit = {},
    ): C4Container
}

/**
 * Scope for building containers in a C4 software system.
 *
 * Extends [LayoutHintsScope] so that `layout { … }` is available:
 * ```kotlin
 * container("Web App") {
 *     technology = "Spring Boot"
 *     layout { col = 2; row = 1 }
 * }
 * ```
 */
@KumlDsl
public interface ContainerScope :
    C4ModelScope,
    LayoutHintsScope {
    public var description: String?
    public var technology: String?
    public val containerId: String

    public fun component(
        name: String,
        block: ComponentScope.() -> Unit = {},
    ): C4Component
}

/**
 * Scope for building components in a C4 container.
 *
 * Extends [LayoutHintsScope] so that `layout { … }` is available:
 * ```kotlin
 * component("Auth Service") {
 *     technology = "Spring Security"
 *     layout { col = 1; row = 2 }
 * }
 * ```
 *
 * Extends [C4ModelScope] so that `codeElement(...)` can register code-level elements
 * (C4's optional Code level) nested inside this component.
 */
@KumlDsl
public interface ComponentScope :
    C4ModelScope,
    LayoutHintsScope {
    public var description: String?
    public var technology: String?
    public val componentId: String

    public fun codeElement(
        name: String,
        block: CodeElementScope.() -> Unit = {},
    ): C4CodeElement
}

/**
 * Scope for building code-level elements (C4's optional Code level) inside a component.
 *
 * Extends [LayoutHintsScope] so that `layout { … }` is available, mirroring the other C4
 * element scopes.
 *
 * ```kotlin
 * component("Auth Service") {
 *     codeElement("AuthController") {
 *         technology = "Kotlin"
 *     }
 * }
 * ```
 */
@KumlDsl
public interface CodeElementScope : LayoutHintsScope {
    public var description: String?
    public var technology: String?
}

/**
 * Scope for building deployment nodes in a C4 model.
 *
 * Extends [LayoutHintsScope] so that `layout { … }` is available:
 * ```kotlin
 * deploymentNode("AWS") {
 *     layout { col = 1; row = 1 }
 * }
 * ```
 */
@KumlDsl
public interface DeploymentNodeScope :
    C4ModelScope,
    LayoutHintsScope {
    public var description: String?
    public var technology: String?
    public var instances: Int
    public val nodeId: String

    public fun node(
        name: String,
        block: DeploymentNodeScope.() -> Unit = {},
    ): C4DeploymentNode

    public fun containerInstance(
        name: String,
        containerId: String,
    )
}

/**
 * Scope for defining relationships between C4 elements.
 */
@KumlDsl
public interface RelationshipScope {
    public var description: String?
    public var technology: String?
    public var bidirectional: Boolean
}
