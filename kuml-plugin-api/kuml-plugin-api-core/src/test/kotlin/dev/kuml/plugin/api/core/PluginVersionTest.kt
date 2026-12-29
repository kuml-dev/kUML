package dev.kuml.plugin.api.core

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.serialization.json.Json

class PluginVersionTest :
    FunSpec({

        fun v(s: String) = PluginVersion.parse(s)

        test("orders the chain of the SemVer specification") {
            val chain =
                listOf(
                    "1.0.0-alpha",
                    "1.0.0-alpha.1",
                    "1.0.0-alpha.beta",
                    "1.0.0-beta",
                    "1.0.0-beta.2",
                    "1.0.0-beta.11",
                    "1.0.0-rc.1",
                    "1.0.0",
                ).map { v(it) }
            chain.forEachIndexed { i, lower ->
                chain.drop(i + 1).forEach { higher ->
                    (lower < higher) shouldBe true
                    (higher > lower) shouldBe true
                }
            }
        }

        test("compares very large numeric identifiers without overflow") {
            (v("1.0.0-99999999999999999999") < v("1.0.0-100000000000000000000")) shouldBe true
        }

        test("compareTo never throws for arbitrary directly constructed pre-releases") {
            val odd = listOf("", ".", "..", "00", "01", "ü", " ")
            odd.forEach { a ->
                odd.forEach { b ->
                    PluginVersion(major = 1, minor = 0, patch = 0, preRelease = a)
                        .compareTo(PluginVersion(major = 1, minor = 0, patch = 0, preRelease = b))
                }
            }
        }

        test("build metadata is ignored") {
            v("1.2.3+build.5") shouldBe PluginVersion(major = 1, minor = 2, patch = 3)
            v("1.2.3-rc.1+build") shouldBe PluginVersion(major = 1, minor = 2, patch = 3, preRelease = "rc.1")
        }

        test("parse is lenient") {
            v("1.2.3-rc.1") shouldBe PluginVersion(major = 1, minor = 2, patch = 3, preRelease = "rc.1")
            v("abc") shouldBe PluginVersion(major = 0, minor = 0, patch = 0)
            v("1.2") shouldBe PluginVersion(major = 1, minor = 2, patch = 0)
            v("1.2.3-") shouldBe PluginVersion(major = 1, minor = 2, patch = 3)
            v("1.2.3-a..b") shouldBe PluginVersion(major = 1, minor = 2, patch = 3)
            v("1.0.0-" + "a.".repeat(100_000) + "a").major shouldBe 1
        }

        test("parseOrNull is strict") {
            listOf(
                "",
                "abc",
                "v1.0",
                "1.x",
                "1.2.3.4",
                "1..2",
                "-1",
                "+1",
                "1234567890",
                "1.0.0-",
                "1.0.0-01",
                "1.0.0-a..b",
                "1.0.0+",
                "1.0.0+a+b",
                "1.0.0-ü",
                "١.0",
                "1".repeat(300),
                "1.0.0-" + "a".repeat(260),
            ).forEach { PluginVersion.parseOrNull(it) shouldBe null }
            PluginVersion.parseOrNull(" 1.2 ") shouldBe PluginVersion(major = 1, minor = 2, patch = 0)
            PluginVersion.parseOrNull("1.0.0-0.a-1+001") shouldBe PluginVersion(major = 1, minor = 0, patch = 0, preRelease = "0.a-1")
        }

        test("toString round-trips") {
            listOf("1.2.3", "1.2.3-rc.1").forEach {
                v(it).toString() shouldBe it
                PluginVersion.parseOrNull(v(it).toString()) shouldBe v(it)
            }
        }

        test("equals distinguishes pre-releases") {
            v("1.0.0-rc.1") shouldNotBe v("1.0.0")
        }

        test("JSON round-trip, and JSON without preRelease stays readable") {
            val version = v("1.2.3-rc.1")
            val json = Json.encodeToString(PluginVersion.serializer(), version)
            Json.decodeFromString(PluginVersion.serializer(), json) shouldBe version
            Json.encodeToString(PluginVersion.serializer(), v("1.2.3")) shouldBe """{"major":1,"minor":2,"patch":3}"""
            Json.decodeFromString(PluginVersion.serializer(), """{"major":1,"minor":2,"patch":3}""") shouldBe v("1.2.3")
        }
    })
