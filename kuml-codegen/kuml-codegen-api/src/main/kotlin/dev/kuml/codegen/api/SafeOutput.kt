package dev.kuml.codegen.api

import java.io.File
import java.nio.file.Files

/**
 * Thrown when a model-derived name would escape the output directory or is not a valid identifier.
 */
public class UnsafeGeneratedNameException(
    message: String,
) : IllegalArgumentException(message)

/**
 * Guards for generators that derive file names from model content (class names, package names).
 * A model is untrusted input: `../../x` as a class name must never become a path.
 */
public object SafeOutput {
    private const val MAX_NAME_LENGTH = 255

    /** Requires [name] to be a non-empty, Java/Kotlin-style identifier (no separators, dots, spaces). */
    public fun requireIdentifier(
        name: String,
        what: String,
    ): String {
        if (name.isEmpty() ||
            name.length > MAX_NAME_LENGTH ||
            !name.first().isJavaIdentifierStart() ||
            !name.all { it.isJavaIdentifierPart() }
        ) {
            throw UnsafeGeneratedNameException("Unsafe or invalid identifier for $what: '${name.take(64)}'")
        }
        return name
    }

    /** Requires [pkg] to be a dotted sequence of valid identifiers. */
    public fun requirePackageName(pkg: String): String {
        if (pkg.isEmpty() || pkg.split('.').any { it.isEmpty() }) {
            throw UnsafeGeneratedNameException("Invalid package name: '${pkg.take(64)}'")
        }
        pkg.split('.').forEach { requireIdentifier(name = it, what = "package segment") }
        return pkg
    }

    /**
     * Resolves [relative] below [root] and requires the canonical result to stay strictly inside the
     * canonical root (this also catches symlinks pointing out of the root). A symbolic link below the root whose
     * target does not exist is rejected: canonicalisation does not follow it, but writing through it would.
     */
    public fun resolveInside(
        root: File,
        relative: String,
    ): File {
        val rootCanonical = root.canonicalFile
        val target = File(rootCanonical, relative).canonicalFile
        if (!target.toPath().startsWith(rootCanonical.toPath()) || target == rootCanonical) {
            throw UnsafeGeneratedNameException("Generated path escapes the output directory: '${relative.take(64)}'")
        }
        rejectDanglingLinks(rootCanonical = rootCanonical, relative = relative)
        return File(root, relative)
    }

    private fun rejectDanglingLinks(
        rootCanonical: File,
        relative: String,
    ) {
        val rootPath = rootCanonical.toPath()
        var current = rootPath
        for (segment in File(rootCanonical, relative).toPath().drop(rootPath.nameCount)) {
            current = current.resolve(segment)
            if (Files.isSymbolicLink(current) && !Files.exists(current)) {
                throw UnsafeGeneratedNameException("Generated path goes through a dangling link: '${relative.take(64)}'")
            }
        }
    }
}
