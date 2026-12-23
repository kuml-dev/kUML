package dev.kuml.gradle

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.gradle.internal.GradlePipeline
import dev.kuml.gradle.internal.MergedModelLoader
import dev.kuml.gradle.internal.ScriptDiscovery
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

/**
 * Generiert Code aus den UML-Klassendiagrammen in [sourceDir] über den per
 * [generator] gewählten `KumlCodeGenerator` (Auflösung via [CodeGenRegistry],
 * ServiceLoader-discoverable). C4-Skripte werden übersprungen.
 *
 * Output landet in `[outputDir]`. Der konkrete Layout-Stil (z.B. Paket-
 * Verzeichnisse für Java) hängt vom Generator ab.
 */
@CacheableTask
public abstract class KumlGenerateTask
    @Inject
    constructor() : DefaultTask() {
        @get:InputDirectory
        @get:PathSensitive(PathSensitivity.RELATIVE)
        public abstract val sourceDir: DirectoryProperty

        @get:OutputDirectory
        public abstract val outputDir: DirectoryProperty

        @get:Input
        public abstract val generator: Property<String>

        @get:Optional
        @get:Input
        public abstract val packageName: Property<String>

        @get:Input
        public abstract val options: MapProperty<String, String>

        /** When `true`, all scripts are merged into one model and the generator runs once on it. */
        @get:Input
        public abstract val mergeScripts: Property<Boolean>

        /** Name of the merged model (only used with [mergeScripts]). */
        @get:Input
        public abstract val modelName: Property<String>

        init {
            group = "kuml"
            description = "Generiere Code aus *.kuml.kts-Skripten (Kotlin/Java/SQL)."
            mergeScripts.convention(false)
            modelName.convention("merged")
        }

        @TaskAction
        public fun generate() {
            val src = sourceDir.get().asFile
            val out = outputDir.get().asFile
            val name = generator.get()
            if (CodeGenRegistry.names().isEmpty()) CodeGenRegistry.loadFromClasspath()
            val gen =
                CodeGenRegistry.get(name)
                    ?: throw GradleException(
                        "Unknown codegen plugin '$name'. Registered: ${CodeGenRegistry.names()}",
                    )
            if (!src.exists()) {
                logger.warn("kumlGenerate: sourceDir '{}' does not exist; nothing to generate.", src.path)
                return
            }
            out.mkdirs()

            val opts =
                buildMap<String, String> {
                    packageName.orNull?.takeIf { it.isNotBlank() }?.let { put("package", it) }
                    options.get().forEach { (k, v) -> put(k, v) }
                }

            val scripts =
                src
                    .walkTopDown()
                    .filter { it.isFile && it.name.endsWith(".kuml.kts") }
                    .sortedBy { it.relativeTo(src).invariantSeparatorsPath }
                    .toList()
            if (scripts.isEmpty()) {
                logger.warn("kumlGenerate: no *.kuml.kts under '{}'.", src.path)
                return
            }

            if (mergeScripts.get()) {
                val merged =
                    MergedModelLoader.load(
                        scripts = ScriptDiscovery.discover(sourceDir = src),
                        skipNonUml = true,
                        mergedName = modelName.get(),
                        onSkip = {
                            logger.warn(
                                "kumlGenerate: mergeScripts only generates from UML class scripts; " +
                                    "skipping non-UML-class script '{}' (ERM scripts are not generated in merge mode)",
                                it,
                            )
                        },
                    )
                if (merged == null) {
                    logger.warn("kumlGenerate: no UML class scripts to generate from.")
                    return
                }
                val written = gen.generate(diagram = merged.diagram, outputDir = out, options = opts)
                logger.lifecycle(
                    "kumlGenerate: merged ${merged.scriptCount} script(s) -> ${written.size} file(s) in ${out.path} using '$name'",
                )
                return
            }

            var totalFiles = 0
            for (script in scripts) {
                val extracted =
                    try {
                        GradlePipeline.evaluate(script)
                    } catch (ex: Exception) {
                        throw GradleException("kumlGenerate: ${ex.message}", ex)
                    }
                if (extracted is ExtractedDiagram.C4) {
                    logger.lifecycle("kumlGenerate: skipping C4 script '${script.name}'")
                    continue
                }
                if (extracted is ExtractedDiagram.Sysml2) {
                    // V2.0.4+ — code generation is UML-scoped today. SysML 2
                    // has its own future codegen surface. Skip silently.
                    logger.lifecycle("kumlGenerate: skipping SysML 2 script '${script.name}'")
                    continue
                }
                if (extracted is ExtractedDiagram.Ui) {
                    // ADR-0019: code generation does not apply to UI wireframe models; say so instead of
                    // failing on the cast below or skipping unnoticed.
                    logger.warn(
                        "kumlGenerate: skipping UI wireframe script '${script.name}' — ${ExtractedDiagram.Ui.notSupportedMessage(
                            "kumlGenerate",
                        )}",
                    )
                    continue
                }
                val diagram = (extracted as ExtractedDiagram.Uml).diagram
                val written = gen.generate(diagram = diagram, outputDir = out, options = opts)
                totalFiles += written.size
                logger.lifecycle("kumlGenerate: ${script.name} -> ${written.size} file(s)")
            }
            logger.lifecycle("kumlGenerate: wrote $totalFiles file(s) to ${out.path} using '$name'")
        }
    }
