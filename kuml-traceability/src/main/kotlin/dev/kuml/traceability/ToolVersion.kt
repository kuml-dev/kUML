package dev.kuml.traceability

import java.util.Properties

internal val toolVersion: String by lazy {
    TraceabilityMatrixBuilder::class.java
        .getResourceAsStream("/dev/kuml/traceability/version.properties")
        ?.use { stream -> Properties().apply { load(stream) }.getProperty("version") }
        ?: "unknown"
}
