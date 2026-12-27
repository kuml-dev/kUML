plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    explicitApi()

    jvm()
    js {
        browser()
        nodejs {
            testTask {
                // Mocha's default of 2 s is too short for the 100k-diagnostics hostile tests under load.
                // The browser targets get the same value from karma.config.d/mocha-timeout.js.
                useMocha { timeout = "60s" }
            }
        }
    }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":kuml-core:kuml-core-model"))
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotest.assertions.core)
        }
        jvmTest.dependencies {
            implementation(libs.kotest.runner.junit5)
            // Only for UiDslPrinterEvalRoundTripTest: it evaluates the printed text as a real Kotlin
            // script, the one proof that the text compiles and rebuilds the model. Test scope only; the
            // metamodel itself stays free of any script engine.
            implementation(libs.kotlin.scripting.common)
            implementation(libs.kotlin.scripting.jvm)
            implementation(libs.kotlin.scripting.jvm.host)
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Script compilation in the evaluation round-trip test is memory-intensive.
    maxHeapSize = "1g"
}
