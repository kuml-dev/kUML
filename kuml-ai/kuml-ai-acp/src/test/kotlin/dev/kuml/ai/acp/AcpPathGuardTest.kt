package dev.kuml.ai.acp

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path

private fun symlinkOrSkip(
    link: Path,
    target: Path,
): Boolean =
    try {
        Files.createSymbolicLink(link, target)
        true
    } catch (_: Exception) {
        false // e.g. Windows without the privilege: the symlink cases are then untested there.
    }

private fun AcpPathGuard.rejection(action: () -> Any): AcpPathRejected = shouldThrow<AcpPathRejected> { action() }

class AcpPathGuardTest :
    FunSpec({
        val root = tempWorkspace()
        val outside = Files.createTempDirectory("acp-outside-").toRealPath()
        val guard = AcpPathGuard(root)
        Files.createDirectories(root.resolve("sub"))
        Files.writeString(root.resolve("a.txt"), "hi")
        Files.writeString(outside.resolve("secret.txt"), "secret")

        test("valid read and write targets") {
            guard.resolveForRead(root.resolve("a.txt").toString()) shouldBe root.resolve("a.txt")
            guard.resolveForWrite(root.resolve("sub/new.txt").toString()) shouldBe root.resolve("sub/new.txt")
            guard.resolveForWrite(root.resolve("a.txt").toString()) shouldBe root.resolve("a.txt")
        }

        test("dot-dot segment is rejected on the raw path") {
            guard.rejection { guard.resolveForRead("$root/sub/../a.txt") }.reason shouldBe AcpPathRejected.Reason.DOT_DOT_SEGMENT
        }

        test("relative path, empty and NUL are rejected") {
            guard.rejection { guard.resolveForRead("a.txt") }.reason shouldBe AcpPathRejected.Reason.NOT_ABSOLUTE
            guard.rejection { guard.resolveForRead("") }.reason shouldBe AcpPathRejected.Reason.EMPTY
            guard.rejection { guard.resolveForRead("$root/a.txt\u0000.png") }.reason shouldBe AcpPathRejected.Reason.NUL_BYTE
        }

        test("absolute path outside the root") {
            guard.rejection { guard.resolveForRead("/etc/passwd") }.reason shouldBe AcpPathRejected.Reason.OUTSIDE_ROOT
            guard.rejection { guard.resolveForWrite(outside.resolve("x.txt").toString()) }.reason shouldBe
                AcpPathRejected.Reason.OUTSIDE_ROOT
        }

        test("prefix trap: sibling directory sharing the root name as prefix") {
            val evil = Path.of(root.toString() + "-evil")
            Files.createDirectories(evil)
            Files.writeString(evil.resolve("f.txt"), "x")
            guard.rejection { guard.resolveForRead(evil.resolve("f.txt").toString()) }.reason shouldBe AcpPathRejected.Reason.OUTSIDE_ROOT
        }

        test("symlink to a file outside is rejected") {
            val link = root.resolve("link-file")
            if (symlinkOrSkip(link = link, target = outside.resolve("secret.txt"))) {
                guard.rejection { guard.resolveForRead(link.toString()) }.reason shouldBe AcpPathRejected.Reason.SYMLINK_ESCAPE
                guard.rejection { guard.resolveForWrite(link.toString()) }.reason shouldBe AcpPathRejected.Reason.SYMLINK_ESCAPE
            }
        }

        test("symlinked directory leading outside is rejected, also for new files") {
            val link = root.resolve("link-dir")
            if (symlinkOrSkip(link = link, target = outside)) {
                guard.rejection { guard.resolveForRead("$link/secret.txt") }.reason shouldBe AcpPathRejected.Reason.SYMLINK_ESCAPE
                guard.rejection { guard.resolveForWrite("$link/new.txt") }.reason shouldBe AcpPathRejected.Reason.SYMLINK_ESCAPE
            }
        }

        test("directory is not a regular file; missing parent is rejected") {
            guard.rejection { guard.resolveForRead(root.resolve("sub").toString()) }.reason shouldBe AcpPathRejected.Reason.NOT_REGULAR_FILE
            guard.rejection { guard.resolveForWrite(root.resolve("nope/deeper/x.txt").toString()) }.reason shouldBe
                AcpPathRejected.Reason.NOT_REGULAR_FILE
        }

        test("messages never contain the root or the requested path") {
            val e = guard.rejection { guard.resolveForRead("/etc/passwd") }
            (e.message ?: "") shouldNotContain root.toString()
            (e.message ?: "") shouldNotContain "passwd"
        }
    })
