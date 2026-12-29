package dev.kuml.plugin.api.reverse

import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.core.model.KumlModel

/**
 * Result of [KumlPluginReverseEngine.analyze].
 *
 * Stability: experimental (ADR-0018).
 *
 * @property model the analysed model, `null` if the analysis failed. It should contain only kUML element types
 *   (UML); other element types cannot be serialised.
 * @property diagnostics messages of the engine. [ReverseDiagnostic.file] should hold a [SourceFile.path].
 */
public class ReverseOutput(
    public val model: KumlModel?,
    public val diagnostics: List<ReverseDiagnostic> = emptyList(),
)
