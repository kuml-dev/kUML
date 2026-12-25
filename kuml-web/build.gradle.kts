plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("dev.kuml.web.MainKt")
    applicationName = "kuml-web"
}

dependencies {
    implementation(project(":kuml-core:kuml-core-model"))
    implementation(project(":kuml-core:kuml-core-dsl"))
    implementation(project(":kuml-core:kuml-core-script"))
    implementation(project(":kuml-metamodel:kuml-metamodel-uml"))
    implementation(project(":kuml-metamodel:kuml-metamodel-c4"))
    implementation(project(":kuml-metamodel:kuml-metamodel-sysml2"))
    implementation(project(":kuml-metamodel:kuml-metamodel-kerml"))
    implementation(project(":kuml-metamodel:kuml-metamodel-bpmn")) // V3.1.6 — BPMN web render
    implementation(project(":kuml-metamodel:kuml-metamodel-erm")) // V3.4.x — ERM web render
    implementation(project(":kuml-renderer:kuml-layout-api"))
    implementation(project(":kuml-renderer:kuml-layout-bridge"))
    implementation(project(":kuml-renderer:kuml-layout-elk"))
    implementation(project(":kuml-renderer:kuml-layout-grid"))
    implementation(project(":kuml-renderer:kuml-themes"))
    implementation(project(":kuml-renderer:kuml-themes-core"))
    implementation(project(":kuml-io:kuml-io-svg"))
    implementation(project(":kuml-io:kuml-io-png"))
    implementation(project(":kuml-io:kuml-io-latex"))
    implementation(project(":kuml-io:kuml-render-extracted")) // wave B2 — shared render of all families

    // Scripting (needed for KumlScriptHost)
    implementation(libs.kotlin.scripting.common)
    implementation(libs.kotlin.scripting.jvm)
    implementation(libs.kotlin.scripting.jvm.host)
    implementation(libs.kotlin.reflect)

    // Ktor
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.serialization.json)

    implementation(libs.slf4j.api)
    runtimeOnly(libs.logback.classic)

    // Clikt (CLI for kuml serve)
    implementation(libs.clikt)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(kotlin("test"))
}

// On Windows `npm` is a .cmd shim that Gradle's Exec cannot start directly; go through cmd.exe there.
// (Plain value, evaluated at configuration time -- nothing here is captured by an execution-time lambda.)
val npmCommand: List<String> =
    if (System.getProperty("os.name").lowercase().contains("win")) listOf("cmd", "/c", "npm") else listOf("npm")

val installWebDependencies =
    tasks.register<Exec>("installWebDependencies") {
        group = "build"
        description = "Installs the locked kUML Web frontend dependencies."

        workingDir = projectDir
        commandLine(npmCommand + "ci")

        inputs.files("package.json", "package-lock.json")
        outputs.dir("node_modules")
    }

val buildWebFrontend =
    tasks.register<Exec>("buildWebFrontend") {
        group = "build"
        description = "Bundles the kUML Web frontend."

        dependsOn(installWebDependencies)
        workingDir = projectDir
        commandLine(npmCommand + listOf("run", "build:web"))

        inputs.files(
            "package.json",
            "package-lock.json",
            "vite.config.mjs",
        )
        inputs.dir("frontend")
        outputs.dir("src/main/resources/web/static/assets")
    }

tasks.named<ProcessResources>("processResources") {
    dependsOn(buildWebFrontend)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgs("-Xmx512m")
    // PlaywrightVersionSyncTest reads these files at run time. Declared as inputs, otherwise the build
    // cache would replay a green result after a Dependabot PR changed only package.json or a Dockerfile.
    inputs
        .files(
            "package.json",
            "package-lock.json",
            ".delivery/development/Dockerfile",
            ".delivery/runtime/Dockerfile",
        ).withPropertyName("playwrightVersionSyncFiles")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// ─────────────────────────────────────────────────────────────────────────────
// Gradle 9 strict duplicate handling — kuml-web transitively pulls in
// runtime-desktop-<version>.jar via both :kuml-renderer:kuml-themes (Compose
// KMP JVM target) and :kuml-io:kuml-io-png. Without an explicit strategy the
// distTar / distZip tasks fail with "Entry … is a duplicate but no duplicate
// handling strategy has been set." EXCLUDE keeps the first copy encountered.
// ─────────────────────────────────────────────────────────────────────────────
distributions {
    main {
        contents {
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
    }
}
