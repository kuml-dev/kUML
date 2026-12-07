package dev.kuml.cli

import com.github.ajalt.clikt.core.ProgramResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.lang.reflect.InvocationTargetException

class JvmOnlyFormatTest :
    FunSpec({
        test("native image message names the JVM distributions and no non-existent fat jar") {
            val msg = JvmOnlyFormat.message(format = "XMI", module = "kuml-io-emf", nativeImage = true)
            msg shouldContain "native-image variant"
            msg shouldContain "-all.jar"
            msg shouldNotContain "kuml-cli-fat"
        }

        test("JVM message names the missing module and the build property") {
            val msg = JvmOnlyFormat.message(format = "ARXML", module = "kuml-io-arxml", nativeImage = false)
            msg shouldContain "ARXML support (module kuml-io-arxml) is missing"
            msg shouldContain "-Pkuml.noJvmOnlyIo=true"
        }

        test("unavailable writes to the error sink and exits with FORMAT_NOT_AVAILABLE (24)") {
            val captured = mutableListOf<String>()
            val ex =
                shouldThrow<ProgramResult> {
                    JvmOnlyFormat.unavailable(format = "XMI", module = "kuml-io-emf", nativeImage = true, err = { captured += it })
                }
            ex.statusCode shouldBe ExitCodes.FORMAT_NOT_AVAILABLE
            ExitCodes.FORMAT_NOT_AVAILABLE shouldBe 24
            captured.single() shouldContain "native-image variant"
        }

        test("guard maps ClassNotFoundException and NoClassDefFoundError to exit 24") {
            shouldThrow<ProgramResult> {
                JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") { Class.forName("does.not.Exist") }
            }.statusCode shouldBe 24
            shouldThrow<ProgramResult> {
                JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") { throw NoClassDefFoundError("org/eclipse/uml2/Foo") }
            }.statusCode shouldBe 24
            shouldThrow<ProgramResult> {
                JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") {
                    throw InvocationTargetException(NoClassDefFoundError("org/eclipse/uml2/Foo"))
                }
            }.statusCode shouldBe 24
        }

        test("guard lets unrelated failures and results pass through") {
            JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") { 42 } shouldBe 42
            shouldThrow<IllegalStateException> {
                JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") { error("boom") }
            }
            shouldThrow<InvocationTargetException> {
                JvmOnlyFormat.guard(
                    format = "XMI",
                    module = "kuml-io-emf",
                ) { throw InvocationTargetException(IllegalArgumentException("x")) }
            }
        }
    })
