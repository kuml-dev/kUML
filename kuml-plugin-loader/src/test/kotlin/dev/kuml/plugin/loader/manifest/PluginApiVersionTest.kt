package dev.kuml.plugin.loader.manifest

import dev.kuml.plugin.api.core.KumlPluginApi
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

class PluginApiVersionTest :
    FunSpec({

        test("major.minor is parsed") {
            PluginApiVersion.parseOrNull("1.0") shouldBe PluginApiVersion(major = 1, minor = 0)
            PluginApiVersion.parseOrNull("12.34") shouldBe PluginApiVersion(major = 12, minor = 34)
            PluginApiVersion.parseOrNull("0.9999") shouldBe PluginApiVersion(major = 0, minor = 9999)
        }

        test("everything else is rejected") {
            listOf(
                "",
                "1",
                "1.0.0",
                "v1.0",
                "01.0",
                "1.00",
                " 1.0",
                "1.0 ",
                "1.0\n",
                "-1.0",
                "1.-1",
                "1.0-rc.1",
                "1.99999",
                "10000.0",
                "\u0661.\u0660",
                "1".repeat(100_000) + ".0",
            ).forEach { PluginApiVersion.parseOrNull(it).shouldBeNull() }
        }

        test("the host constant is parsable and has a major of at least 1") {
            PluginApiVersion.parseOrNull(KumlPluginApi.VERSION).shouldNotBeNull().major shouldBeGreaterThanOrEqual 1
        }
    })
