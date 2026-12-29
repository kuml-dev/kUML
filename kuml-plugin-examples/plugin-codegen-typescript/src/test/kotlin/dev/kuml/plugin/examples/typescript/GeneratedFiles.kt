package dev.kuml.plugin.examples.typescript

import dev.kuml.plugin.api.codegen.GeneratedFile

/** Content of the single file with the given path. */
internal fun List<GeneratedFile>.contentOf(path: String): String = single { it.path == path }.content
