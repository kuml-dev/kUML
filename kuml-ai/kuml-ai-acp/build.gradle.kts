plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlin.logging)
    // kotlin-logging 8.x delegates to SLF4J on the JVM; the facade is not transitive (see kuml-layout-bridge).
    // No backend here: this is a library, the runnable modules own the single logback.xml.
    implementation(libs.slf4j.api)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
}

// The subprocess fake agent (FakeAgentMain) needs the full test runtime classpath. Gradle's test worker
// does not reliably expose it through java.class.path, so it is handed over explicitly.
class AcpFakeClasspathArgs(
    @get:Classpath val classpath: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-Dacp.fake.classpath=${classpath.asPath}")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgumentProviders.add(AcpFakeClasspathArgs(sourceSets["test"].runtimeClasspath))
}
