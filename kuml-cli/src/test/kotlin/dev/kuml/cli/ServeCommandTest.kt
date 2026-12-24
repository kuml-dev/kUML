package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.web.WebServerConfig
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class ServeCommandTest :
    FunSpec({
        var lastStatus = 0

        fun run(vararg args: String): WebServerConfig? {
            var captured: WebServerConfig? = null
            lastStatus = ServeCommand(starter = { captured = it }).test(args.toList()).statusCode
            return captured
        }

        test("default host is loopback and no token is required") {
            val c = run()!!
            c.host shouldBe "127.0.0.1"
            c.authToken shouldBe null
        }

        test("non-loopback bind without token is refused") {
            run("--host", "0.0.0.0") shouldBe null
            lastStatus shouldBe ExitCodes.USAGE
        }

        test("non-loopback bind with --token starts") {
            run("--host", "0.0.0.0", "--token", "abc")!!.authToken shouldBe "abc"
        }

        test("--generate-token creates a token") {
            run("--host", "0.0.0.0", "--generate-token")!!.authToken shouldNotBe null
        }

        test("--insecure-no-auth allows a non-loopback bind without token") {
            run("--host", "0.0.0.0", "--insecure-no-auth")!!.insecureNoAuth shouldBe true
        }

        test("--allowed-host and --allowed-origin are repeatable") {
            val c = run("--allowed-host", "a", "--allowed-host", "b", "--allowed-origin", "http://o")!!
            c.allowedHosts shouldBe setOf("a", "b")
            c.allowedOrigins shouldBe setOf("http://o")
        }
    })
