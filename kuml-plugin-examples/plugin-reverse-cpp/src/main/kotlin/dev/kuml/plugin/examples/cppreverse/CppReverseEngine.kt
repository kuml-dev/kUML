package dev.kuml.plugin.examples.cppreverse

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
 * Handwritten recursive-descent C++ header → UML reverse engine (V3.1.39).
 *
 * Supported file extensions: `.hpp`, `.h`, `.hxx`, `.hh`, `.h++`, `.cpp`, `.cc`, `.cxx`.
 *
 * Limitations:
 * - Template meta-programming is detected but only parsed structurally (REV-CPP-001 warning).
 * - Preprocessor macros and directives are stripped before parsing.
 * - Eclipse CDT Core is NOT used (OSGi/P2 bundle — not consumable from Maven Central).
 *
 * Reads no files: the host collects and reads them and applies the size limits.
 * Max namespace nesting depth: 256 levels (REV-CPP-002 warning if exceeded).
 */
public class CppReverseEngine : KumlPluginReverseEngine {
    override val id: String = "cpp"
    override val description: String =
        "Handwritten recursive-descent C++ header → UML reverse engine (V3.1.39)."

    override val includeGlobs: List<String> =
        listOf("*.hpp", "*.h", "*.hxx", "*.hh", "*.h++", "*.cpp", "*.cc", "*.cxx")

    private val typeMapper = CppTypeMapper()
    private val umlMapper = CppUmlMapper(typeMapper)

    override fun analyze(input: ReverseInput): ReverseOutput {
        val fileAsts = mutableListOf<CppFileAst>()
        val allDiagnostics = mutableListOf<ReverseDiagnostic>()

        for (file in input.files) {
            try {
                val ast = parseCppSource(file.content)
                fileAsts += ast
                allDiagnostics += ast.diagnostics
            } catch (e: StackOverflowError) {
                // A crafted file with pathologically deep nesting must not abort the whole run.
                allDiagnostics +=
                    ReverseDiagnostic(
                        severity = ReverseDiagnostic.Severity.ERROR,
                        code = "REV-CPP-005",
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

    /** Parse a C++ source string into a [CppFileAst]. Exposed for testing. */
    internal fun parseCppSource(source: String): CppFileAst {
        val tokens = CppLexer(source).tokenize()
        return CppReverseParser(tokens).parse()
    }

    /** Map a C++ type string to a UML-friendly type name. Exposed for testing. */
    internal fun mapCppType(t: String): String = typeMapper.map(t)
}
