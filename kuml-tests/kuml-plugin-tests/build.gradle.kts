plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

// The example plugin JARs. Deliberately NOT on the test classpath: PluginClassLoader asks the host first for
// the classes it makes visible, and hidden host classes must not hide that a JAR is incomplete.
val examplePluginJars: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    // These two bundle their libraries: the installable JAR is the shadow one.
    listOf("renderer-pdf", "layout-elk-bridge").forEach {
        examplePluginJars(project(path = ":kuml-plugin-examples:plugin-$it", configuration = "shadowRuntimeElements"))
    }
    listOf(
        "theme-pdv",
        "codegen-typescript",
        "codegen-cpp",
        "codegen-csharp",
        "reverse-typescript",
        "reverse-cpp",
        "reverse-csharp",
    ).forEach { examplePluginJars(project(":kuml-plugin-examples:plugin-$it")) }

    // Host side of the thin plugin JARs
    testImplementation(project(":kuml-plugin-loader")) // brings kuml-plugin-api-* (api)
    testImplementation(project(":kuml-renderer:kuml-themes-core"))
    testImplementation(project(":kuml-renderer:kuml-layout-api"))
    testImplementation(project(":kuml-renderer:kuml-layout-elk"))
    testImplementation(project(":kuml-codegen:kuml-codegen-api"))
    testImplementation(project(":kuml-codegen:kuml-gen-kotlin")) // a built-in generator, as in the CLI
    testImplementation(project(":kuml-codegen:kuml-codegen-reverse-api"))
    testImplementation(project(":kuml-core:kuml-core-model"))
    testImplementation(project(":kuml-metamodel:kuml-metamodel-uml"))
    testImplementation(project(":kuml-io:kuml-io-svg")) // real use of the plugin theme
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    // Like the CLI, the host has PDFBox; plugins must not see it.
    testRuntimeOnly(libs.pdfbox)
}

// Configuration-cache safe (gradle.properties enables it).
abstract class ExamplePluginJarsArgument : CommandLineArgumentProvider {
    @get:Classpath
    abstract val jars: ConfigurableFileCollection

    @get:Input
    abstract val runtimeVersion: Property<String>

    override fun asArguments(): Iterable<String> =
        listOf(
            "-Dkuml.test.examplePluginJars=" + jars.files.joinToString(File.pathSeparator) { it.absolutePath },
            "-Dkuml.test.runtimeVersion=" + runtimeVersion.get(),
        )
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgumentProviders.add(
        objects.newInstance<ExamplePluginJarsArgument>().also {
            it.jars.from(examplePluginJars)
            it.runtimeVersion.set(project.version.toString())
        },
    )
}
