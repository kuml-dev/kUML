package dev.kuml.plugin.loader.codegen

import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.codegen.api.KumlCodeGenerator
import dev.kuml.core.model.KumlDiagram
import dev.kuml.plugin.api.codegen.GeneratedFile
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.loader.loader.PluginFaults
import dev.kuml.plugin.loader.loader.withPluginContext
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.File

/**
 * Presents a plugin generator as a host [KumlCodeGenerator]. The plugin never sees the output directory.
 */
internal class PluginGeneratorAdapter(
    private val delegate: KumlPluginGenerator,
    private val writer: GeneratedFileWriter = GeneratedFileWriter(),
) : KumlCodeGenerator {
    override val id: String = delegate.id
    override val displayName: String = delegate.displayName

    override fun generate(
        diagram: KumlDiagram,
        outputDir: File,
        options: Map<String, String>,
    ): List<File> {
        val files: List<GeneratedFile> =
            try {
                // Iterating the returned list is plugin code too.
                withPluginContext(loader = delegate.javaClass.classLoader) {
                    writer.snapshot(delegate.generate(diagram = diagram, options = options.toMap()))
                }
            } catch (t: Throwable) {
                val root = PluginFaults.nonFatal(t)
                if (root is CodeGenerationException) {
                    // The class is final, so reading the message runs no plugin code. The original is not kept as
                    // cause: a stack trace would print its unsanitised message.
                    val message = root.message ?: "code generation failed"
                    throw CodeGenerationException(message = PluginDisplayText.sanitize(raw = message))
                }
                val detail = PluginFaults.describe(t = root, loader = delegate.javaClass.classLoader)
                throw CodeGenerationException(
                    message = "Generator '${PluginDisplayText.sanitize(raw = id)}' failed ($detail)",
                    cause = root,
                )
            }
        return writer.write(files = files, outputDir = outputDir)
    }
}
