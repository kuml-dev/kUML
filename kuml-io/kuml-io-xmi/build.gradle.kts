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
    // No EMF/JDOM. Output is written by hand; input is read with the JDK StAX parser (hardened, see OmgXmlReader).
    implementation(libs.kotlin.logging)
    // kotlin-logging delegates to SLF4J on the JVM; no backend: library module.
    implementation(libs.slf4j.api)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(project(":kuml-core:kuml-core-dsl"))
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
