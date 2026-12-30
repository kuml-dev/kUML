plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.shadow)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

// ElkLayoutEngine is not part of the plugin API, so the plugin JAR bundles its own copy with ELK, EMF, Guava and
// Xbase. kuml-layout-api stays in the bundle because of its file facades (LayoutGraphKt), which plugins cannot
// see; the types of the plugin API still come from the host, which is asked first.
val bundled: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Attribute.of("org.jetbrains.kotlin.platform.type", String::class.java), "jvm")
        attribute(
            TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
            objects.named(TargetJvmEnvironment.STANDARD_JVM),
        )
    }
    // Kotlin and kotlinx are not bundled: the standard library comes from the host.
    exclude(group = "org.jetbrains.kotlin")
    exclude(group = "org.jetbrains.kotlinx")
    exclude(group = "org.jetbrains")
}

dependencies {
    implementation(project(":kuml-plugin-api:kuml-plugin-api-layout"))
    implementation(project(":kuml-plugin-api:kuml-plugin-api-core"))
    implementation(project(":kuml-renderer:kuml-layout-api"))
    implementation(project(":kuml-renderer:kuml-layout-elk"))
    bundled(project(":kuml-renderer:kuml-layout-elk"))
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
}

// Keeps the fat JAR out of the published Java component (Maven Central gets the thin JAR only).
shadow {
    addShadowVariantIntoJavaComponent.set(false)
}

// The installable plugin is the `-plugin.jar`; the plain `jar` stays thin and does not run on its own.
tasks.shadowJar {
    archiveClassifier.set("plugin")
    configurations.set(listOf(bundled))
    mergeServiceFiles()
    // Several libraries bring a file of the same name: service files are merged and license texts appended
    // (both need every copy), of everything else the first one wins.
    val appended = listOf("META-INF/LICENSE", "about.html")
    appended.forEach { append(it) }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    filesNotMatching(appended + "META-INF/services/**" + "META-INF/*.kotlin_module") { duplicatesStrategy = DuplicatesStrategy.EXCLUDE }
    // The layout engine of the bundle is handed out by the plugin, not found through a service file.
    exclude("META-INF/services/dev.kuml.*")
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
