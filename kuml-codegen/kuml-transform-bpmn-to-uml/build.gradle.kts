plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

dependencies {
    api(project(":kuml-codegen:kuml-codegen-m2m"))
    api(project(":kuml-metamodel:kuml-metamodel-bpmn"))
    api(project(":kuml-metamodel:kuml-metamodel-uml"))
    implementation(project(":kuml-core:kuml-core-model"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(project(":kuml-core:kuml-core-script"))
    testImplementation(project(":kuml-core:kuml-core-dsl"))
    testImplementation(project(":kuml-io:kuml-io-bpmn"))
    testImplementation(project(":kuml-runtime:kuml-runtime-tokenflow"))
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
