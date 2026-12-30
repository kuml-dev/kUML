plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.shadow)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

// Plugins see no libraries of the kUML installation, so the plugin JAR bundles PDFBox (and what it needs).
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
}

dependencies {
    implementation(project(":kuml-plugin-api:kuml-plugin-api-renderer"))
    implementation(project(":kuml-plugin-api:kuml-plugin-api-core"))
    implementation(project(":kuml-core:kuml-core-model"))
    implementation(libs.pdfbox)
    bundled(libs.pdfbox)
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
    val appended = listOf("META-INF/LICENSE", "META-INF/NOTICE", "META-INF/LICENSE.txt", "META-INF/NOTICE.txt")
    appended.forEach { append(it) }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    filesNotMatching(appended + "META-INF/services/**" + "META-INF/*.kotlin_module") { duplicatesStrategy = DuplicatesStrategy.EXCLUDE }
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
