plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// ADR-0019 1b-1 — deterministic UI layout: expansion of a UiModel into a layout tree and a
// two-pass integer layout. Pure Kotlin (no java.*, no AWT, no SVG, no LayoutEngine provider), so the
// result is identical on JVM, JS and Wasm. The SVG renderer (1b-2) and the validator (1d-1,
// UI-A11Y-016) consume the result.
kotlin {
    jvmToolchain(21)
    explicitApi()

    jvm()
    js {
        browser()
        nodejs()
    }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":kuml-metamodel:kuml-metamodel-ui"))
            implementation(project(":kuml-renderer:kuml-layout-api"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotest.assertions.core)
        }
        jvmTest.dependencies {
            implementation(libs.kotest.runner.junit5)
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
