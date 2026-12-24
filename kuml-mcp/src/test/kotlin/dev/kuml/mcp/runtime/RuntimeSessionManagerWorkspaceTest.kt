package dev.kuml.mcp.runtime

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path

class RuntimeSessionManagerWorkspaceTest :
    FunSpec({
        val root: Path = Files.createTempDirectory("kuml-ws-root").toRealPath()
        val outside: Path = Files.createTempDirectory("kuml-ws-outside").toRealPath()
        val manager = RuntimeSessionManager(workspaceRoot = root)
        val msg = "outside the workspace root"

        fun rejected(source: String): SessionResult.Error {
            val r = manager.start(source = source, kind = "stm", elementName = null)
            return r as SessionResult.Error
        }

        test("file outside the root is rejected with a uniform message") {
            val f = Files.writeString(outside.resolve("x.kuml.kts"), "SECRET-CONTENT")
            rejected(f.toString()).message shouldContain msg
            rejected(f.toString()).message shouldNotContain "SECRET-CONTENT"
            rejected(outside.resolve("missing.kuml.kts").toString()).message shouldContain msg
        }

        test("relative traversal is rejected") {
            rejected("../outside.kuml.kts").message shouldContain msg
        }

        test("absolute system path is rejected and leaks nothing") {
            val m = rejected("/etc/passwd").message
            m shouldContain msg
            m shouldNotContain "root:"
        }

        test("symlink inside the root pointing outside is rejected") {
            val target = Files.writeString(outside.resolve("t.kuml.kts"), "SECRET-CONTENT")
            val link = root.resolve("link.kuml.kts")
            val created = runCatching { Files.createSymbolicLink(link, target) }.isSuccess
            if (created) rejected(link.toString()).message shouldContain msg
        }

        test("wrong extension inside the root is rejected") {
            val f = Files.writeString(root.resolve("a.txt.kts"), "x")
            rejected(f.toString()).message shouldContain msg
        }

        test("oversized file inside the root is rejected") {
            val f = root.resolve("big.kuml.kts")
            Files.writeString(f, "a".repeat(dev.kuml.core.script.KumlScriptGuard.MAX_SCRIPT_LENGTH + 1))
            rejected(f.toString()).message shouldContain msg
        }

        test("inline script is not treated as a path") {
            val r = manager.start(source = "val x = 1", kind = "stm", elementName = null)
            (r is SessionResult.Error && r.message.contains(msg)) shouldBe false
        }
    })
