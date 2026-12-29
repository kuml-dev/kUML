package dev.kuml.plugin.api.core

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class KumlVersionRangeTest :
    FunSpec({

        test(">=3.0.27 contains 3.0.27") {
            KumlVersionRange(">=3.0.27").contains(PluginVersion(major = 3, minor = 0, patch = 27)) shouldBe true
        }

        test(">=3.0.27 contains 4.0.0") {
            KumlVersionRange(">=3.0.27").contains(PluginVersion(major = 4, minor = 0, patch = 0)) shouldBe true
        }

        test(">=3.0.27 does not contain 3.0.26") {
            KumlVersionRange(">=3.0.27").contains(PluginVersion(major = 3, minor = 0, patch = 26)) shouldBe false
        }

        test("<4.0.0 contains 3.9.99") {
            KumlVersionRange("<4.0.0").contains(PluginVersion(major = 3, minor = 9, patch = 99)) shouldBe true
        }

        test("<4.0.0 does not contain 4.0.0") {
            KumlVersionRange("<4.0.0").contains(PluginVersion(major = 4, minor = 0, patch = 0)) shouldBe false
        }

        test(">=3.0.27, <4.0.0 contains 3.1.0") {
            KumlVersionRange(">=3.0.27, <4.0.0").contains(PluginVersion(major = 3, minor = 1, patch = 0)) shouldBe true
        }

        test(">=3.0.27, <4.0.0 does not contain 4.0.0") {
            KumlVersionRange(">=3.0.27, <4.0.0").contains(PluginVersion(major = 4, minor = 0, patch = 0)) shouldBe false
        }

        test(">=3.0.27, <4.0.0 does not contain 3.0.26") {
            KumlVersionRange(">=3.0.27, <4.0.0").contains(PluginVersion(major = 3, minor = 0, patch = 26)) shouldBe false
        }

        test(">=3.0.0 contains 3.0.0 and 99.0.0") {
            val range = KumlVersionRange(">=3.0.0")
            range.contains(PluginVersion(major = 3, minor = 0, patch = 0)) shouldBe true
            range.contains(PluginVersion(major = 99, minor = 0, patch = 0)) shouldBe true
        }

        test("ANY always returns true for any version") {
            KumlVersionRange.ANY.contains(PluginVersion(major = 0, minor = 0, patch = 0)) shouldBe true
            KumlVersionRange.ANY.contains(PluginVersion(major = 1, minor = 2, patch = 3)) shouldBe true
            KumlVersionRange.ANY.contains(PluginVersion(major = 99, minor = 99, patch = 99)) shouldBe true
        }

        test("Maven-range [3.0.0,4.0.0] contains 3.0.0 and 4.0.0") {
            val range = KumlVersionRange("[3.0.0,4.0.0]")
            range.contains(PluginVersion(major = 3, minor = 0, patch = 0)) shouldBe true
            range.contains(PluginVersion(major = 4, minor = 0, patch = 0)) shouldBe true
            range.contains(PluginVersion(major = 3, minor = 5, patch = 0)) shouldBe true
        }

        test("invalid range returns false without throwing exception") {
            KumlVersionRange("INVALID_GARBAGE").contains(PluginVersion(major = 1, minor = 0, patch = 0)) shouldBe false
        }

        fun contains(
            range: String,
            version: String,
        ) = KumlVersionRange(range).contains(PluginVersion.parse(version))

        test("all four interval forms honour both bounds, with or without spaces") {
            listOf(
                Triple("[1.0,2.0]", true, true),
                Triple("[1.0,2.0)", true, false),
                Triple("(1.0,2.0]", false, true),
                Triple("(1.0,2.0)", false, false),
                Triple("  [ 1.0 , 2.0 )  ", true, false),
            ).forEach { (range, lower, upper) ->
                KumlVersionRange(range).validationError() shouldBe null
                contains(range, "1.0.0") shouldBe lower
                contains(range, "2.0.0") shouldBe upper
                contains(range, "1.5.0") shouldBe true
                contains(range, "0.9.9") shouldBe false
                contains(range, "2.0.1") shouldBe false
            }
        }

        test("the half-open interval [3.0.27,4.0.0) matches") {
            contains("[3.0.27,4.0.0)", "3.0.27") shouldBe true
            contains("[3.0.27,4.0.0)", "3.9.0") shouldBe true
            contains("[3.0.27,4.0.0)", "4.0.0") shouldBe false
        }

        test("condition operators") {
            contains(">=1.0, <2.0", "1.0.0") shouldBe true
            contains(">=1.0, <2.0", "2.0.0") shouldBe false
            contains(">1.0.0", "1.0.0") shouldBe false
            contains("> 1.0.0", "1.0.1") shouldBe true
            contains("<=1.0.0", "1.0.0") shouldBe true
            contains("<=1.0.0", "1.0.1") shouldBe false
            contains("=1.2", "1.2.0") shouldBe true
            contains("=1.2", "1.2.1") shouldBe false
        }

        test("invalid ranges are reported and contain nothing") {
            listOf(
                "INVALID",
                "",
                ">=",
                ">=1.0,",
                "==1.0",
                ">=3.x",
                "v1.0",
                "3.0.0",
                "^1.0",
                ">=1.0.0.0",
                "[1.0]",
                "[1.0,)",
                "(,2.0]",
                "[1.0,2.0",
                "[2.0,1.0]",
                "[4,3]",
                "[1.0,1.0)",
                ">=1.0" + " ".repeat(252),
                "[".repeat(100_000),
                ">=1.0,".repeat(100_000),
                ">=1.0.0-" + "a.".repeat(100_000),
            ).forEach { range ->
                KumlVersionRange(range).validationError() shouldNotBe null
                contains(range, "1.0.0") shouldBe false
            }
        }

        test("the validation error does not repeat the input") {
            KumlVersionRange(">=secret").validationError() shouldBe "version bound is not a valid version"
            KumlVersionRange("secret").validationError() shouldBe "unknown operator"
        }

        test("an interval with equal inclusive bounds is valid") {
            KumlVersionRange("[1.0,1.0]").validationError() shouldBe null
            contains("[1.0,1.0]", "1.0.0") shouldBe true
        }

        test("pre-releases follow strict SemVer order at the bounds") {
            listOf("4.0.0-SNAPSHOT", "4.0.0-rc.1").forEach { version ->
                contains(">=4.0.0", version) shouldBe false
                contains("<4.0.0", version) shouldBe true
                contains("[3.0.0,4.0.0)", version) shouldBe true
            }
            contains(">=1.0.0-rc.1", "1.0.0-rc.1") shouldBe true
            contains(">=1.0.0-rc.1", "1.0.0") shouldBe true
            contains(">=1.0.0-rc.1", "1.0.0-beta") shouldBe false
            KumlVersionRange.ANY.contains(PluginVersion.parse("0.0.0-x")) shouldBe false
        }

        test(">=0.12.0 against released versions") {
            contains(">=0.12.0", "0.11.9") shouldBe false
            contains(">=0.12.0", "0.12.0") shouldBe true
            contains(">=0.12.0", "0.60.0") shouldBe true
            contains(">=0.12.0", "1.0.0") shouldBe true
        }
    })
