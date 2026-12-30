package dev.kuml.cli.plugin

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

/** The range tables are those of `plugins.kuml.dev/scripts/registry-scripts.test.mjs`. */
class RegistryReleaseRulesTest :
    FunSpec({
        test("accepted ranges") {
            listOf(
                ">=0.61.0",
                ">0.60.0",
                ">=0.61.0, <1.0.0",
                "<1.0.0, >=0.61.0",
                "=0.61.0",
                ">= 0.61.0",
                ">=00.61.0",
                "[0.61.0,1.0.0)",
                "(0.60.0,1.0.0)",
                "[0.61.0,0.61.0]",
                ">=0.61.0, <1.0.0-rc.1",
            ).forEach { withClue(it) { RegistryReleaseRules.rangeProblem(it).shouldBeNull() } }
        }

        test("ranges that include 0.60.0") {
            listOf(
                ">=0.12.0",
                ">=0.60.0",
                ">0.59.9",
                "<1.0.0",
                "<=0.60.0-rc.1",
                ">=0.60.0-rc.1",
                "[0.60.0,1.0.0)",
                ">=1-rc.1",
                ">=0.61-rc.1",
                ">=1+b",
                ">=0.61.0-rc.1",
                ">=0.61",
                ">=1",
                "[0.61-rc.1,1.0.0]",
            ).forEach { withClue(it) { RegistryReleaseRules.rangeProblem(it) shouldBe RangeProblem.INCLUDES_0_60_0 } }
        }

        test("invalid ranges") {
            listOf(
                "",
                ">=0.61.0,",
                ">=0.61.0,,<1.0.0",
                "^0.61",
                "0.61.0",
                ">=",
                ">=9999999999.0.0",
                "[1.0.0,0.61.0]",
                "[1.0.0,1.0.0)",
                "[1.0.0,1.0.0-rc.1]",
                "[0.61.0,)",
                "[0.61.0]",
                ">=0.61.0-01",
                ">=0.61.0\n",
                ">=0.61.0 ü",
                ">=0.61.0" + " ".repeat(256),
            ).forEach { withClue(it.take(40)) { RegistryReleaseRules.rangeProblem(it) shouldBe RangeProblem.INVALID } }
        }

        test("acceptable URLs") {
            listOf(
                "https://example.com/p.jar",
                "https://github.com/o/r/releases/download/v1.0.0/my-plugin-1.0.0.jar",
                "https://a.example.com/x%20y/p_1.0+1.jar",
                "https://example.com/console.jar",
                "https://example.com/" + "a".repeat(124) + ".jar",
            ).forEach { withClue(it.take(80)) { RegistryReleaseRules.urlProblem(it).shouldBeNull() } }
        }

        test("refused URLs") {
            listOf(
                "http://example.com/p.jar",
                "https://Example.com/p.jar",
                "https://example.com:443/p.jar",
                "https://user@example.com/p.jar",
                "https://example.com/p.jar?x=1",
                "https://example.com/p.jar#x",
                "https://example.com/p.zip",
                "https://example.com/p.JAR",
                "https://example.com",
                "https://example.com/a/../p.jar",
                "https://example.com/a/%2e%2E/p.jar",
                "https://example.com/%2e/p.jar",
                "https://example.com/a%zz/p.jar",
                "https://example.com/a%2/p.jar",
                "https://example.com./p.jar",
                "https://.example.com/p.jar",
                "https://127.0.0.1/p.jar",
                "https://127.1/p.jar",
                "https://2130706433/p.jar",
                "https://a.0x7f/p.jar",
                "https://[::1]/p.jar",
                "https://example.com/CON.jar",
                "https://example.com/lpt1.x.jar",
                "https://example.com/.p.jar",
                "https://example.com/" + "a".repeat(125) + ".jar",
                "https://example.com/" + "a/".repeat(1100) + "p.jar",
                "https://example.com/p.jar\n",
            ).forEach { withClue(it.take(80)) { RegistryReleaseRules.urlProblem(it).shouldNotBeNull() } }
        }
    })
