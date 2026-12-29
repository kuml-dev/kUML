package dev.kuml.plugin.examples.tsreverse

import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput

public class TypeScriptReverseEngine : KumlPluginReverseEngine {
    override val id: String = "typescript"
    override val description: String = "Handwritten recursive-descent TypeScript → UML reverse engine (V3.1.9)."

    override val includeGlobs: List<String> = listOf("*.ts")
    override val excludeGlobs: List<String> = listOf("*.d.ts")

    private val typeMapper = TsTypeMapper()
    private val modelBuilder = TsModelBuilder(typeMapper)

    override fun analyze(input: ReverseInput): ReverseOutput {
        val fileAsts = mutableListOf<TsFileAst>()
        val allDiagnostics = mutableListOf<ReverseDiagnostic>()

        for (file in input.files) {
            try {
                fileAsts += parseTypeScriptSource(file.content)
            } catch (e: StackOverflowError) {
                // A crafted file with pathologically deep nesting must not abort the whole run.
                allDiagnostics +=
                    ReverseDiagnostic(
                        severity = ReverseDiagnostic.Severity.ERROR,
                        code = "REV-TS-001",
                        message = "StackOverflowError while parsing '${file.path}', file skipped.",
                        file = file.path,
                    )
            }
        }

        val elements = modelBuilder.buildElements(fileAsts = fileAsts)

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

    internal fun parseTypeScriptSource(source: String): TsFileAst {
        val tokens = TsLexer(source).tokenize()
        return TsParser(tokens).parse()
    }

    internal fun mapTsType(tsType: String): String = typeMapper.map(tsType)
}
