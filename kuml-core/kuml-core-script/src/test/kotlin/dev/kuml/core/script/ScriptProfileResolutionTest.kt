package dev.kuml.core.script

import dev.kuml.profile.ProfileRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics

/** Which profiles a script can see, on the trusted and on the sandbox path. */
class ScriptProfileResolutionTest :
    FunSpec({

        val byNamespace =
            """
            diagram(name = "D", type = DiagramType.CLASS) {
                applyProfile(namespace = "dev.kuml.test.script.installed")
            }
            """.trimIndent()

        beforeEach { ProfileRegistry.clear() }
        afterSpec { ProfileRegistry.clear() }

        test("the trusted path finds an installed profile by namespace") {
            val result = KumlScriptHost.eval(code = byNamespace)
            val value = result.shouldBeInstanceOf<ResultWithDiagnostics.Success<*>>().value
            val returnValue = (value as kotlin.script.experimental.api.EvaluationResult).returnValue
            (returnValue is ResultValue.Error) shouldBe false
        }

        test("ScriptEvaluationCore never loads installed profiles, with and without a classloader") {
            for (classLoader in listOf(null, ScriptProfileResolutionTest::class.java.classLoader)) {
                val result =
                    ScriptEvaluationCore.evaluateAndExtract(
                        source = byNamespace,
                        fileName = "p.kuml.kts",
                        evaluationClassLoader = classLoader,
                    )
                val failure = result.shouldBeInstanceOf<EvaluatedScript.Failure>()
                failure.message shouldContain "no profile registered with this namespace"
                ProfileRegistry.get("dev.kuml.test.script.installed") shouldBe null
            }
        }

        test("property<String> and property<Int> compile and run in the child process") {
            val source =
                """
                import dev.kuml.profile.UmlMetaclass
                import dev.kuml.profile.builder.profile

                val mine = profile(name = "Mine") {
                    namespace = "com.x.mine"
                    stereotype(name = "Service") {
                        extends(metaclass = UmlMetaclass.Class)
                        property<String>(name = "owner")
                        property<Int>(name = "replicas")
                    }
                }
                diagram(name = "D", type = DiagramType.CLASS) {
                    applyProfile(profile = mine)
                    classOf(name = "Orders")
                }
                """.trimIndent()
            val result = ChildProcessScriptEvaluator(timeoutSeconds = 90).evaluate(source = source)
            result.shouldBeInstanceOf<EvaluatedScript.Success>()
        }
    })
