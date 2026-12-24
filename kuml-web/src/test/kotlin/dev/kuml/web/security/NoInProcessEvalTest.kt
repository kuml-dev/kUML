package dev.kuml.web.security

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File

class NoInProcessEvalTest :
    FunSpec({
        test("kuml-web production code never calls KumlScriptHost") {
            val root = File("src/main/kotlin")
            val hits =
                root
                    .walkTopDown()
                    .filter { it.isFile && it.extension == "kt" }
                    .filter { f ->
                        f.readLines().any { l ->
                            val t = l.trim()
                            !t.startsWith("*") && !t.startsWith("//") && "KumlScriptHost" in l
                        }
                    }.map { it.path }
                    .toList()
            hits shouldBe emptyList()
        }
    })
