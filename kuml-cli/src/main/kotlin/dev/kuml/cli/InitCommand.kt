package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import dev.kuml.mcp.examples.StarterExample
import dev.kuml.mcp.examples.StarterExamples
import java.io.File
import java.io.IOException

/**
 * `kuml init` — writes a starter `*.kuml.kts` script, taken from the curated examples.
 *
 * ```
 * kuml init                               # ./diagram.kuml.kts, UML class diagram
 * kuml init docs/ --type sequence         # docs/diagram.kuml.kts
 * kuml init order.kuml.kts --force
 * kuml init --list-types
 * ```
 */
internal class InitCommand(
    private val workingDir: File = File("").absoluteFile,
) : CliktCommand(name = "init") {
    private val target by argument(
        name = "target",
        help = "Directory or *.kuml.kts file to create (default: ./${InitTargetWriter.DEFAULT_FILE_NAME})",
    ).optional()
    private val type by option(
        "--type",
        help = "Diagram type, e.g. 'sequence' or 'c4/component' (default: ${StarterExamples.DEFAULT_ID}); see --list-types",
    )
    private val force by option("--force", help = "Overwrite an existing file").flag(default = false)
    private val listTypes by option("--list-types", help = "List the available types and exit").flag(default = false)

    override fun help(context: Context): String = "Create a starter *.kuml.kts script."

    override fun run() {
        if (listTypes) {
            if (target != null || type != null || force) {
                throw UsageError("--list-types cannot be combined with a target, --type or --force.")
            }
            printTypes(StarterExamples.all())
            return
        }
        val starter = resolveStarterType(raw = type, all = StarterExamples.all())
        val destination =
            try {
                val resolved = InitTargetWriter.resolve(raw = target, workingDir = workingDir)
                InitTargetWriter.write(
                    target = resolved,
                    content = StarterExamples.script(starter.id).toByteArray(Charsets.UTF_8),
                    force = force,
                )
                resolved
            } catch (e: IOException) {
                echo(e.message, err = true)
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        echo("Created ${destination.display} (${starter.id})")
        echo("Next: kuml render ${shellQuote(path = destination.display)}")
    }

    private fun printTypes(all: List<StarterExample>) {
        val width = all.maxOf { it.id.length }
        for (starter in all) {
            val marker = if (starter.id == StarterExamples.DEFAULT_ID) " (default)" else ""
            echo("${starter.id.padEnd(width)}  ${starter.description}$marker")
        }
    }
}

/**
 * Resolves the `--type` value: an exact id (`uml/component`) or a diagram type that only one
 * language has (`sequence`). Without a value the default template is used.
 *
 * @throws UsageError if the value is unknown or ambiguous.
 */
internal fun resolveStarterType(
    raw: String?,
    all: List<StarterExample>,
): StarterExample {
    val wanted = raw?.trim()?.lowercase() ?: StarterExamples.DEFAULT_ID
    all.firstOrNull { it.id == wanted }?.let { return it }
    val matches = all.filter { it.diagramType == wanted }
    val shown = InitTargetWriter.printable(wanted)
    return when (matches.size) {
        1 -> matches.single()
        0 -> throw UsageError("Unknown type '$shown'. Run 'kuml init --list-types' to see the available types.")
        else -> throw UsageError("Type '$shown' is ambiguous. Use one of: ${matches.joinToString { it.id }}.")
    }
}

/** [path] ready to paste into a shell: quoted only if needed, and never read as an option. */
internal fun shellQuote(
    path: String,
    windows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows"),
): String {
    val argument = if (path.startsWith("-")) "./$path" else path
    val safe = if (windows) "_-./+,@\\:" else "_-./+,@"
    return when {
        argument.isNotEmpty() && argument.all { it.isLetterOrDigit() || it in safe } -> argument
        windows -> "\"$argument\""
        else -> "'" + argument.replace("'", "'\\''") + "'"
    }
}
