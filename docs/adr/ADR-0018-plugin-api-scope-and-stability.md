# ADR-0018: Scope and stability of the plugin API

Status: accepted (decisions of 2026-12-29; marking implemented in wave B1, data-based codegen SPI in wave B2, data-based reverse SPI in wave B2b, filtered class loader in wave B3, plugin API version in
wave B4, compatibility check in wave B5, install record in wave C1, use in the CLI in wave C2, reverse engines in the CLI
in wave C3, installation from the registry in wave D2, renderers in the CLI in wave P1).

## Context
kUML ships six plugin API modules: `kuml-plugin-api-core` and the SPIs for theme, layout, codegen, reverse and
renderer. Until now it was not defined what belongs to the public plugin API and what a plugin author can rely on.

The current state of the runtime:
- `kuml render`, `kuml generate` and `kuml reverse` use installed themes, layout engines, code generators and reverse
  engines by name, see (j); `kuml render` also uses renderer plugins by output format, see (k). `watch`, `workspace`, the Desktop app, the Gradle plugin and the MCP server do not use
  installed plugins.
- The loader registers only theme, layout and codegen contributions, and only for its own process. Reverse engines are
  looked up by id, renderers by output format.

## Decision

### (a) What is public plugin API
The six modules above, plus the following host types. The authoritative list is `PluginApiSurface` in
`kuml-plugin-loader`; a test compares it with the types reachable from the plugin API. File facades (top-level
functions and extensions such as `LayoutGraphKt`, `PlainTheme()`) are not part of it. Types that are reachable from the signatures of the listed types
(for example the hint and id types of a layout graph, or the colour and font types of a theme) are included.

| Category | Host types |
|---|---|
| theme | `KumlTheme`, `KumlColors`, `KumlColor`, `KumlTypography`, `KumlFont`, `KumlBorders`, `StereotypeTheme` |
| layout | `KumlLayoutEngine`, `LayoutEngineId`, `LayoutCapabilities`, `DiagramKind`, `EdgeRouteStyle`, `EdgeRoute`, `LayoutGraph` with its node, edge and group types, `LayoutHints`, `LayoutResult`, `NodeLayout`, `Rect`, `Point`, `Size` |
| codegen | `KumlPluginGenerator`, `GeneratedFile`, `CodeGenerationException`, `KumlDiagram`, `KumlElement` |
| reverse | `KumlPluginReverseEngine`, `SourceFile`, `ReverseInput`, `ReverseOutput`, `ReverseDiagnostic`, `KumlModel`, `KumlDiagram`, `DiagramType`, `ModelingLanguage`, `ModelLevel`, `KumlElement` |
| renderer | `KumlModel` and the `KumlDiagram`/`KumlElement` reachable from it |
| UML (codegen, reverse and renderer) | `UmlNamedElement`, `UmlClass`, `UmlInterface`, `UmlEnumeration`, `UmlEnumerationLiteral`, `UmlDataType`, `UmlPackage`, `UmlProperty`, `UmlOperation`, `UmlParameter`, `UmlTypeRef`, `UmlAssociation`, `UmlAssociationEnd`, `UmlGeneralization`, `UmlInterfaceRealization`, `Multiplicity`, `Visibility` |

Common to all categories are the core types `KumlPlugin`, `KumlPluginApi`, `PluginDescriptor`, `PluginVersion`, `KumlVersionRange`,
`PluginCapability` and `PluginPermission`.

Explicitly **not** part of the plugin API: `KumlCodeGenerator` (the host interface of built-in and classpath
generators), `KumlReverseEngine`, `ReverseRequest`, `ReverseResult` and `SourceFileFilter` (the host interface of the
built-in reverse engines and its helper), `ElkLayoutEngine`, `ElkLayoutEngineProvider` (the ELK bridge example
bundles its own copy of the engine), `LayoutEngineRegistry`, `ThemeRegistry`, `CodeGenRegistry`, `kuml-plugin-loader` and everything else, even if
it appears in an ABI dump.

### (b) Stability

| Category | Status |
|---|---|
| theme | stabilising: first to be declared stable |
| layout | stabilising: first to be declared stable |
| codegen | experimental |
| reverse | experimental |
| renderer | experimental |

No category carries a formal compatibility guarantee yet. The plugin API version of (c) introduces the version rule
only; theme and layout remain "stabilising" with version 1.0. Experimental API may change in any minor release.

### (c) Plugin API version (implemented in wave B4)
The plugin API has its own version, independent of the kUML version. The only place where it is defined is
`KumlPluginApi.VERSION` in `kuml-plugin-api-core`; it starts at `1.0`.

- **Declaration:** `"pluginApiVersion": "1.0"` in `kuml-plugin.json`. Plugin code declares nothing;
  `PluginDescriptor.kumlVersionRange` is informational and not checked.
- **Format:** strictly `major.minor`, ASCII digits, at most 4 digits each, no leading zeros, no whitespace, no patch
  and no pre-release. Another value makes the manifest invalid.
- **Rule** for a host with version `M.m`: a plugin with major `M` needs a minor of at most `m` (a newer minor could use
  API the host does not have). The previous major `M-1` is accepted with any minor, but only if `M-1 >= 1`; major 0 is
  never a previous major. Everything else is rejected.
- **Missing declaration:** the manifest stays readable, so that `list`, `info`, `remove`, `upgrade` and
  `install --force` still find an older JAR by its id, but the plugin is never loaded or installed
  (`INCOMPATIBLE_VERSION`, exit code 41). The check happens before a class loader exists.
- **`kumlVersionRange`:** optional. If present it has to be valid and restricts further; it never replaces the plugin
  API version.
- **Registry:** every release of a registry entry states its plugin API version (wave D2, see (l)); the manifest of
  the JAR stays authoritative and is checked when a plugin is installed, upgraded or loaded.
- **The declaration is a statement of the author,** not a statement about trust or safety.

**Maintenance:** an additive change of the plugin API raises the minor; a breaking change of the core, theme or layout
API raises the major; a breaking change of an experimental SPI raises at least the minor.

**Check (implemented in wave B5).** A test in `kuml-plugin-loader` writes the plugin API as a sorted list of
signature lines (with `kotlin-reflect`, a test dependency only) and compares it with the committed baseline of
`KumlPluginApi.VERSION`. The maintenance steps are in `docs/api-compatibility.adoc`.

- Every difference fails `check`, also an additive one.
- A removed line is breaking; a changed signature is a removed and an added line.
- An added line is additive. It is breaking if its type is already in the baseline and it is an abstract member or
  a supertype of a non-sealed interface or abstract class.
- A breaking change of stabilising API needs major+1 (minor 0). A breaking change of experimental API and every
  additive change need at least minor+1.
- Experimental are `dev.kuml.plugin.api.{codegen,reverse,renderer}`, `dev.kuml.codegen`, `dev.kuml.core.model` and
  `dev.kuml.uml`; everything else counts as stabilising. A test ensures that stabilising types refer to no
  experimental type.
- A new enum constant and a new sealed subtype count as additive. Risk: an exhaustive `when` in a plugin without
  `else` then fails at runtime on the new value.
- All baselines stay in the repository, and each step between two of them has to be large enough.

Open: the loader rule accepts plugins of the previous major `M-1`. After a breaking change that raises the major,
incompatible plugins of the previous major would still be loaded. This needs its own decision.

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
local process could exchange a directory between check and write; if writing fails, files already written stay.

**Existing files (decided in wave C2).** Regular files in the output directory are overwritten, as the built-in
generators do; otherwise every second generation would need a flag. The rejected alternative was to refuse and to add
`--overwrite`. Before the first write the host also checks every existing target (no link on the way, no directory or
other non-regular file where a file has to be written, no file where a directory is needed), so that such a conflict
changes nothing.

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
model are unchecked.

**Time limit and script output (implemented in wave C3).** The adapter runs `analyze` and the reading of its result on
a daemon thread of its own and waits at most 300 seconds (`kuml reverse --plugin-timeout`). Then it interrupts the
thread and reports `REV-PLUG-011`. The limit ends the waiting, not the plugin: code that ignores the interrupt, its
memory use, file access and started processes go on until the process ends. It does not cover loading, the
constructor, `engines()`, the globs or writing the returned model; `System.exit` and running out of memory remain
possible. `kuml reverse` writes a script that `kuml render` executes later. The printers therefore write names and ids
as escaped string literals, also inside `// TODO` comments, and write control and bidi characters as `\uXXXX`. For a
plugin engine the CLI refuses a model that is not a class, deployment or state diagram.

### (e) Permissions
Declared permissions are not enforced today. Plugin code runs with the full rights of the user. A valid signature says
who signed a plugin, not that it is safe.

### (f) Where plugins run
Plugins run in the CLI today (`kuml render`, `kuml generate`, `kuml reverse` and the `kuml plugin` commands) and
later in the Desktop app. They never run on servers.

### (g) Marking
`@ExperimentalKumlPluginApi` (in `kuml-plugin-api-core`) is an opt-in marker of level **WARNING**. It is applied with
`@SubclassOptInRequired` to `KumlCodegenPlugin`, `KumlReversePlugin` and `KumlRendererPlugin`, because only
implementers are affected; loading, calling and `is` checks stay silent.

- Existing third-party sources for codegen, reverse and renderer plugins keep compiling. Level ERROR would break them
  on upgrade without any API change. The exception: builds with `allWarningsAsErrors` fail until `@OptIn` is added.
- Opt-in works at compile time and for Kotlin only. Existing JARs are not affected, and Java authors see nothing.
- The host types of (a) are not annotated. Their modules do not depend on `kuml-plugin-api-core`; their status is
  documented here and in the handbook only.

### (h) Class loader (implemented in wave B3)
Each plugin JAR has its own `PluginClassLoader`. Since wave C1 it is no `URLClassLoader`: it serves classes and
resources from the bytes of the JAR in memory, see (i), and does not follow `Class-Path` in the JAR manifest. Its parent resolves the JDK first and then, from the host, only
the plugin API. This is an **API boundary, not a sandbox**: it decides what a plugin can link against by name, so
that the plugin API is the only thing a plugin author can depend on by accident.

- **Exact allowlist of top-level classes.** The part of a name before the first `$` counts, so nested classes,
  companions and serializers of a listed class are included. The filter is fail-closed: a new host class is hidden.
  Package filtering is not possible, the packages are mixed (`dev.kuml.layout` also holds `LayoutEngineRegistry`).
- **`kotlin.*` is visible except `kotlin.script.*`.** kotlin-reflect is visible if the host has it, which is not
  guaranteed. A second, bundled kotlin-reflect would not fit the reflection factory of the host's standard library.
- **`org.jetbrains.annotations.*` and `dev.kuml.plugin.api.*`** (the six packages) are visible.
- **kotlinx (serialization, coroutines), slf4j, kotlin-logging and all other libraries of the host are hidden.** A
  plugin bundles what it needs. The generated `serializer()` of host types cannot be used together with a bundled
  serialization library (`LinkageError`).
- **PDFBox is hidden** although the CLI has it: its version is an implementation detail of `kuml-workspace-pdf`.
- **JDK** means everything the platform class loader resolves. This includes JDK tool modules that the application
  class loader defines, such as `com.sun.source`.
- **Resources:** only the class files of visible classes. No `META-INF/services` of the host is visible, else
  `ServiceLoader` would find providers whose classes are hidden.
- **Context class loader:** while the host loads a plugin, obtains its contributions and calls codegen generators,
  reverse engines, layout engines (since wave C2) and renderers (since wave P1) through the adapters, the context
  class loader is the plugin loader. Themes are data and need no adapter.
- **Messages:** if a plugin fails because of a hidden host class, the loader names that class and explains why.

Ways around the boundary remain and are not closed: `KumlPlugin::class.java.classLoader` and the loader of every
other shared type, the system class loader, reflection, and full access to files, network and processes with the
rights of the user.

### (i) Install record (implemented in wave C1)
A JAR in a plugin directory is loaded only if the directory records it.

- **Format:** one file `installed-plugins.json` per plugin directory, `{"schemaVersion": 1, "plugins": [...]}`.
  An entry holds `id`, `version`, `fileName`, `sha256`, `source` (`file`, `registry`, `adopted`), `origin` (file name,
  or URL without user info, query and fragment), `signature` (`verified`, `unverified-accepted`, `check-skipped`,
  `not-checked`), `declaredPermissions` (not enforced) and `installedAt`. At most 8 MiB.
- **Scope:** every scanned directory needs its own record: `~/.kuml/plugins`, `$KUML_HOME/plugins` and extra paths.
  There is no exception for system-wide plugins.
- **Loading order:** compatibility; the record has to name the file (else the JAR is not read); the JAR is read once
  into memory (at most 128 MiB) and its SHA-256 is compared with the record; only then it is unpacked (at most
  256 MiB, 100,000 entries), the manifest of these bytes is compared with the one that was scanned, and a class
  loader is created. Classes and resources come from these bytes only, so there is no gap between check and use.
  Multi-release entries are applied.
- **Out of memory:** running out of memory while the host reads or unpacks a JAR refuses that JAR
  (`UNREADABLE_JAR`) and the others still load. An `OutOfMemoryError` from plugin code stays fatal.
- **Fail closed:** without a record every JAR of the directory is refused (`NOT_RECORDED`); another hash is
  `MODIFIED`; a record that cannot be read or has a newer schema is `RECORD_UNUSABLE`, and nothing overwrites it.
  A refused JAR does not shadow another JAR of the same id.
- **Writing:** `install`, `upgrade`, `remove` and `adopt` hold the lock file `.installed-plugins.lock` (never
  deleted; released by the operating system if a process dies). The record is replaced atomically. An installation
  records old and new JAR before it swaps the files, so that a crash leaves a loadable plugin. The loader takes no
  lock.
- **Adopt:** `kuml plugin adopt [--system] <jar-file-name>` records a JAR that is already there, without running
  its code and without a signature check. Nothing is adopted silently; there is no database migration.
- **Development:** `kuml plugin install --force --skip-signature-check build/libs/x.jar`. There is no environment
  variable or system property that switches the check off.
- **What it protects against:** JARs that are put into a plugin directory or changed by accident or in passing.
  It does **not** protect against somebody who can write to the home directory: that person can change the record
  too.

### (j) Use in the CLI (implemented in wave C2)
`kuml render` (`--theme`, the theme of `kuml.config.kts`, `--layout`, the layout engine named by a diagram) and
`kuml generate --plugin` (UML class diagrams) find installed contributions by name; since wave C3 so does
`kuml reverse --lang <engine id>`. `--lang auto` and `--list-engines` never load a plugin. Since wave P1
`kuml render -f <format>` finds renderer plugins by output format, see (k); an unknown format exits with the script
error code (3, formerly the usage error 2), options that have no effect with a plugin format with 2, a target that
cannot be written with 4.

- **Built-ins first and always winning.** The built-ins are registered first. If the name is known, no plugin
  directory is read and no plugin code runs. A plugin can therefore never replace a built-in, and automatic engine
  selection never picks a plugin engine.
- **On demand.** Only for an unknown name are the plugins loaded whose manifest has the matching category (record and
  compatibility as above). Their contributions are collected, not registered; only the requested one is.
- **Ambiguity is an error.** Two plugins with the same name are refused; neither the user nor the system directory
  wins.
- **Errors** name the registered names, the names that plugins offer and the JARs that could not be used (at most 10),
  and exit with the script error code, like unknown built-in names. A failing layout engine is reported the same way.
- **Diagrams without a selectable engine** (not UML, not ERM): an unknown `--layout` is an error instead of being
  ignored.
- **ERM** code generation never loads plugins.
- **Reverse engines are not registered.** `PluginContributions.reverseEngine` returns the engine itself; there is no
  global state.
- `PluginLoader.load` (used by `kuml plugin reload`) registers everything, but no name that a built-in or an earlier
  plugin already has; these are reported as conflicts.

Remaining risk: asking for a plugin name runs the code of **all** recorded plugins of that category. A plugin that
hangs, calls `System.exit` or runs out of memory can disturb that run, but not runs that use built-ins only.

Rejected alternative: registering all plugins at start. Every run would then execute all plugin code, and the order of
registration would decide which contribution of a name wins.

### (k) Renderer plugins (implemented in wave P1)
`kuml render -f <format>` calls an installed `KumlRendererPlugin` for a format that is not built in. The SPI is
unchanged (`KumlModel` in, bytes out); the plugin API version stays `1.0`.

- **Selection.** Only `-f` selects a plugin, never the suffix of `-o`. The renderer is looked up before the script is
  evaluated; there is no registry. Format names are lower-case letters, digits and single hyphens, at most 32
  characters; a plugin that declares another name is not loaded or installed. Built-in formats cannot be taken. Two
  plugins with the same format are ambiguous, whatever their diagram types; within one plugin the first renderer of a
  format counts.
- **UML only.** `ErmModel` and `Sysml2Model` are no `KumlElement` and do not fit into `KumlModel.root`, and the types
  of C4, BPMN, Blueprint and UI are hidden from plugins. Other diagrams are a script error.
- **Diagram type keys.** `uml-` plus the `DiagramType` in lower case with `-` for `_` (`uml-class`,
  `uml-use-case`); `*` means everything the host passes in. The keys are experimental like the whole SPI. `c4-...`
  keys are never asked for.
- **No layout, no theme.** The plugin gets the model only: `root` is the `KumlDiagram`, `options` is empty. Options
  that would have no effect (`--theme`, `--layout`, `--screen` and so on) are refused; a theme from the configuration
  file gives a note.
- **Output.** 1 byte to 256 MiB. The target must not be a symbolic link, must be a regular file if it exists, and must
  not be the input script. An existing regular file is replaced. It is checked before the plugin runs and again when
  writing.
- **Failures.** The message of a plugin exception is never printed.
- **No sandbox, no time limit.** The plugin runs in the process of the CLI with the rights of the user; a renderer
  that does not return blocks the command.

Still open from the reasons of wave C3: layout and theme in the SPI (a change of the experimental API, at least
version 1.1), diagrams that are not UML, an example that draws the diagram (the PDF example writes name, language and
level only), and a time limit.

Rejected: a separate `--renderer` option (a second way to say the format), selection by the suffix of `-o` (plugin
code would run without being asked for), and an SPI with layout and theme in this wave.

### (l) Installing from the registry (wave D2)
`kuml plugin install <id>[@version]` installs a release of the registry; `upgrade` and `check-updates` use the same
source.

**Source.** Only `releases` of an index entry (version, plugin API version, optional `kumlVersionRange`, URL, SHA-256,
size, permissions). `version`, `downloads` and `sha256` of the entry are derived fields for older clients and are not
read for this.

**Selection.** The newest release, ordered by version, whose plugin API version and `kumlVersionRange` fit (the rule of
(c)). `@version` means exactly that release, without fallback. A version listed twice is not usable. `upgrade` never
installs an older version, also not with `--force`.

**Order of checks.** Download (URL, addresses, size, SHA-256); SHA-256 again on the bytes that are opened; manifest
(id, version, plugin API version, permissions as a set) against the index; compatibility; signature; for `upgrade`
consent to new permissions; installation as before (staged copy, hash, trial load, atomic rename). No plugin code runs
before the signature check has passed, and the JAR is not opened before its hash matches.

**Transport.** https on port 443, no user information, no IP address as host, no trailing dot; every address of a host
public (the block lists of the registry check, DNS64 addresses by their embedded IPv4 address); the connection goes to
exactly the checked addresses (OkHttp `Dns`), TLS is verified against the host name; redirects by hand, at most 5,
each checked; one URL parser for all of it; no proxy; size cap, idle timeouts and one deadline for the whole download;
messages never contain a query. `.sig` counts as absent only on HTTP 403, 404 or 410.

**Decisions.** `install <id>` only shows permissions, it asks no question (also with `--force`). OkHttp is a direct
dependency of `kuml-plugin-loader`; none of its types is public.

**Residual risks and open points.**

- The index is not signed. Whoever controls it chooses URL, hash and signing keys; with `--allow-unsigned` the hash is
  the only protection, and it comes from the same index.
- No proxy support for downloads or for the index; the way out is to download by hand and install the file.
- `upgrade` trusts the registry keys only, while `install <id>` also trusts the local keyring and `--trusted-key`.
- Installing from the desktop app or through MCP does not exist.

### (m) Registry client hardening and release entries (wave D3)

**Index.** `PluginRegistryClient` uses the same HTTP core as `PluginDownloader` (the transport rules of (l)), with a
size cap of 8 MiB and a deadline of 30 s. `baseUrl` can only be set from code and obeys the same rules; there is no
environment variable or option, and no exception for loopback addresses in production. Tests override `protected`
hooks. A private registry on an internal address or another port is refused; that was never documented.

**Defects.** "Defective" means not decodable: wrong type, missing required field, `null`. A defective release is
left out, a defective entry is left out as a whole, both with a warning. An entry with a defective signing key is left
out completely: dropping a single key could drop a revocation. Values that decode but make no sense (hash, size,
URL) are refused when that release is used. So if the newest release is skipped, an older compatible one is
installed; the warning says why. The author rules below do not apply in the client.

**Release entries.** `kuml plugin release-entry <jar> --url <url>` prints the `releases` element of the index. It
applies the rules of the registry (URL, strict ZIP subset, raw manifest, a `kumlVersionRange` that excludes
0.60.0), which are duplicated in `kuml-cli` from `plugins.kuml.dev` and have to be kept in step. The JAR is read by
a port of the registry's ZIP reader, and no plugin code runs. It lives entirely in `kuml-cli` and has no ABI.

**Open points.**

- The desktop registry tab does not show the warnings, and `plugin info` stays silent.
- No `kuml plugin` command is available through MCP.
- The index is still not signed.

## Alternatives considered
- A loopback exception in the production client for local registries: an opt-out that anything able to set the URL
  would get.
- `java.util.zip.ZipFile` in the authoring command: it accepts duplicate entries, ZIP64 and bytes in front, which
  the registry refuses.
- Applying the author rules in the client: released plugins would become uninstallable by a rule change.
- The JDK `HttpClient`: it resolves names itself and cannot be bound to a checked address.
- Checking the address after connecting: the request would already have been sent.
- Using `version`, `downloads` and `sha256` of an entry: they say nothing about plugin API version or size.
- Registering plugin reverse engines in `ReverseEngineRegistry`: global state, and `--lang auto` or `--list-engines`
  would run plugin code.
- A time limit without an option: large source trees would have no way past it.
- Stopping a hanging plugin with `Thread.stop`: not usable in current JDKs.
- A worker process for the analysis: the right way to stop plugin code, but part of the sandbox work of (d).
- A side file per JAR: no single place to lock, and a copied JAR brings its own.
- A temporary copy loaded by `URLClassLoader`: the copy can be changed after the check.
- An environment variable that switches the check off: anything that can set it can bypass the check.
- Adopting existing JARs silently: it would record exactly the files the check is meant to stop.
- Trusting `$KUML_HOME` without a record: a silent back door.
- Class loader filtering by package: the host packages are mixed.
- A child-first loader: a plugin could then ship its own copy of API types, which would not fit the host.
- PDFBox visible to plugins: it would freeze an internal dependency of the CLI as plugin API.
- Reverse SPI with paths: the plugin needs file access, which a sandbox would have to grant.
- File selection by extension only: `.d.ts` files in `node_modules` would use up the file limit.
- A `suspend` engine method: a later worker process needs a plain call; the code generator SPI is not suspending either.
- Level ERROR: forces every implementer to acknowledge, but breaks existing sources on upgrade.
- Marker on every declaration including host types: needs a dependency from the host modules on the plugin API and
  opt-ins all over the host.
- Documentation only: an author would not notice while compiling.
- The plugin API version as a `META-INF/MANIFEST.MF` attribute: the plugin already has its own manifest file, and
  every build would have to be changed.
- Ignoring `kumlVersionRange`: a plugin that its author excludes would be loaded silently.
- Reading a missing declaration as `1.0`: plugins built against older SPIs would be accepted.
- Comparing only the `.api` dumps: they see neither generics nor nullability, so the breaks of waves B2 and B2b
  would have been invisible.
- Comparing with the Git history: CI uses shallow clones, and the released state is not a property of a commit.

## Consequences
- Wave B1: additive ABI change (one annotation class), no signature or behaviour changes.
- Wave B2: breaking change of the experimental codegen SPI. `generators()` returns `KumlPluginGenerator`; existing
  codegen plugin JARs have to be rebuilt. The JVM signature of `generators()` is unchanged (type erasure), so the ABI
  dump does not show the break; the loader reports such a JAR as not registrable.
- Host types are not marked in the code.
- Wave B2b: breaking change of the experimental reverse SPI. `engines()` returns `KumlPluginReverseEngine`; the ABI
  dump does not show the break (type erasure). Such a JAR now fails while loading, which also calls `engines()`.
- Wave B3: no ABI or manifest change, but a behaviour change. Plugins that use host classes or libraries of the
  host outside the plugin API no longer load or fail at first use; they have to bundle their libraries. The PDF and
  ELK example plugins are built as `*-plugin.jar` with the Shadow plugin.
- Wave B4: behaviour change, JARs without `pluginApiVersion` are no longer loaded or installed. ABI change of
  `kuml-plugin-loader` (`PluginManifest`, `VersionMismatchException`, `PluginCompatibility`), which is not part of the
  plugin API; additive `KumlPluginApi` in the core module.
- Wave B5: no ABI, manifest or behaviour change; only test tooling and the baseline `1.0`.
- Wave C1: behaviour change, JARs without a record are no longer loaded, also those installed by earlier versions.
  ABI change of `kuml-plugin-loader` (`PluginClassLoader`, `PluginLoader.loadJar`, the package `install`, new
  failure reasons), which is not part of the plugin API.
- Wave C2: behaviour change, `render` and `generate` run plugin code for a name that is not built in, and `--layout`
  with an unknown name is refused for all diagram types. Additive ABI change of `kuml-plugin-loader`
  (`PluginContributions`, `PluginUseResult`, `PluginContributionKind`, `PluginNameConflict`,
  `PluginExecutionException`, `PluginLoadReport.conflicts`). No plugin API change, no migration.
- Wave C3: behaviour change, `reverse` runs plugin code for an unknown `--lang`; `kuml transform` no longer writes
  through links below the output directory. Additive ABI change of `kuml-plugin-loader`
  (`PluginContributionKind.REVERSE`, `PluginUseResult.ReverseEngine`, `PluginContributions.reverseEngine`). No plugin
  API change, no migration.
- Wave D2: behaviour change, `upgrade` and `check-updates` read `releases` only and downloads need a size and a
  SHA-256. ABI breaks of `kuml-plugin-loader` (`PluginDownloader.download`, `DownloadedPlugin`, `UpdateCheckService`,
  `PluginUpdateInfo`, `PluginRegistryEntry`), additions `PluginRelease`, `PluginReleaseChoice`,
  `PluginReleaseSelection`, a `PluginCompatibility.incompatibility` overload and two `PluginUpdateState` values. No
  plugin API change, no migration.
- Wave D3: behaviour change, the index is fetched without a proxy and only from public https addresses, defective
  entries are skipped, `install <id>` refuses an installed plugin before any network access. ABI change of
  `kuml-plugin-loader` (`PluginRegistryClient` is `open` with new constructor parameters and `protected` hooks;
  `PluginRegistryIndex` and `UpdateCheckResult` have a `warnings` property). New command `plugin release-entry`. No
  plugin API change, no migration.
- Wave P1: behaviour change, `render` runs renderer plugin code for a format that is not built in; an unknown `-f`
  exits with 3 instead of 2; renderer plugins with an invalid format name are not loaded. Additive ABI change of
  `kuml-plugin-loader` (`PluginRenderer`, `PluginContributions.renderer`, `PluginUseResult.Renderer`,
  `PluginContributionKind.RENDERER`). No plugin API change, no migration.
