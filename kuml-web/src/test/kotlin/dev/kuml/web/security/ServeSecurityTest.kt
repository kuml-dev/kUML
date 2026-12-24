package dev.kuml.web.security

import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.web.WebServerConfig
import dev.kuml.web.kumlWebModule
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication

private const val TOKEN = "s3cret-token-value"

class ServeSecurityTest :
    FunSpec({
        test("foreign Host header is rejected") {
            testApplication {
                application { kumlWebModule() }
                client.get("/api/themes") { header(HttpHeaders.Host, "evil.example") }.status shouldBe HttpStatusCode.Forbidden
            }
        }

        test("localhost Host header is accepted") {
            testApplication {
                application { kumlWebModule() }
                client.get("/api/themes") { header(HttpHeaders.Host, "localhost:8080") }.status shouldBe HttpStatusCode.OK
            }
        }

        test("foreign Origin is rejected, absent Origin is fine, allowed Origin is fine") {
            testApplication {
                application { kumlWebModule(WebServerConfig(allowedOrigins = setOf("http://ok.example"))) }
                client
                    .get("/api/themes") { header(HttpHeaders.Origin, "http://evil.example") }
                    .status shouldBe HttpStatusCode.Forbidden
                client.get("/api/themes").status shouldBe HttpStatusCode.OK
                client.get("/api/themes") { header(HttpHeaders.Origin, "http://ok.example") }.status shouldBe HttpStatusCode.OK
                client.get("/api/themes") { header(HttpHeaders.Origin, "http://localhost:8080") }.status shouldBe HttpStatusCode.OK
            }
        }

        test("allowed-host extends the Host allow-list") {
            testApplication {
                application { kumlWebModule(WebServerConfig(allowedHosts = setOf("kuml.internal"))) }
                client.get("/api/themes") { header(HttpHeaders.Host, "kuml.internal:8080") }.status shouldBe HttpStatusCode.OK
            }
        }

        test("without token: 401; wrong token: 401; bearer: 200") {
            testApplication {
                application { kumlWebModule(WebServerConfig(authToken = TOKEN)) }
                client.get("/api/themes").status shouldBe HttpStatusCode.Unauthorized
                client.get("/api/themes") { header(HttpHeaders.Authorization, "Bearer wrong") }.status shouldBe HttpStatusCode.Unauthorized
                client.get("/api/themes") { header(HttpHeaders.Authorization, "Bearer $TOKEN") }.status shouldBe HttpStatusCode.OK
            }
        }

        test("?token= sets an HttpOnly SameSite=Strict cookie and redirects with 303; the cookie authenticates") {
            testApplication {
                application { kumlWebModule(WebServerConfig(authToken = TOKEN)) }
                val noFollow = createClient { followRedirects = false }
                val r = noFollow.get("/?token=$TOKEN")
                r.status shouldBe HttpStatusCode.SeeOther
                val setCookie = r.headers[HttpHeaders.SetCookie]!!
                setCookie shouldContain "kuml_session="
                setCookie shouldContain "HttpOnly"
                setCookie shouldContain "SameSite=Strict"
                val cookie = setCookie.substringBefore(';')
                noFollow.get("/api/themes") { header(HttpHeaders.Cookie, cookie) }.status shouldBe HttpStatusCode.OK
                noFollow.get("/api/themes") { header(HttpHeaders.Cookie, "kuml_session=tampered") }.status shouldBe
                    HttpStatusCode.Unauthorized
                noFollow.get("/?token=wrong").status shouldBe HttpStatusCode.Unauthorized
            }
        }

        test("/api/health stays open with a token and reveals no version") {
            testApplication {
                application { kumlWebModule(WebServerConfig(authToken = TOKEN)) }
                val r = client.get("/api/health")
                r.status shouldBe HttpStatusCode.OK
                r.bodyAsText() shouldNotContain "0.6"
            }
        }

        test("unexpected exceptions are not echoed to the client") {
            testApplication {
                application {
                    kumlWebModule()
                    routing { get("/boom") { throw IllegalStateException("/secret/path/leak") } }
                }
                val r = client.get("/boom")
                r.status shouldBe HttpStatusCode.InternalServerError
                r.bodyAsText() shouldNotContain "/secret/path"
            }
        }

        test("oversized request body is rejected with 413") {
            testApplication {
                application { kumlWebModule(WebServerConfig(maxRequestBytes = 1024)) }
                val r =
                    client.post("/api/render") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"script":"${"a".repeat(4096)}"}""")
                    }
                r.status shouldBe HttpStatusCode.PayloadTooLarge
            }
        }

        test("insecure bind configuration is refused unless explicitly allowed") {
            runCatching { WebServerConfig(host = "0.0.0.0").requireSafeBind() }.isFailure shouldBe true
            runCatching { WebServerConfig(host = "0.0.0.0", authToken = "x").requireSafeBind() }.isSuccess shouldBe true
            runCatching { WebServerConfig(host = "0.0.0.0", insecureNoAuth = true).requireSafeBind() }.isSuccess shouldBe true
            runCatching { WebServerConfig().requireSafeBind() }.isSuccess shouldBe true
            WebServerConfig.isLoopback("127.0.0.1") shouldBe true
            WebServerConfig.isLoopback("::1") shouldBe true
            WebServerConfig.isLoopback("localhost") shouldBe true
            WebServerConfig.isLoopback("0.0.0.0") shouldBe false
            WebServerConfig.isLoopback("example.com") shouldBe false
        }

        test("widthPx is clamped for PNG renders") {
            testApplication {
                application { kumlWebModule(WebServerConfig(evaluator = ScriptEvaluators.forMode("in-process"))) }
                val script = "classDiagram(name = \\\"T\\\") { classOf(name = \\\"A\\\") }"
                for (w in listOf(10_000_000, -5)) {
                    val r =
                        client.post("/api/render") {
                            contentType(ContentType.Application.Json)
                            setBody("""{"script":"$script","format":"png","widthPx":$w}""")
                        }
                    r.status shouldBe HttpStatusCode.OK
                    val b64 = Regex("\"pngBase64\":\"([^\"]+)\"").find(r.bodyAsText())!!.groupValues[1]
                    val png =
                        java.util.Base64
                            .getDecoder()
                            .decode(b64)
                    val width =
                        java.nio.ByteBuffer
                            .wrap(png, 16, 4)
                            .int
                    (width in WebServerConfig.MIN_WIDTH_PX..WebServerConfig.MAX_WIDTH_PX) shouldBe true
                }
            }
        }

        test("script evaluation errors do not leak internals") {
            testApplication {
                application { kumlWebModule(WebServerConfig(evaluator = ScriptEvaluators.forMode("in-process"))) }
                val r =
                    client.post("/api/render") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"script":"val x = ProcessBuilder(listOf(\"id\")).start()"}""")
                    }
                r.status shouldBe HttpStatusCode.UnprocessableEntity
                r.bodyAsText() shouldContain "rejected"
                r.status shouldNotBe HttpStatusCode.OK
            }
        }
    })
