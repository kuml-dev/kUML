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
    // Profile API — pure Kotlin, no EMF dep; only the bridge (this module) touches EMF
    implementation(project(":kuml-profile:kuml-profile-api"))

    // Eclipse EMF / UML2 — JVM-only. kuml-cli bindet dieses Modul nur als `runtimeOnly` ein
    // (reflektiv geladen, ausgeliefert in allen JVM-Distributionen, UML-0058) — niemals als
    // `implementation`/`compileOnly`; das experimentelle Native Image lässt es per
    // `-Pkuml.noJvmOnlyIo=true` weg.
    implementation(libs.kotlin.logging)
    // kotlin-logging 8.x delegates to SLF4J on the JVM; the facade is not transitive. No backend: library module.
    implementation(libs.slf4j.api)
    implementation(libs.eclipse.emf.ecore)
    implementation(libs.eclipse.emf.ecore.xmi)
    implementation(libs.eclipse.uml2.uml)
    // Transitive UML2 deps — nicht automatisch aufgelöst da Eclipse-Maven-POMs keine Deps deklarieren
    runtimeOnly(libs.eclipse.uml2.types)
    runtimeOnly(libs.eclipse.uml2.common)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    // Import-then-generate tests
    testImplementation(project(":kuml-codegen:kuml-gen-kotlin"))
    testImplementation(project(":kuml-codegen:kuml-gen-java"))
    // Profile implementations for round-trip tests
    testImplementation(project(":kuml-profile:kuml-profile-autosar"))
    testImplementation(project(":kuml-profile:kuml-profile-spring"))
    testImplementation(project(":kuml-profile:kuml-profile-javaee"))
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
