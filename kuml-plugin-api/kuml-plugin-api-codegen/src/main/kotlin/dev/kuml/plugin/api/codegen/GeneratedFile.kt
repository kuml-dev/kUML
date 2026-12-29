package dev.kuml.plugin.api.codegen

/**
 * One generated text file; [content] is written as UTF-8.
 *
 * [path] is relative to the output directory and always uses `/` as separator. The constructor does not validate
 * it: the host checks all files before writing anything and rejects the whole result if one of them breaks a rule:
 *
 * - not empty, at most 1024 characters, no leading `/`
 * - none of the characters `\ : * ? " < > |` and no control characters
 * - every segment is non-empty, not `.` or `..`, at most 255 characters and 255 UTF-8 bytes, does not end with a
 *   dot or a space and is not a reserved Windows device name (e.g. `CON`, `NUL.txt`)
 * - no two files have the same path (compared case-insensitively), and no path is both a file and a directory
 *
 * The host also limits the number of files (10,000), the size of one file (16 MiB) and of all files (256 MiB).
 *
 * Stability: experimental (ADR-0018).
 */
public class GeneratedFile(
    public val path: String,
    public val content: String,
)
