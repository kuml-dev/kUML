plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

dependencies {
    api(project(":kuml-metamodel:kuml-metamodel-uml"))
    implementation(project(":kuml-core:kuml-core-model"))
    // Deliberately no EMF, JDOM, JAXP or StAX for the output: the writer emits the XML itself.
    implementation(libs.kotlin.logging)
    // kotlin-logging delegates to SLF4J on the JVM; no backend: library module.
    implementation(libs.slf4j.api)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(project(":kuml-core:kuml-core-dsl"))
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
