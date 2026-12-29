# ADR-0018: Scope and stability of the plugin API

Status: accepted (decisions of 2026-12-29; marking implemented in wave B1, B2–B4 open).

## Context
kUML ships six plugin API modules: `kuml-plugin-api-core` and the SPIs for theme, layout, codegen, reverse and
renderer. Until now it was not defined what belongs to the public plugin API and what a plugin author can rely on.

The current state of the runtime:
- `render`, `generate` and `reverse` (and therefore the Desktop app, the Gradle plugin and the MCP server) do not use
  installed plugins.
- The loader registers only theme, layout and codegen contributions, and only for its own process. Reverse and renderer
  contributions are not registered at all.

## Decision

### (a) What is public plugin API
The six modules above, plus the following host types. Types that are reachable from the signatures of the listed types
(for example the hint and id types of a layout graph, or the colour and font types of a theme) are included.

| Category | Host types |
|---|---|
| theme | `KumlTheme`, `KumlColors`, `KumlColor`, `KumlTypography`, `KumlFont`, `KumlBorders`, `StereotypeTheme` |
| layout | `KumlLayoutEngine`, `LayoutEngineId`, `LayoutCapabilities`, `DiagramKind`, `EdgeRouteStyle`, `EdgeRoute`, `LayoutGraph` with its node, edge and group types, `LayoutHints`, `LayoutResult`, `NodeLayout`, `Rect`, `Point`, `Size` |
| codegen | `KumlCodeGenerator`, `CodeGenerationException`, `KumlDiagram`, `KumlElement` |
| reverse | `KumlReverseEngine`, `ReverseRequest`, `ReverseResult`, `ReverseDiagnostic`, `KumlModel`, `KumlDiagram`, `DiagramType`, `ModelingLanguage`, `ModelLevel`, `KumlElement` |
| renderer | `KumlModel` and the `KumlDiagram`/`KumlElement` reachable from it |
| UML (codegen and reverse) | `UmlNamedElement`, `UmlClass`, `UmlInterface`, `UmlEnumeration`, `UmlEnumerationLiteral`, `UmlDataType`, `UmlPackage`, `UmlProperty`, `UmlOperation`, `UmlParameter`, `UmlTypeRef`, `UmlAssociation`, `UmlAssociationEnd`, `UmlGeneralization`, `UmlInterfaceRealization`, `Multiplicity`, `Visibility` |

Common to all categories are the core types `KumlPlugin`, `PluginDescriptor`, `PluginVersion`, `KumlVersionRange`,
`PluginCapability` and `PluginPermission`.

Explicitly **not** part of the plugin API: `ElkLayoutEngine`, `ElkLayoutEngineProvider`, `LayoutEngineRegistry` (the
ELK bridge example uses them), `ThemeRegistry`, `CodeGenRegistry`, `kuml-plugin-loader` and everything else, even if
it appears in an ABI dump.

### (b) Stability

| Category | Status |
|---|---|
| theme | stabilising: first to be declared stable |
| layout | stabilising: first to be declared stable |
| codegen | experimental |
| reverse | experimental |
| renderer | experimental |

No category carries a formal compatibility guarantee yet. It starts with the plugin API version of (c). Experimental
API may change in any minor release.

### (c) Plugin API version
The plugin API gets its own version; the current and the previous major version will be supported. It is introduced in
wave B4 and does not exist today.

### (d) Sandbox as a goal
The goal is to run codegen and reverse plugins in a sandbox. It does not exist today. As a prerequisite (wave B2) the
SPIs exchange data instead of live objects; codegen then returns files instead of writing them.

### (e) Permissions
Declared permissions are not enforced today. Plugin code runs with the full rights of the user. A valid signature says
who signed a plugin, not that it is safe.

### (f) Where plugins run
Plugins run in the CLI today and later in the Desktop app. They never run on servers.

### (g) Marking
`@ExperimentalKumlPluginApi` (in `kuml-plugin-api-core`) is an opt-in marker of level **WARNING**. It is applied with
`@SubclassOptInRequired` to `KumlCodegenPlugin`, `KumlReversePlugin` and `KumlRendererPlugin`, because only
implementers are affected; loading, calling and `is` checks stay silent.

- Existing third-party sources for codegen, reverse and renderer plugins keep compiling. Level ERROR would break them
  on upgrade without any API change. The exception: builds with `allWarningsAsErrors` fail until `@OptIn` is added.
- Opt-in works at compile time and for Kotlin only. Existing JARs are not affected, and Java authors see nothing.
- The host types of (a) are not annotated. Their modules do not depend on `kuml-plugin-api-core`; their status is
  documented here and in the handbook only.

## Alternatives considered
- Level ERROR: forces every implementer to acknowledge, but breaks existing sources on upgrade.
- Marker on every declaration including host types: needs a dependency from the host modules on the plugin API and
  opt-ins all over the host.
- Documentation only: an author would not notice while compiling.

## Consequences
- Additive ABI change: one annotation class. No signature or behaviour changes.
- Host types are not marked in the code.
- Open: B2 (data-based SPIs), B3 (class loader), B4 (plugin API version field).
