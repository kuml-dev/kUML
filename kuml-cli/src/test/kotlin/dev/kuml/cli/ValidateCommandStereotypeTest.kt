package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.profile.ProfileRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files

/**
 * Integration tests for `kuml validate --check-stereotypes`.
 *
 * AP-6.2: Verifies that the new opt-in flag runs [dev.kuml.core.ocl.StereotypeValidator]
 * and merges its violations with model OCL violations.
 */
class ValidateCommandStereotypeTest :
    FunSpec({

        // ── Test 1: No stereotypes → exit 0, only model OCL output ──────────────

        test("validate with --check-stereotypes on model without stereotypes exits 0") {
            val fixture = File("src/test/resources/minimal.kuml.kts")

            val result = KumlCli().test(listOf("validate", fixture.absolutePath, "--check-stereotypes"))
            result.statusCode shouldBe 0
            result.output shouldContain "valid"
        }

        // ── Test 2: Missing required tag → exit 5, violation names in output ────

        test("validate with --check-stereotypes reports missing required tag with exit 5") {
            val fixture = File("src/test/resources/stereotype-missing-required.kuml.kts")

            val result = KumlCli().test(listOf("validate", fixture.absolutePath, "--check-stereotypes"))
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            // Must mention the stereotype name and property name
            result.output shouldContain "Entity"
            result.output shouldContain "tableName"
        }

        // ── Test 3: Without flag, stereotype violations are ignored (backward compat) ──

        test("validate without --check-stereotypes ignores stereotype violations (backward compat)") {
            val fixture = File("src/test/resources/stereotype-missing-required.kuml.kts")

            val result = KumlCli().test(listOf("validate", fixture.absolutePath))
            // Without --check-stereotypes, stereotype violations must NOT appear
            result.statusCode shouldBe 0
            result.output shouldNotContain "tableName"
        }

        // ── Unresolved applications, script profiles and the summary line ──────

        val root = Files.createTempDirectory("kuml-stereotype-").toFile()
        var counter = 0
        beforeEach { ProfileRegistry.clear() }
        afterSpec {
            ProfileRegistry.clear()
            root.deleteRecursively()
        }

        fun script(content: String): String = File(root, "m${counter++}.kuml.kts").apply { writeText(content.trimIndent()) }.absolutePath

        fun validate(
            path: String,
            vararg args: String,
        ) = KumlCli().test(listOf("validate", path) + args)

        fun applied(
            ns: String,
            stereotype: String,
        ): String = "listOf(KumlStereotypeApplication(profileNamespace = \"$ns\", stereotypeName = \"$stereotype\", tags = emptyMap()))"

        fun handBuilt(
            element: String,
            head: String = "",
        ): String =
            listOf(
                "import dev.kuml.profile.KumlStereotypeApplication",
                "import dev.kuml.profile.UmlMetaclass",
                "import dev.kuml.profile.builder.profile",
                "val mine = profile(name = \"Mine\") {",
                "    namespace = \"com.x.mine\"",
                "    stereotype(name = \"Service\") {",
                "        extends(metaclass = UmlMetaclass.Class)",
                "        constraint(name = \"has-ops\") { ocl(expression = \"self.operations->notEmpty()\") }",
                "    }",
                "}",
                "diagram(name = \"D\", type = DiagramType.CLASS) {",
                "    $head",
                "    addNamedElement($element)",
                "}",
            ).joinToString("\n")

        fun serviceScript(body: String): String =
            listOf(
                "import dev.kuml.profile.UmlMetaclass",
                "import dev.kuml.profile.builder.profile",
                "val mine = profile(name = \"Mine\") {",
                "    namespace = \"com.x.mine\"",
                "    stereotype(name = \"Service\") {",
                "        extends(metaclass = UmlMetaclass.Class)",
                "        property<String>(name = \"owner\") { required = false }",
                "        property<Int>(name = \"replicas\") { required = false }",
                "        constraint(name = \"has-ops\") { ocl(expression = \"self.operations->notEmpty()\") }",
                "    }",
                "}",
                "diagram(name = \"D\", type = DiagramType.CLASS) {",
                "    applyProfile(profile = mine)",
                "    classOf(name = \"Orders\") {",
                "        stereotype(name = \"Service\") {",
                "            \"owner\" to \"ops\"",
                "            \"replicas\" to 2",
                "        }",
                "        $body",
                "    }",
                "}",
            ).joinToString("\n")

        val unknownClass =
            "UmlClass(id = \"A\", name = \"A\", appliedStereotypes = ${applied(ns = "com.x.unknown", stereotype = "Foo")})"

        fun withUml(source: String): String = "import dev.kuml.uml.*\n$source"

        test("an unknown profile fails with KUML-PROFILE-E001 in text and JSON") {
            val path = script(withUml(handBuilt(element = unknownClass)))

            val text = validate(path, "--check-stereotypes", "--no-check-style")
            text.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            text.output shouldContain "[KUML-PROFILE-E001]"
            text.output shouldContain "com.x.unknown"

            val json = validate(path, "--check-stereotypes", "--no-check-style", "--output", "json")
            json.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val doc = Json.parseToJsonElement(json.stdout).jsonObject
            doc.getValue("valid").jsonPrimitive.boolean shouldBe false
            doc
                .getValue("violations")
                .jsonObject
                .getValue("stereotype")
                .jsonArray
                .single()
                .jsonObject
                .getValue("constraintName")
                .jsonPrimitive.content shouldBe "KUML-PROFILE-E001"

            val withoutFlag = validate(path, "--no-check-style")
            withoutFlag.statusCode shouldBe 0
            withoutFlag.output shouldNotContain "KUML-PROFILE"
        }

        test("an undefined stereotype of a known profile fails with KUML-PROFILE-E002") {
            val element = "UmlClass(id = \"A\", name = \"A\", appliedStereotypes = ${applied(ns = "com.x.mine", stereotype = "Nope")})"
            val path = script(withUml(handBuilt(element = element, head = "applyProfile(profile = mine)")))

            val result = validate(path, "--check-stereotypes", "--no-check-style")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.output shouldContain "[KUML-PROFILE-E002]"
        }

        test("applications in packages and on components are not skipped") {
            val pkg = "UmlPackage(id = \"p\", name = \"p\", members = listOf($unknownClass))"
            val component =
                "UmlComponent(id = \"C\", name = \"C\", appliedStereotypes = ${applied(ns = "com.x.unknown", stereotype = "Foo")})"
            for (element in listOf(pkg, component)) {
                val result = validate(script(withUml(handBuilt(element = element))), "--check-stereotypes", "--no-check-style")
                result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
                result.output shouldContain "KUML-PROFILE-E001"
            }

            val violated = "UmlClass(id = \"A\", name = \"A\", appliedStereotypes = ${applied(ns = "com.x.mine", stereotype = "Service")})"
            val nested = "UmlPackage(id = \"p\", name = \"p\", members = listOf($violated))"
            val path = script(withUml(handBuilt(element = nested, head = "applyProfile(profile = mine)")))
            val result = validate(path, "--check-stereotypes", "--no-check-style")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.output shouldContain "has-ops"
        }

        test("constraints of a profile defined in the script are checked") {
            val violated = validate(script(serviceScript(body = "")), "--check-stereotypes", "--no-check-style")
            violated.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            violated.output shouldContain "has-ops"

            val satisfied =
                validate(script(serviceScript(body = "operation(name = \"place\")")), "--check-stereotypes", "--no-check-style")
            satisfied.statusCode shouldBe 0
        }

        test("a required property<String> of a script profile is enforced") {
            val element = "UmlClass(id = \"A\", name = \"A\", appliedStereotypes = ${applied(ns = "com.x.req", stereotype = "E")})"
            val source =
                listOf(
                    "import dev.kuml.uml.*",
                    "import dev.kuml.profile.KumlStereotypeApplication",
                    "import dev.kuml.profile.UmlMetaclass",
                    "import dev.kuml.profile.builder.profile",
                    "val p = profile(name = \"Req\") {",
                    "    namespace = \"com.x.req\"",
                    "    stereotype(name = \"E\") {",
                    "        extends(metaclass = UmlMetaclass.Class)",
                    "        property<String>(name = \"tableName\")",
                    "    }",
                    "}",
                    "diagram(name = \"D\", type = DiagramType.CLASS) {",
                    "    applyProfile(profile = p)",
                    "    addNamedElement($element)",
                    "}",
                ).joinToString("\n")

            val result = validate(script(source), "--check-stereotypes", "--no-check-style")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.output shouldContain "tableName"
        }

        test("applyProfile(namespace) finds an installed profile in validate and render") {
            val path =
                script(
                    """
                    diagram(name = "D", type = DiagramType.CLASS) {
                        applyProfile(namespace = "dev.kuml.profiles.javaee")
                        classOf(name = "User")
                    }
                    """,
                )
            validate(path, "--check-stereotypes", "--no-check-style").statusCode shouldBe 0
            ProfileRegistry.clear()
            val out = File(root, "render.svg")
            KumlCli().test(listOf("render", path, "-o", out.absolutePath)).statusCode shouldBe 0
        }

        test("an unknown namespace is a script error with a hint, and profiles do not leak between scripts") {
            validate(script(serviceScript(body = "")), "--no-check-style").statusCode shouldBe 0

            val path =
                script(
                    """
                    diagram(name = "D", type = DiagramType.CLASS) {
                        applyProfile(namespace = "com.x.mine")
                    }
                    """,
                )
            val result = validate(path, "--no-check-style")
            result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            result.output shouldContain "Registered: ["
            result.output shouldContain "dev.kuml.profiles."
            result.output shouldContain "applyProfile(profile = ...)"
        }

        test("style warnings alone are not counted as violations") {
            val path =
                script(
                    """
                    diagram("D", DiagramType.CLASS) {
                        classOf(name = "A")
                    }
                    """,
                )
            val result = validate(path)
            result.statusCode shouldBe 0
            result.output shouldContain "valid — no violations."
            result.output shouldNotContain "violation(s) found"
        }

        test("the summary counts errors and warnings separately, like JSON and SARIF") {
            val path =
                script(
                    """
                    diagram(name = "Invalid", type = DiagramType.CLASS) {
                        classOf(name = "Empty") {
                            constraint("hasAttr", "self.attributes->size() > 0")
                        }
                    }
                    """,
                )
            val text = validate(path)
            text.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            text.output shouldContain "1 violation(s) found. (2 warning(s), see above)"

            val doc = Json.parseToJsonElement(validate(path, "--output", "json").stdout).jsonObject
            val violations = doc.getValue("violations").jsonObject
            violations.getValue("model").jsonArray.size shouldBe 1
            violations.getValue("structural").jsonArray.size shouldBe 2

            val sarif = Json.parseToJsonElement(validate(path, "--output", "sarif").stdout).jsonObject
            val levels =
                sarif
                    .getValue("runs")
                    .jsonArray
                    .single()
                    .jsonObject
                    .getValue("results")
                    .jsonArray
                    .map {
                        it.jsonObject
                            .getValue("level")
                            .jsonPrimitive.content
                    }
            levels.sorted() shouldBe listOf("error", "warning", "warning")
        }
    })
