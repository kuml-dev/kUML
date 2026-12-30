plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

dependencies {
    api(project(":kuml-plugin-api:kuml-plugin-api-core"))
    api(project(":kuml-plugin-api:kuml-plugin-api-theme"))
    api(project(":kuml-plugin-api:kuml-plugin-api-renderer"))
    api(project(":kuml-plugin-api:kuml-plugin-api-layout"))
    api(project(":kuml-plugin-api:kuml-plugin-api-codegen"))
    api(project(":kuml-plugin-api:kuml-plugin-api-reverse"))
    implementation(project(":kuml-renderer:kuml-themes-core"))
    implementation(project(":kuml-renderer:kuml-layout-api"))
    implementation(project(":kuml-codegen:kuml-codegen-api"))
    implementation(project(":kuml-codegen:kuml-codegen-reverse-api"))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp) // PluginDownloader: the only client here that can pin a connection to checked addresses

    testImplementation(project(":kuml-core:kuml-core-model"))
    testImplementation(project(":kuml-metamodel:kuml-metamodel-uml"))
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.kotest.property)
    // Only for the plugin API snapshot (dev.kuml.plugin.loader.apicheck).
    testImplementation(libs.kotlin.reflect)
}

// Manual step after an intended plugin API change (docs/api-compatibility.adoc). Part of no lifecycle task.
tasks.register<JavaExec>("writePluginApiBaseline") {
    group = "verification"
    description = "Writes the plugin API baseline for KumlPluginApi.VERSION. Never overwrites."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.kuml.plugin.loader.apicheck.WritePluginApiBaselineKt")
    args(
        layout.projectDirectory
            .dir("src/test/resources/plugin-api-baseline")
            .asFile.absolutePath,
    )
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
