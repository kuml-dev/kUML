package dev.kuml.core.script

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File

class KumlScriptGuardBypassTest :
    FunSpec({
        listOf(
            "`exec`(\"x\")",
            "Runtime.`getRuntime`()",
            "val f = Runtime::getRuntime",
            "val f = Class::forName",
            "val f = Runtime::exec",
            "`java`.`io`.File(\"x\")",
            "System::getenv",
        ).forEach { snippet ->
            test("rejects bypass spelling: $snippet") {
                shouldThrow<ScriptSecurityException> { KumlScriptGuard.validate(snippet) }
            }
        }

        test("legitimate qualified names and backticks are accepted") {
            KumlScriptGuard.validate("""val a = "Battery::dcOut" // a `note` with backticks""")
        }

        test("corpus of bundled examples passes the guard (no false positives)") {
            val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
            val scripts =
                listOf("kuml-examples/src/main", "kuml-tests")
                    .map { File(root, it) }
                    .filter { it.exists() }
                    .flatMap { dir ->
                        dir
                            .walkTopDown()
                            .onEnter { it.name != "build" && it.name != "bin" && it.name != "node_modules" }
                            .filter { it.isFile && it.name.endsWith(".kuml.kts") }
                            .toList()
                    }
            val failures = mutableListOf<String>()
            scripts.forEach { f ->
                runCatching { KumlScriptGuard.validate(f.readText()) }.onFailure { failures += "${f.path}: ${it.message}" }
            }
            val fence = Regex("```kuml\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
            File(root, "kuml-tests/kuml-vault-examples-tests/src/test/resources/vault-examples")
                .takeIf { it.exists() }
                ?.walkTopDown()
                ?.filter { it.isFile && it.extension == "md" }
                ?.forEach { f ->
                    fence.findAll(f.readText()).forEach { m ->
                        runCatching { KumlScriptGuard.validate(m.groupValues[1]) }.onFailure { failures += "${f.path}: ${it.message}" }
                    }
                }
            failures shouldBe emptyList()
        }
    })
