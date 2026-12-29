# ADR-0018: Scope and stability of the plugin API

Status: accepted (decisions of 2026-12-29; marking implemented in wave B1, data-based codegen SPI in wave B2, data-based reverse SPI in wave B2b; B3 and B4 open).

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
| codegen | `KumlPluginGenerator`, `GeneratedFile`, `CodeGenerationException`, `KumlDiagram`, `KumlElement` |
| reverse | `KumlPluginReverseEngine`, `SourceFile`, `ReverseInput`, `ReverseOutput`, `ReverseDiagnostic`, `KumlModel`, `KumlDiagram`, `DiagramType`, `ModelingLanguage`, `ModelLevel`, `KumlElement` |
| renderer | `KumlModel` and the `KumlDiagram`/`KumlElement` reachable from it |
| UML (codegen and reverse) | `UmlNamedElement`, `UmlClass`, `UmlInterface`, `UmlEnumeration`, `UmlEnumerationLiteral`, `UmlDataType`, `UmlPackage`, `UmlProperty`, `UmlOperation`, `UmlParameter`, `UmlTypeRef`, `UmlAssociation`, `UmlAssociationEnd`, `UmlGeneralization`, `UmlInterfaceRealization`, `Multiplicity`, `Visibility` |

Common to all categories are the core types `KumlPlugin`, `PluginDescriptor`, `PluginVersion`, `KumlVersionRange`,
`PluginCapability` and `PluginPermission`.

Explicitly **not** part of the plugin API: `KumlCodeGenerator` (the host interface of built-in and classpath
generators), `KumlReverseEngine`, `ReverseRequest`, `ReverseResult` and `SourceFileFilter` (the host interface of the
built-in reverse engines and its helper), `ElkLayoutEngine`, `ElkLayoutEngineProvider`, `LayoutEngineRegistry` (the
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
The goal is to run codegen and reverse plugins in a sandbox. It does not exist today. As a prerequisite the SPIs
exchange data instead of live objects.

**Codegen (implemented in wave B2).** `KumlPluginGenerator.generate(diagram, options)` returns a list of
`GeneratedFile(path, content)` (UTF-8 text only). The plugin never sees the output directory. The loader wraps each
generator in a host adapter that implements `KumlCodeGenerator`. The host validates all files before it writes the
first one:

- at most 10,000 files, 16 MiB per file, 256 MiB in total;
- relative paths with `/`, at most 1,024 characters, segments at most 255 characters and 255 UTF-8 bytes; no `.` or
  `..`, no `\ : * ? " < > |`, no control characters, no segment ending in a dot or space, no Windows device name;
- no duplicate paths (compared after NFC normalisation and case folding), no path that is both file and directory;
- symbolic links and junctions below the output directory are not followed; the output directory itself may be a link.

Remaining risks: plugins still run with the full rights of the user, so the rules only bind returned files; another
local process could exchange a directory between check and write; existing files in the output directory are
overwritten (to be decided before plugins are wired into `generate`); if writing fails, files already written stay.

The renderer SPI already exchanges data and needs no change.

**Reverse (implemented in wave B2b).** `KumlPluginReverseEngine.analyze(ReverseInput): ReverseOutput` is not
`suspend`. The engine declares `includeGlobs` (not empty) and optionally `excludeGlobs`; the host filters with them,
collects and reads the files and passes relative path and text (`SourceFile`). The plugin gets no `Path` and no host
service. The loader wraps each engine in a host adapter that implements `KumlReverseEngine`
(`PluginReverseEngines`); it is registered nowhere. The host determines `filesAnalysed` and `elapsedMs`. The built-in
engines stay unchanged.

- Request globs: empty includes or exactly the Java default mean "not given"; otherwise a file has to match the engine
  and the request. Excludes of both always win. No matching file is `REV-CORE-001` and the plugin is not called.
- Limits: 10,000 files, 10 MiB per file, 128 MiB in total, 1,000,000 directory entries. Reaching a limit gives a
  warning and a partial result.
- Links: symbolic links and junctions below a source root are never followed, also not to targets inside the root
  (those files are found by their own path). The root itself may be a link.
- Encoding: UTF-8; a leading byte order mark is removed, invalid bytes are replaced by U+FFFD with a warning.
- `classpathJars` is not part of the plugin SPI; a non-empty list gives `REV-PLUG-010`. `ReverseInput` can be extended.
- Diagnostics of the plugin are limited to 10,000 and their texts are sanitised.

Remaining risks: plugins still run with the full rights of the user, so these rules only bind what the host hands
over; a short time window remains if a parent directory is exchanged between check and open; `KumlModel` is not
`@Serializable` and foreign `KumlElement` types are not rejected (to be solved before a worker process); names in the
model are unchecked, so writing them into a `.kuml.kts` script has to escape them safely (before `kuml reverse` uses
plugins).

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
- Reverse SPI with paths: the plugin needs file access, which a sandbox would have to grant.
- File selection by extension only: `.d.ts` files in `node_modules` would use up the file limit.
- A `suspend` engine method: a later worker process needs a plain call; the code generator SPI is not suspending either.
- Level ERROR: forces every implementer to acknowledge, but breaks existing sources on upgrade.
- Marker on every declaration including host types: needs a dependency from the host modules on the plugin API and
  opt-ins all over the host.
- Documentation only: an author would not notice while compiling.

## Consequences
- Wave B1: additive ABI change (one annotation class), no signature or behaviour changes.
- Wave B2: breaking change of the experimental codegen SPI. `generators()` returns `KumlPluginGenerator`; existing
  codegen plugin JARs have to be rebuilt. The JVM signature of `generators()` is unchanged (type erasure), so the ABI
  dump does not show the break; the loader reports such a JAR as not registrable.
- Host types are not marked in the code.
- Wave B2b: breaking change of the experimental reverse SPI. `engines()` returns `KumlPluginReverseEngine`; the ABI
  dump does not show the break (type erasure). Such a JAR now fails while loading, which also calls `engines()`.
- Open: B3 (class loader), B4 (plugin API version field).
