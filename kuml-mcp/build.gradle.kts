plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

application {
    mainClass.set("dev.kuml.mcp.MainKt")
    applicationName = "kuml-mcp"
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlin.logging) // Main.configureLogging(): silence the startup banner on stdout
    implementation(project(":kuml-codegen:kuml-codegen-api"))
    implementation(project(":kuml-codegen:kuml-gen-kotlin"))
    implementation(project(":kuml-codegen:kuml-gen-java"))
    implementation(project(":kuml-codegen:kuml-gen-sql"))

    implementation(project(":kuml-core:kuml-core-script"))
    implementation(project(":kuml-traceability")) // wave I4 — `kuml.matrix`
    // Wave P2 — read-only plugin tools (`kuml.plugin.*`). Brings okhttp for the one registry fetch.
    implementation(project(":kuml-plugin-loader"))
    // V2.0.27 — Behaviour-Runtime MCP tools
    implementation(project(":kuml-runtime:kuml-runtime-core"))
    // ADR-0015 / security fix B2 — sandboxed guard evaluation (TimeLimitedGuardEvaluator)
    // for ACT sessions started via kuml.run.* MCP tools. Previously missing entirely,
    // so ACT guard evaluation here had no time bound at all.
    implementation(project(":kuml-runtime:kuml-runtime-sandbox"))
    implementation(libs.kotlin.scripting.common)
    implementation(libs.kotlin.scripting.jvm)
    implementation(libs.kotlin.scripting.jvm.host)
    implementation(libs.kotlin.reflect)
    implementation(project(":kuml-core:kuml-core-dsl"))
    implementation(project(":kuml-core:kuml-core-ocl"))
    implementation(project(":kuml-renderer:kuml-layout-api"))
    implementation(project(":kuml-renderer:kuml-layout-elk"))
    implementation(project(":kuml-renderer:kuml-layout-grid"))
    implementation(project(":kuml-renderer:kuml-layout-bridge"))
    implementation(project(":kuml-renderer:kuml-themes-core"))
    implementation(project(":kuml-io:kuml-io-svg"))
    implementation(project(":kuml-io:kuml-io-png"))
    implementation(project(":kuml-io:kuml-render-extracted")) // wave B2 — shared render of all diagram families
    implementation(project(":kuml-metamodel:kuml-metamodel-uml"))
    implementation(project(":kuml-metamodel:kuml-metamodel-c4"))
    implementation(project(":kuml-metamodel:kuml-metamodel-ui"))
    // ADR-0019 wave 2a — UI authoring benchmark (dev.kuml.mcp.uibench): LlmBackend interface only (no HTTP client).
    implementation(project(":kuml-llm:kuml-llm-core"))
    // The real model backend is needed to compile the `uiBench` entry point only. It is deliberately not a runtime
    // dependency: the shipped kuml-mcp distribution carries no Anthropic code (see `uiBenchRuntime`). Its only HTTP
    // client is okhttp from `kuml-plugin-loader`, used for the read-only plugin registry fetch.
    compileOnly(project(":kuml-llm:kuml-llm-anthropic"))
    // SLF4J backend — see gradle/libs.versions.toml. This module owns the single
    // repo-wide `logback.xml`, because it is the deepest node in the dependency
    // graph among the modules that ship a backend
    // (kuml-mcp ⊂ kuml-ai-tools ⊂ kuml-cli ⊂ kuml-desktop), so exactly one
    // logback.xml is ever on any runtime classpath.
    runtimeOnly(libs.logback.classic)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    // McpStdoutPurityTest / LoggingSecurityPinsTest inspect the parsed Logback
    // configuration directly (JoranConfigurator, LoggerContext, ConsoleAppender) —
    // needs compile-time access, unlike production code which only ever touches
    // the SLF4J facade.
    testImplementation(libs.logback.classic)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgs("-Xmx512m")
}

// ─────────────────────────────────────────────────────────────────────────────
// Source-style validation worker (`kuml.validate` positional-argument check).
// Same wiring and rationale as kuml-cli/build.gradle.kts — see the comment
// there for the full explanation (kuml-style-worker's unshaded kotlin-compiler
// must never share a classpath with this module's kotlin-compiler-embeddable).
// ─────────────────────────────────────────────────────────────────────────────
val styleWorkerRuntime =
    configurations.create("styleWorkerRuntime") {
        // See kuml-cli/build.gradle.kts's identical block for why this force
        // lives here (the consumer) rather than in :kuml-style-worker itself.
        resolutionStrategy {
            force("org.jetbrains.kotlin:kotlin-reflect:${libs.versions.kotlin.get()}")
        }
    }

dependencies {
    styleWorkerRuntime(project(path = ":kuml-style-worker"))
}

val copyStyleWorkerLibForTest =
    // Sync, not Copy — see kuml-cli/build.gradle.kts's identical block for why.
    tasks.register<Sync>("copyStyleWorkerLibForTest") {
        description = "Stages the :kuml-style-worker runtime classpath for test-time discovery via -Dkuml.style.lib."
        from(styleWorkerRuntime)
        into(layout.buildDirectory.dir("style-worker-lib"))
    }

tasks.withType<Test>().configureEach {
    dependsOn(copyStyleWorkerLibForTest)
    systemProperty(
        "kuml.style.lib",
        layout.buildDirectory
            .dir("style-worker-lib")
            .get()
            .asFile.absolutePath,
    )
}

distributions {
    main {
        contents {
            // Gradle 9 strict duplicate check: a transitive Compose artifact can land twice on the runtime classpath.
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
            from(styleWorkerRuntime) { into("lib/style") }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// V3.2.17 — Bundle the DSL reference handbook pages and curated vault examples
// as classpath resources for the `kuml://dsl/reference` and `kuml://dsl/examples`
// MCP resources (see ResourceRegistry.kt). Declarative `from(...)` copy specs
// (not a custom `doLast`/`doFirst` task) keep this Configuration-Cache-safe —
// see CLAUDE.md "kuml-packaging Exec-Task doFirst" pitfall.
//
// - reference: the four DSL-reference handbook pages (not authoring-mcp.adoc,
//   which documents the MCP server itself, not the DSL).
// - examples: the curated vault-examples Markdown files, sourced from the
//   `kuml-vault-examples-tests` module's test resources (already the
//   classpath-resource mirror of the vault per CLAUDE.md's Classpath-Resource
//   rule — never read absolute vault paths here).
// ─────────────────────────────────────────────────────────────────────────────
val handbookReferenceDir = rootProject.layout.projectDirectory.dir("docs/handbook/modules/reference/pages")
val vaultExamplesDir =
    rootProject.layout.projectDirectory.dir(
        "kuml-tests/kuml-vault-examples-tests/src/test/resources/vault-examples",
    )

// The kUML version the plugin tools check compatibility against (see McpVersion).
// WriteProperties with a plain string keeps this configuration-cache safe.
val projectVersionForResources = version.toString()
val generatedVersionDir = layout.buildDirectory.dir("generated/resources/version")

val generateVersionProperties =
    tasks.register<WriteProperties>("generateVersionProperties") {
        destinationFile.set(generatedVersionDir.map { it.file("dev/kuml/mcp/version.properties") })
        property("version", projectVersionForResources)
        comment = "Generated by :kuml-mcp:generateVersionProperties."
    }

tasks.named<ProcessResources>("processResources") {
    from(generateVersionProperties.flatMap { it.destinationFile }) {
        into("dev/kuml/mcp")
    }
    from(handbookReferenceDir) {
        include("uml-dsl.adoc", "sysml2.adoc", "c4-dsl.adoc", "bpmn-dsl.adoc")
        into("dsl/reference")
    }
    from(vaultExamplesDir) {
        include("*.md")
        into("dsl/examples")
    }
    // MCP prompts (PromptRegistry.kt): the kUML primers of the GCR benchmark, shipped byte for byte.
    // research/gcr-benchmark is the single source; gcr_common.py reads the same files.
    from(rootProject.layout.projectDirectory.dir("research/gcr-benchmark/primers/kuml")) {
        include("*.txt")
        into("prompts/primers")
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ADR-0019 wave 2a — optional live run of the UI authoring benchmark. NOT part of `check` or CI.
//   ANTHROPIC_API_KEY=... ./gradlew clean :kuml-mcp:uiBench --args="--model <id> --out build/ui-bench"
// The key is read from the environment only (never an argument: process lists), and never written to files or logs.
// ─────────────────────────────────────────────────────────────────────────────
val uiBenchRuntime = configurations.create("uiBenchRuntime")

dependencies {
    uiBenchRuntime(project(":kuml-llm:kuml-llm-anthropic"))
}

tasks.register<JavaExec>("uiBench") {
    group = "verification"
    description = "Runs the UI authoring benchmark against a live model (needs ANTHROPIC_API_KEY; not part of check)."
    mainClass.set("dev.kuml.mcp.uibench.UiBenchMainKt")
    classpath = sourceSets["main"].runtimeClasspath + uiBenchRuntime
    workingDir = layout.projectDirectory.asFile
}
