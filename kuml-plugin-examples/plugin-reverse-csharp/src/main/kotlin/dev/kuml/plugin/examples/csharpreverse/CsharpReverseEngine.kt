package dev.kuml.plugin.examples.csharpreverse

import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput

/**
 * Handwritten recursive-descent C# → UML reverse engine (V3.1.40).
 *
 * Supported file extension: `.cs`.
 *
 * Note: ANTLR4 was evaluated for this implementation but rejected — no reliable
 * ANTLR4 C# grammar artifact is available on Maven Central. The handwritten
 * structural parser (Option B from the spec) is used instead, following the
 * pattern established for C++ in V3.1.39.
 *
 * Limitations:
 * - Method bodies, LINQ, lambdas, and complex expressions are out of scope.
 * - Generic constraints (`where T : class`) are skipped structurally.
 * - Preprocessor directives (#if, #region, #pragma) are stripped before parsing.
 *
 * Reads no files: the host collects and reads them and applies the size limits.
 * Max namespace nesting depth: 256 levels (REV-CS-002 warning if exceeded).
 */
public class CsharpReverseEngine : KumlPluginReverseEngine {
    override val id: String = "csharp"
    override val description: String =
        "Handwritten recursive-descent C# → UML reverse engine (V3.1.40)."

    override val includeGlobs: List<String> = listOf("*.cs")

    private val typeMapper = CsharpTypeMapper()
    private val umlMapper = CsharpUmlMapper(typeMapper)

    override fun analyze(input: ReverseInput): ReverseOutput {
        val fileAsts = mutableListOf<CsharpFileAst>()
        val allDiagnostics = mutableListOf<ReverseDiagnostic>()

        for (file in input.files) {
            try {
                val ast = parseCsharpSource(file.content)
                fileAsts += ast
                allDiagnostics += ast.diagnostics
            } catch (e: StackOverflowError) {
                // A crafted file with pathologically deep nesting must not abort the whole run.
                allDiagnostics +=
                    ReverseDiagnostic(
                        severity = ReverseDiagnostic.Severity.ERROR,
                        code = "REV-CS-005",
                        message = "StackOverflowError while parsing '${file.path}', file skipped.",
                        file = file.path,
                    )
            }
        }

        val (elements, mapperDiagnostics) = umlMapper.buildElements(fileAsts = fileAsts)
        allDiagnostics += mapperDiagnostics

        val diagram =
            KumlDiagram(
                id = input.modelName,
                name = input.modelName,
                type = DiagramType.CLASS,
                elements = elements,
            )
        val model =
            KumlModel(
                root = diagram,
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = input.modelName,
            )
        return ReverseOutput(model = model, diagnostics = allDiagnostics)
    }

    /** Parse a C# source string into a [CsharpFileAst]. Exposed for testing. */
    internal fun parseCsharpSource(source: String): CsharpFileAst {
        val tokens = CsharpLexer(source).tokenize()
        return CsharpReverseParser(tokens).parse()
    }

    /** Map a C# type string to a UML-friendly type name. Exposed for testing. */
    internal fun mapCsharpType(t: String): String = typeMapper.map(t)
}
