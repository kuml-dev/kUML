package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiModel
import kotlin.script.experimental.api.EvaluationResult
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.valueOrNull
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.dependenciesFromCurrentContext
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost

/**
 * A minimal test-side evaluator: compiles and runs printed text as a Kotlin script with only the two
 * default imports the real script host will provide (`dev.kuml.ui.*`, `dev.kuml.ui.dsl.*`). It is not
 * the script host (wave 1d-2) and is deliberately kept out of the main source set.
 */
internal object ScriptEvaluator {
    private val compilation =
        ScriptCompilationConfiguration {
            defaultImports("dev.kuml.ui.*", "dev.kuml.ui.dsl.*")
            jvm { dependenciesFromCurrentContext(wholeClasspath = true) }
        }

    private val evaluation =
        ScriptEvaluationConfiguration {
            jvm { baseClassLoader(UiModel::class.java.classLoader) }
        }

    private val host = BasicJvmScriptingHost()

    /** Evaluates [source] and returns the [UiModel] its last expression produced; fails with the diagnostics otherwise. */
    fun evaluate(source: String): UiModel {
        val result = host.eval(source.toScriptSource(name = "printed.kts"), compilation, evaluation)
        val value: EvaluationResult? = result.valueOrNull()
        val returned = value?.returnValue
        if (returned is ResultValue.Value && returned.value is UiModel) return returned.value as UiModel
        val problems =
            result.reports
                .filter { it.severity >= ScriptDiagnostic.Severity.WARNING }
                .joinToString(separator = "\n") { "${it.severity}: ${it.message} ${it.location?.start ?: ""}" }
        throw AssertionError("The printed script did not evaluate to a UiModel ($returned):\n$problems\n--- script ---\n$source")
    }
}
