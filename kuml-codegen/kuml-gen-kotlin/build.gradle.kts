plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

dependencies {
    api(project(":kuml-codegen:kuml-codegen-api"))
    implementation(libs.kotlin.logging)
    implementation(libs.slf4j.api)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    // Wave F2: the generated sources are compiled in the tests (K2JVMCompiler in-process).
    testImplementation(libs.kotlin.compiler.embeddable)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
