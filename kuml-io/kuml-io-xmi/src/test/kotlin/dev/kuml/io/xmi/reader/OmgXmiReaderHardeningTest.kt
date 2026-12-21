@file:Suppress("ktlint:standard:max-line-length")

package dev.kuml.io.xmi.reader

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayInputStream
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

private const val HEAD = "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20161101\">"

private fun doc(body: String): String =
    "<?xml version=\"1.0\"?>\n$HEAD<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">$body</uml:Model></xmi:XMI>"

private fun import(
    xml: String,
    limits: OmgXmiReadLimits = OmgXmiReadLimits(),
): OmgXmiImportResult = OmgXmiImporter(limits).import(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))

private fun cls(
    id: String,
    extra: String = "",
): String = "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"$id\" name=\"$id\">$extra</packagedElement>"

private fun elements(result: OmgXmiImportResult) = (result.model.root as KumlDiagram).elements

class OmgXmiReaderHardeningTest :
    FunSpec({
        test("a DOCTYPE with an external entity is refused and the secret does not leak") {
            val secret = Files.createTempFile("kuml-secret", ".txt")
            Files.writeString(secret, "TOP-SECRET-CONTENT")
            try {
                val xml =
                    "<?xml version=\"1.0\"?>\n<!DOCTYPE x [<!ENTITY e SYSTEM \"${secret.toUri()}\">]>\n" +
                        "$HEAD<uml:Model name=\"&e;\"/></xmi:XMI>"
                val error = shouldThrow<OmgXmiImportException> { import(xml = xml) }
                error.message shouldContain "DOCTYPE"
                (error.message ?: "") shouldNotContain "TOP-SECRET"
            } finally {
                Files.deleteIfExists(secret)
            }
        }

        test("a billion laughs document is refused before any expansion, quickly") {
            val entities = (1..9).joinToString("") { "<!ENTITY l$it \"${"&l${it - 1};".repeat(10)}\">" }
            val xml = "<?xml version=\"1.0\"?>\n<!DOCTYPE x [<!ENTITY l0 \"lol\">$entities]>\n${doc("<a>&l9;</a>")}"
            val start = System.nanoTime()
            shouldThrow<OmgXmiImportException> { import(xml = xml) }.message shouldContain "DOCTYPE"
            ((System.nanoTime() - start) / 1_000_000 < 2000) shouldBe true
        }

        test("an external DTD or entity on a local socket is never contacted") {
            ServerSocket(0).use { server ->
                val hits = AtomicInteger()
                server.soTimeout = 300
                val acceptor =
                    Thread {
                        try {
                            while (true) {
                                server.accept().close()
                                hits.incrementAndGet()
                            }
                        } catch (_: Exception) {
                            // closed or timed out
                        }
                    }
                acceptor.start()
                val url = "http://127.0.0.1:${server.localPort}/x.dtd"
                shouldThrow<OmgXmiImportException> {
                    import(xml = "<?xml version=\"1.0\"?>\n<!DOCTYPE x SYSTEM \"$url\">\n${doc("")}")
                }
                shouldThrow<OmgXmiImportException> {
                    import(xml = "<?xml version=\"1.0\"?>\n<!DOCTYPE x [<!ENTITY % p SYSTEM \"$url\"> %p;]>\n${doc("")}")
                }
                // A type href to the socket is only text.
                val result =
                    import(
                        xml =
                            doc(
                                cls(
                                    id = "A",
                                    extra = "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.x\" name=\"x\"><type xmi:type=\"uml:PrimitiveType\" href=\"$url#X\"/></ownedAttribute>",
                                ),
                            ),
                    )
                acceptor.join(1500)
                hits.get() shouldBe 0
                result.warnings.any { it.contains("not followed") } shouldBe true
            }
        }

        test("hrefs to files are not read") {
            val secret = Files.createTempFile("kuml-secret", ".xmi")
            Files.writeString(secret, "x")
            try {
                val result =
                    import(
                        xml =
                            doc(
                                cls(
                                    id = "A",
                                    extra = "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.x\" name=\"x\"><type href=\"${secret.toUri()}#S\"/></ownedAttribute>",
                                ),
                            ),
                    )
                result.warnings.any { it.contains("not followed") } shouldBe true
            } finally {
                Files.deleteIfExists(secret)
            }
        }

        test("an XInclude element is not expanded") {
            val result =
                import(xml = doc("<xi:include xmlns:xi=\"http://www.w3.org/2001/XInclude\" href=\"file:///etc/passwd\"/>${cls(id = "A")}"))
            elements(result).size shouldBe 1
            result.warnings.any { it.contains("ignored") && it.contains("include") } shouldBe true
        }

        test("a very deep document is refused without a stack overflow") {
            val deep = "<a>".repeat(100_000)
            shouldThrow<OmgXmiImportException> { import(xml = doc(deep)) }.message shouldContain "deeper"
        }

        test("caps: elements, attributes, text, bytes, ids") {
            val tight = OmgXmiReadLimits(maxElements = 5)
            shouldThrow<OmgXmiImportException> {
                import(xml = doc(cls(id = "A") + cls(id = "B") + cls(id = "C") + cls(id = "D")), limits = tight)
            }.message shouldContain
                "elements"
            val attrs = (1..10).joinToString(" ") { "a$it=\"v\"" }
            shouldThrow<OmgXmiImportException> {
                import(
                    xml = doc("<packagedElement xmi:type=\"uml:Class\" xmi:id=\"A\" $attrs/>"),
                    limits = OmgXmiReadLimits(maxAttributesPerElement = 5),
                )
            }.message shouldContain "attributes"
            shouldThrow<OmgXmiImportException> {
                import(
                    xml = doc("<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c\"><body>${"x".repeat(200)}</body></ownedComment>"),
                    limits = OmgXmiReadLimits(maxTextLength = 100),
                )
            }.message shouldContain "text longer"
            shouldThrow<OmgXmiImportException> {
                import(xml = doc(cls(id = "A")), limits = OmgXmiReadLimits(maxBytes = 100))
            }.message shouldContain "larger than"
            shouldThrow<OmgXmiImportException> {
                import(xml = doc(cls(id = "x".repeat(50))), limits = OmgXmiReadLimits(maxIdLength = 10))
            }.message shouldContain "xmi:id longer"
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxBytes = 0) }
        }

        test("indentation between siblings does not count toward maxTextLength") {
            val siblings = (1..500).joinToString("") { "\n        <ownedLiteral name=\"L$it\"/>" }
            val body = "<packagedElement xmi:type=\"uml:Enumeration\" xmi:id=\"E\" name=\"E\">$siblings\n</packagedElement>"
            import(xml = doc(body), limits = OmgXmiReadLimits(maxTextLength = 100))
        }

        test("many id-less siblings get generated ids in linear time") {
            val literals = "<ownedLiteral/>".repeat(200_000)
            val body = "<packagedElement xmi:type=\"uml:Enumeration\" xmi:id=\"E\" name=\"E\">$literals</packagedElement>"
            val start = System.nanoTime()
            import(xml = doc(body), limits = OmgXmiReadLimits(maxElements = 2_000_000))
            ((System.nanoTime() - start) / 1_000_000 < 20_000) shouldBe true
        }

        test("many dropped association ends and associations are matched in linear time") {
            val n = 200_000
            val ends = (1..n).joinToString("") { "<ownedAttribute xmi:id=\"e$it\" name=\"e$it\" association=\"x\"/>" }
            val assocs = (1..n).joinToString("") { "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"a$it\"/>" }
            val body = cls(id = "A", extra = ends) + assocs
            val start = System.nanoTime()
            import(xml = doc(body), limits = OmgXmiReadLimits(maxElements = 2_000_000))
            ((System.nanoTime() - start) / 1_000_000 < 30_000) shouldBe true
        }

        test("many associations sharing one xmi:id do not re-walk the same end list") {
            val n = 200_000
            val ends = (1..n).joinToString("") { "<ownedAttribute xmi:id=\"e$it\" name=\"e$it\" association=\"x\"/>" }
            val assocs = "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"x\"/>".repeat(n)
            val start = System.nanoTime()
            import(xml = doc(cls(id = "A", extra = ends) + assocs), limits = OmgXmiReadLimits(maxElements = 2_000_000))
            ((System.nanoTime() - start) / 1_000_000 < 30_000) shouldBe true
        }

        test("many ends sharing one xmi:id do not re-walk the same end list") {
            val n = 200_000
            val ends = "<ownedAttribute xmi:id=\"d\" name=\"e\" association=\"zz\"/>".repeat(n)
            val assocs = (1..n).joinToString("") { "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"a$it\" memberEnd=\"d\"/>" }
            val start = System.nanoTime()
            import(
                xml = doc(cls(id = "A", extra = ends) + assocs),
                limits = OmgXmiReadLimits(maxElements = 2_000_000, maxReferences = 2_000_000),
            )
            ((System.nanoTime() - start) / 1_000_000 < 30_000) shouldBe true
        }

        test("an end whose association does not exist is named in a warning") {
            val ends = "<ownedAttribute xmi:id=\"A.b\" name=\"b\" association=\"missing\"/>"
            val result = import(xml = doc(cls(id = "A", extra = ends)))
            result.warnings.any { "'A.b'" in it && "not imported" in it } shouldBe true
        }

        test("a reference list beyond maxReferencesPerFeature is refused") {
            val ids = "p ".repeat(50)
            val body = cls(id = "p") + "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"as\" memberEnd=\"$ids\"/>"
            shouldThrow<OmgXmiImportException> {
                import(xml = doc(body), limits = OmgXmiReadLimits(maxReferencesPerFeature = 10))
            }.message shouldContain "references"
        }

        test("many associations that each stay under the per-feature cap hit the document-wide reference budget") {
            val ids = "p ".repeat(40)
            val assocs = (1..50).joinToString("") { "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"as$it\" memberEnd=\"$ids\"/>" }
            shouldThrow<OmgXmiImportException> {
                import(xml = doc(cls(id = "p") + assocs), limits = OmgXmiReadLimits(maxReferencesPerFeature = 100, maxReferences = 500))
            }.message shouldContain "references in the document"
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxReferences = 0) }
        }

        test("a very long class name used by many typed attributes is refused instead of being amplified") {
            val longName = "X".repeat(100_000)
            val attrs = (1..500).joinToString("") { "<ownedAttribute xmi:id=\"a$it\" name=\"a$it\" type=\"C\"/>" }
            val xml = doc("<packagedElement xmi:type=\"uml:Class\" xmi:id=\"C\" name=\"$longName\"/>" + cls(id = "D", extra = attrs))
            shouldThrow<OmgXmiImportException> { import(xml = xml) }.message shouldContain "name longer than"
            val relaxed = OmgXmiReadLimits(maxNameLength = 200_000, maxCopiedChars = 100_000_000)
            elements(import(xml = xml, limits = relaxed)).size shouldBe 2
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxNameLength = 0) }
        }

        test("a maximal class name used by many typed references hits the copied-characters budget") {
            val longName = "X".repeat(4096)
            val attrs = (1..2_000).joinToString("") { "<ownedAttribute type=\"C\"/>" }
            val xml = doc("<packagedElement xmi:type=\"uml:Class\" xmi:id=\"C\" name=\"$longName\"/>" + cls(id = "D", extra = attrs))
            val tight = OmgXmiReadLimits(maxCopiedChars = 1_000_000)
            shouldThrow<OmgXmiImportException> { import(xml = xml, limits = tight) }.message shouldContain "characters of names copied"
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxCopiedChars = 0) }
        }

        test("generated ids stay short for deeply nested packages without xmi:id") {
            val depth = 100
            val open = (1..depth).joinToString("") { "<packagedElement xmi:type=\"uml:Package\" name=\"pkg$it\">" }
            val close = "</packagedElement>".repeat(depth)
            val xml = doc(open + "<packagedElement xmi:type=\"uml:Class\" name=\"K\"/>".repeat(50) + close)
            shouldThrow<OmgXmiImportException> { import(xml = xml, limits = OmgXmiReadLimits(maxCopiedChars = 1_000)) }
            elements(import(xml = xml)).size shouldBe 1
        }

        fun commentDoc(
            comments: Int,
            idLength: Int,
            annotated: String,
            classes: Int = 1,
            idPrefix: String = "k",
        ): String {
            val cs = (0 until classes).joinToString("") { cls(id = "C$it") }
            val cm =
                (0 until comments).joinToString("") {
                    val id = (idPrefix + it).padEnd(idLength, 'x')
                    "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"$id\" annotatedElement=\"$annotated\"><body>b</body></ownedComment>"
                }
            return doc(cs + cm)
        }

        test("comment links with long ids and many references hit the copied-characters budget") {
            val annotated = (0 until 1_000).joinToString(" ") { "C$it" }
            val xml = commentDoc(comments = 20, idLength = 1_000, annotated = annotated, classes = 1_000)
            val tight = OmgXmiReadLimits(maxCopiedChars = 100_000)
            shouldThrow<OmgXmiImportException> { import(xml = xml, limits = tight) }.message shouldContain "comment links"
        }

        test("the b1 attack shape collapses to one link per comment with short link ids") {
            val annotated = (1..2_000).joinToString(" ") { "C0" }
            val xml = commentDoc(comments = 100, idLength = 1_000, annotated = annotated)
            val result = import(xml = xml)
            val links = elements(result).filterIsInstance<UmlCommentLink>()
            links.size shouldBe 100
            links.forEach { (it.id.length <= 128 + "::link".length + 3) shouldBe true }
        }

        test("link ids stay unique when two comment ids share a 128-character prefix") {
            val prefix = "p".repeat(200)
            val xml =
                doc(
                    cls(id = "A") +
                        "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"${prefix}1\" annotatedElement=\"A\"><body>b</body></ownedComment>" +
                        "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"${prefix}2\" annotatedElement=\"A\"><body>b</body></ownedComment>",
                )
            val links = elements(import(xml = xml)).filterIsInstance<UmlCommentLink>()
            links.size shouldBe 2
            links.map { it.id }.toSet().size shouldBe 2
        }

        test("repeated references to one element give one link and keep the first-seen order") {
            val xml =
                doc(
                    cls(id = "A") + cls(id = "B") +
                        "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c\" annotatedElement=\"A B A\"><body>b</body></ownedComment>",
                )
            val links = elements(import(xml = xml)).filterIsInstance<UmlCommentLink>()
            links.map { it.annotatedElementId } shouldBe listOf("A", "B")
        }

        test("a comment with a repeated xmi:id is left out and does not multiply the links") {
            val xml =
                commentDoc(comments = 1, idLength = 5, annotated = "C0").let { _ ->
                    doc(
                        cls(id = "C0") +
                            (1..50).joinToString("") {
                                "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"same\" annotatedElement=\"C0\"><body>b$it</body></ownedComment>"
                            },
                    )
                }
            val result = import(xml = xml)
            elements(result).filterIsInstance<UmlComment>().size shouldBe 1
            elements(result).filterIsInstance<UmlCommentLink>().size shouldBe 1
            result.warnings.any { it.contains("already used by another comment") } shouldBe true
        }

        test("malformed, empty and foreign documents are refused with a clear message") {
            shouldThrow<OmgXmiImportException> { import(xml = "<a><b></a>") }.message shouldContain "not well-formed"
            shouldThrow<OmgXmiImportException> { import(xml = "") }
            shouldThrow<OmgXmiImportException> { import(xml = "<foo/>") }.message shouldContain "neither"
            shouldThrow<OmgXmiImportException> {
                import(xml = "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\"/>")
            }.message shouldContain "no uml:Model"
            shouldThrow<OmgXmiImportException> {
                import(
                    xml = "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20131001\"><uml:Model/></xmi:XMI>",
                )
            }.message shouldContain "only UML 2.5.1"
        }

        test("a duplicate xmi:id warns and the first element wins") {
            val result = import(xml = doc(cls(id = "A") + "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"A\" name=\"Other\"/>"))
            result.warnings.any { it.contains("duplicate xmi:id") } shouldBe true
        }

        test("dangling references are named") {
            val result =
                import(
                    xml =
                        doc(
                            cls(
                                id = "A",
                                extra =
                                    "<generalization xmi:type=\"uml:Generalization\" xmi:id=\"g\"><general xmi:idref=\"Nope\"/></generalization>" +
                                        "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.x\" name=\"x\"><type xmi:idref=\"Gone\"/></ownedAttribute>",
                            ) +
                                "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c\"><body>b</body><annotatedElement xmi:idref=\"Void\"/></ownedComment>",
                        ),
                )
            result.warnings.any { it.contains("'general' to 'Nope' does not resolve") } shouldBe true
            result.warnings.any { it.contains("'type' to 'Gone' does not resolve") } shouldBe true
            result.warnings.any { it.contains("'annotatedElement' to 'Void' does not resolve") } shouldBe true
            val a = elements(result).filterIsInstance<UmlClass>().single()
            a.attributes
                .single()
                .type.name shouldBe ""
        }

        test("a generalization cycle and a self generalization are imported with a warning") {
            fun gen(
                id: String,
                to: String,
            ) = "<generalization xmi:type=\"uml:Generalization\" xmi:id=\"g$id\"><general xmi:idref=\"$to\"/></generalization>"
            val result =
                import(
                    xml =
                        doc(
                            cls(id = "A", extra = gen("A", "B")) + cls(id = "B", extra = gen("B", "A")) +
                                cls(id = "C", extra = gen("C", "C")),
                        ),
                )
            elements(result).filterIsInstance<UmlGeneralization>().size shouldBe 3
            result.warnings.count { it.contains("generalization cycle") } shouldBe 2
        }

        test("a foreign prefix for xmi:type is resolved through the namespace") {
            val xml =
                "<x:XMI xmlns:x=\"http://www.omg.org/spec/XMI/20131001\" xmlns:u=\"http://www.omg.org/spec/UML/20161101\">" +
                    "<u:Model x:id=\"m\" name=\"m\"><packagedElement x:type=\"u:Class\" x:id=\"A\" name=\"A\"/></u:Model></x:XMI>"
            elements(import(xml = xml)).filterIsInstance<UmlClass>().single().name shouldBe "A"
        }

        test("a type prefix bound to another namespace is not a UML type") {
            val result =
                import(
                    xml =
                        "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20161101\" " +
                            "xmlns:evil=\"urn:evil\"><uml:Model name=\"m\"><packagedElement xmi:type=\"evil:Class\" xmi:id=\"A\" name=\"A\"/></uml:Model></xmi:XMI>",
                )
            elements(result).size shouldBe 0
            result.warnings.any { it.contains("left out") } shouldBe true
        }

        test("packages nested deeper than 256 levels are refused") {
            val open = (1..300).joinToString("") { "<packagedElement xmi:type=\"uml:Package\" xmi:id=\"p$it\" name=\"p$it\">" }
            val close = "</packagedElement>".repeat(300)
            shouldThrow<OmgXmiImportException> { import(xml = doc(open + close)) }.message shouldContain "deeper than 256"
        }

        test("warnings are capped") {
            val many =
                (1..500).joinToString("") {
                    "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"c$it\" name=\"c$it\"><ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"a$it\" name=\"a\"><type xmi:idref=\"zz$it\"/></ownedAttribute></packagedElement>"
                }
            val result = import(xml = doc(many), limits = OmgXmiReadLimits(maxWarnings = 10))
            result.warnings.size shouldBe 11
            result.warnings shouldContain "… and 490 more warning(s)"
        }

        test("the dialect sniffer reads only the head and never throws") {
            val omg = doc(cls(id = "A"))
            OmgXmiDialect.isOmgUml251(input = ByteArrayInputStream(omg.toByteArray())) shouldBe true
            val eclipse = "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.eclipse.org/uml2/5.0.0/UML\"><uml:Model/></xmi:XMI>"
            OmgXmiDialect.isOmgUml251(input = ByteArrayInputStream(eclipse.toByteArray())) shouldBe false
            OmgXmiDialect.isOmgUml251(input = ByteArrayInputStream("not xml".toByteArray())) shouldBe false
            OmgXmiDialect.isOmgUml251(
                input = ByteArrayInputStream("<?xml version=\"1.0\"?><!DOCTYPE x SYSTEM \"http://127.0.0.1:1/x\"><x/>".toByteArray()),
            ) shouldBe
                false
        }

        test("duplicate xmi:ids with many stereotype applications stay linear") {
            val n = 16000
            val body = "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"c\" name=\"c\"/>".repeat(n)
            val apps = "<q:sI base_Class=\"c\"/>".repeat(n)
            val xml =
                "<?xml version=\"1.0\"?>\n<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" " +
                    "xmlns:uml=\"http://www.omg.org/spec/UML/20161101\" xmlns:q=\"urn:q\">" +
                    "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">$body</uml:Model>$apps</xmi:XMI>"
            val start = System.nanoTime()
            import(xml = xml)
            // Quadratic behaviour took about a minute here; linear takes well under the generous bound.
            ((System.nanoTime() - start) / 1_000_000 < 20_000) shouldBe true
        }

        test("many unknown-namespace applications against many stereotypes stay linear") {
            val n = 16000
            val stereotypes =
                (1..n).joinToString("") {
                    "<packagedElement xmi:type=\"uml:Stereotype\" xmi:id=\"s$it\" name=\"S$it\"/>"
                }
            val apps = (1..n).joinToString("") { "<z:u$it base_Class=\"c\"/>" }
            val xml =
                "<?xml version=\"1.0\"?>\n<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" " +
                    "xmlns:uml=\"http://www.omg.org/spec/UML/20161101\" xmlns:z=\"urn:z\">" +
                    "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">${cls(id = "c")}</uml:Model>" +
                    "<uml:Profile xmi:type=\"uml:Profile\" xmi:id=\"pr\" name=\"pr\" URI=\"urn:pr\">$stereotypes</uml:Profile>" +
                    "$apps</xmi:XMI>"
            val start = System.nanoTime()
            import(xml = xml)
            ((System.nanoTime() - start) / 1_000_000 < 20_000) shouldBe true
        }

        test("a C1 control character in the xmi:type of a stereotype child does not reach the warnings") {
            val xml =
                "<?xml version=\"1.0\"?>\n$HEAD<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">${cls(id = "c")}</uml:Model>" +
                    "<uml:Profile xmi:type=\"uml:Profile\" xmi:id=\"pr\" name=\"pr\" URI=\"urn:pr\">" +
                    "<packagedElement xmi:type=\"uml:Stereotype\" xmi:id=\"s\" name=\"S\">" +
                    "<generalization xmi:type=\"uml:&#x9B;31mX\u202E\"/></packagedElement></uml:Profile></xmi:XMI>"
            val result = import(xml = xml)
            result.warnings.forEach { w -> w.any { it.code == 0x9B || it.code == 0x202E } shouldBe false }
        }

        // ── state machines ────────────────────────────────────────────────────────

        fun smDoc(
            body: String,
            extra: String = "",
        ) = doc(
            "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"sm\" name=\"sm\">" +
                "<region xmi:type=\"uml:Region\" xmi:id=\"sm.region\">$body</region></packagedElement>$extra",
        )

        fun vertex(
            id: String,
            inner: String = "",
        ) = "<subvertex xmi:type=\"uml:State\" xmi:id=\"$id\" name=\"$id\">$inner</subvertex>"

        fun transitionXml(
            id: String,
            from: String,
            to: String,
            inner: String = "",
        ) =
            "<transition xmi:type=\"uml:Transition\" xmi:id=\"$id\"><source xmi:idref=\"$from\"/><target xmi:idref=\"$to\"/>$inner</transition>"

        fun machineOf(result: OmgXmiImportResult) = elements(result).filterIsInstance<UmlStateMachine>().single()

        test("regions nested deeper than maxStateDepth are refused, 5000 levels with raised limits do not overflow the stack") {
            fun nested(levels: Int): String {
                val open =
                    (1..levels).joinToString("") {
                        "<subvertex xmi:type=\"uml:State\" xmi:id=\"s$it\" name=\"s\"><region xmi:type=\"uml:Region\" xmi:id=\"r$it\">"
                    }
                val close = "</region></subvertex>".repeat(levels)
                return open + close
            }
            val raised = OmgXmiReadLimits(maxDepth = 20_000, maxStateDepth = 20_000)
            shouldThrow<OmgXmiImportException> {
                import(
                    xml = smDoc(nested(300)),
                    limits = OmgXmiReadLimits(maxDepth = 5000),
                )
            }.message shouldContain
                "nested deeper than 256"
            val result = import(xml = smDoc(nested(5000)), limits = raised)
            (machineOf(result).vertices.single() as UmlState).id shouldBe "s1"
        }

        test("more states or transitions than the limits allow are refused") {
            shouldThrow<OmgXmiImportException> {
                import(xml = smDoc((1..4).joinToString("") { vertex("v$it") }), limits = OmgXmiReadLimits(maxStateVertices = 3))
            }.message shouldContain "states"
            shouldThrow<OmgXmiImportException> {
                import(
                    xml = smDoc(vertex("a") + vertex("b") + (1..4).joinToString("") { transitionXml("t$it", "a", "b") }),
                    limits = OmgXmiReadLimits(maxTransitions = 3),
                )
            }.message shouldContain "transitions"
        }

        test("50000 transitions with dangling references are left out with capped warnings in linear time") {
            val transitions =
                (1..50_000).joinToString("") {
                    "<transition xmi:type=\"uml:Transition\" xmi:id=\"t$it\"><source xmi:idref=\"x$it\"/><target xmi:idref=\"y$it\"/>" +
                        "<trigger xmi:type=\"uml:Trigger\" xmi:id=\"g$it\"><event xmi:idref=\"e$it\"/></trigger></transition>"
                }
            val start = System.nanoTime()
            val result = import(xml = smDoc(vertex("a") + transitions))
            ((System.nanoTime() - start) / 1_000_000 < 30_000) shouldBe true
            machineOf(result).transitions.size shouldBe 0
            (result.warnings.size < 300) shouldBe true
        }

        test("a signal of maximal name length behind 10000 unnamed triggers hits the copied-characters budget") {
            val longName = "S".repeat(4096)
            val extra =
                "<packagedElement xmi:type=\"uml:Signal\" xmi:id=\"sig\" name=\"$longName\"/>" +
                    "<packagedElement xmi:type=\"uml:SignalEvent\" xmi:id=\"ev\"><signal xmi:idref=\"sig\"/></packagedElement>"
            val transitions =
                (1..10_000).joinToString("") {
                    transitionXml("t$it", "a", "b", "<trigger xmi:type=\"uml:Trigger\" xmi:id=\"g$it\"><event xmi:idref=\"ev\"/></trigger>")
                }
            shouldThrow<OmgXmiImportException> { import(xml = smDoc(vertex("a") + vertex("b") + transitions, extra)) }.message shouldContain
                "characters of names copied"
        }

        test("10000 transitions on one event read the event once and stay linear") {
            val extra =
                "<packagedElement xmi:type=\"uml:Signal\" xmi:id=\"sig\" name=\"go\"/>" +
                    "<packagedElement xmi:type=\"uml:SignalEvent\" xmi:id=\"ev\" name=\"go\"><signal xmi:idref=\"sig\"/></packagedElement>"
            val transitions =
                (1..10_000).joinToString("") {
                    transitionXml("t$it", "a", "b", "<trigger xmi:type=\"uml:Trigger\" xmi:id=\"g$it\"><event xmi:idref=\"ev\"/></trigger>")
                }
            val start = System.nanoTime()
            val result = import(xml = smDoc(vertex("a") + vertex("b") + transitions, extra))
            ((System.nanoTime() - start) / 1_000_000 < 30_000) shouldBe true
            machineOf(result).transitions.size shouldBe 10_000
            machineOf(result).transitions.all { it.trigger == "go" } shouldBe true
        }

        test("duplicate state ids and a state id shared with a class are warned about, the first state wins") {
            val result = import(xml = smDoc(vertex("a") + vertex("a") + vertex("c"), cls(id = "c")))
            machineOf(result).vertices.map { it.id } shouldBe listOf("a", "c")
            result.warnings.any { "already used by another state" in it } shouldBe true
            result.warnings.any { "duplicate xmi:id 'c'" in it } shouldBe true
        }

        test("a region id equal to a state id and transitions onto the machine or a region are left out, not followed") {
            val body =
                "<subvertex xmi:type=\"uml:State\" xmi:id=\"a\" name=\"a\"><region xmi:type=\"uml:Region\" xmi:id=\"a\">${vertex(
                    "in",
                )}</region></subvertex>" +
                    transitionXml("t1", "a", "sm") + transitionXml("t2", "a", "sm.region") + transitionXml("t3", "in", "in")
            val machine = machineOf(import(xml = smDoc(body)))
            machine.transitions.map { it.id } shouldBe listOf("t3")
        }

        test("control and format characters in names and kinds do not reach the warnings") {
            val body =
                "<subvertex xmi:type=\"uml:Pseudostate\" xmi:id=\"p\" kind=\"x&#x202E;y&#x9B;\"/>" + vertex("a") +
                    "<transition xmi:type=\"uml:Transition\" xmi:id=\"t\" kind=\"in&#x202E;ternal\"><source xmi:idref=\"a\"/><target xmi:idref=\"p\"/></transition>"
            val result = import(xml = smDoc(body))
            result.warnings.forEach { w -> w.any { it.code == 0x9B || it.code == 0x202E } shouldBe false }
            (result.warnings.size > 0) shouldBe true
        }

        test("the state limits must be positive") {
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxStateVertices = 0) }
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxTransitions = 0) }
            shouldThrow<IllegalArgumentException> { OmgXmiReadLimits(maxStateDepth = -1) }
        }
    })
