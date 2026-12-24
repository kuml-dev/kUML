package dev.kuml.codegen.kotlin

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.File

/** Compiles generated Kotlin sources in-process; returns the error messages (empty = compiles). */
internal object KotlinCompileSupport {
    private val stdlibJar: String =
        File(
            Unit::class.java.protectionDomain.codeSource.location
                .toURI(),
        ).absolutePath

    fun compileErrors(dir: File): List<String> {
        val sources =
            dir
                .walkTopDown()
                .filter { it.extension == "kt" }
                .map { it.absolutePath }
                .toList()
        val classes = File(dir, "classes").apply { mkdirs() }
        val errors = mutableListOf<String>()
        val collector =
            object : MessageCollector {
                override fun clear() = errors.clear()

                override fun hasErrors(): Boolean = errors.isNotEmpty()

                override fun report(
                    severity: CompilerMessageSeverity,
                    message: String,
                    location: CompilerMessageSourceLocation?,
                ) {
                    if (severity.isError) errors += "${location?.path?.substringAfterLast('/')}:${location?.line}: $message"
                }
            }
        val args =
            K2JVMCompilerArguments().apply {
                freeArgs = sources
                destination = classes.absolutePath
                classpath = stdlibJar
                noStdlib = true
                noReflect = true
                jvmTarget = "21"
            }
        val exit = K2JVMCompiler().exec(collector, org.jetbrains.kotlin.config.Services.EMPTY, args)
        if (exit != ExitCode.OK && errors.isEmpty()) errors += "compilation failed: $exit"
        return errors
    }
}
