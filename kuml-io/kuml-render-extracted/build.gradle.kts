plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

// Wave B2 — file-less, in-memory render of every diagram family (UML, C4, SysML 2, BPMN, Blueprint, ERM, UI).
// Shared by the MCP server and the web server; deliberately free of Ktor/Clikt so kuml-mcp can depend on it.
dependencies {
    api(project(":kuml-core:kuml-core-script")) // ExtractedDiagram
    api(project(":kuml-renderer:kuml-layout-api")) // LayoutResult
    api(project(":kuml-renderer:kuml-themes-core")) // KumlTheme
    api(project(":kuml-io:kuml-io-svg")) // UiRenderSelection, SvgRenderOptions
    api(project(":kuml-renderer:kuml-layout-bridge")) // LayoutSpecFinding
    api(project(":kuml-metamodel:kuml-metamodel-erm")) // ErmNotation
    api(project(":kuml-io:kuml-io-latex")) // LatexRenderOptions

    implementation(project(":kuml-core:kuml-core-model"))
    implementation(project(":kuml-metamodel:kuml-metamodel-uml"))
    implementation(project(":kuml-metamodel:kuml-metamodel-c4"))
    implementation(project(":kuml-metamodel:kuml-metamodel-sysml2"))
    implementation(project(":kuml-metamodel:kuml-metamodel-kerml"))
    implementation(project(":kuml-metamodel:kuml-metamodel-bpmn"))
    implementation(project(":kuml-metamodel:kuml-metamodel-blueprint"))
    implementation(project(":kuml-metamodel:kuml-metamodel-ui"))
    implementation(project(":kuml-renderer:kuml-layout-elk"))
    implementation(project(":kuml-renderer:kuml-layout-grid"))
    implementation(project(":kuml-io:kuml-io-png"))

    implementation(libs.slf4j.api)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(project(":kuml-core:kuml-core-dsl"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
