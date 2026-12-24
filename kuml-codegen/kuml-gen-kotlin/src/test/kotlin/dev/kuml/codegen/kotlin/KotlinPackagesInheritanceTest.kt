package dev.kuml.codegen.kotlin

import dev.kuml.codegen.api.UnsafeGeneratedNameException
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

/** Wave F2: packages, inheritance and interface implementation in the Kotlin generator, compiled with the Kotlin compiler. */
class KotlinPackagesInheritanceTest :
    FunSpec({
        fun prop(
            name: String,
            type: String,
            refId: String? = null,
        ) = UmlProperty(
            id = "p-$name",
            name = name,
            type = UmlTypeRef(name = type, referencedId = refId),
            multiplicity = Multiplicity(lower = 1, upper = 1),
        )

        fun op(
            name: String,
            ret: String? = null,
            vararg params: Pair<String, String>,
        ) = UmlOperation(
            id = "op-$name",
            name = name,
            visibility = Visibility.PUBLIC,
            returnType = ret?.let { UmlTypeRef(name = it) },
            parameters = params.map { (n, t) -> UmlParameter(id = "pa-$n", name = n, type = UmlTypeRef(name = t)) },
        )

        fun gen(
            id: String,
            s: String,
            g: String,
        ) = UmlGeneralization(id = id, specificId = s, generalId = g)

        fun run(
            vararg elements: KumlElement,
            options: Map<String, String> = emptyMap(),
        ): Pair<File, List<File>> {
            val out = Files.createTempDirectory("kuml-kt-f2").toFile()
            val files =
                KotlinCodeGenerator().generate(
                    diagram = KumlDiagram(name = "D", elements = elements.toList()),
                    outputDir = out,
                    options = options,
                )
            return out to files
        }

        fun text(
            out: File,
            rel: String,
        ) = File(out, rel).readText()

        test("a class in a package goes to a package directory; without packages the layout stays flat") {
            val (out, files) =
                run(
                    UmlPackage(id = "p", name = "model", members = listOf(UmlClass(id = "A", name = "A"))),
                    UmlClass(id = "Top", name = "Top"),
                    options = mapOf("package" to "com.example"),
                )
            files.map { it.relativeTo(out).path }.sorted() shouldBe listOf("Top.kt", File("com/example/model/A.kt").path).sorted()
            text(out, "com/example/model/A.kt") shouldContain "package com.example.model"
            text(out, "Top.kt") shouldContain "package com.example"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("a type from another package is imported") {
            val a = UmlPackage(id = "pa", name = "a", members = listOf(UmlClass(id = "A", name = "A")))
            val b =
                UmlPackage(
                    id = "pb",
                    name = "b",
                    members = listOf(UmlClass(id = "B", name = "B", attributes = listOf(prop("a", "A", "A")))),
                )
            val (out, _) = run(a, b)
            text(out, "b/B.kt") shouldContain "import a.A"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("open parent, constructor pass-through over three levels") {
            val (out, _) =
                run(
                    UmlClass(id = "A", name = "A", attributes = listOf(prop("id", "Long"))),
                    UmlClass(id = "B", name = "B", attributes = listOf(prop("name", "String"))),
                    UmlClass(id = "C", name = "C", attributes = listOf(prop("age", "Int"))),
                    gen("g1", "B", "A"),
                    gen("g2", "C", "B"),
                )
            text(out, "A.kt") shouldContain "open class A"
            text(out, "B.kt") shouldContain "open class B("
            text(out, "B.kt") shouldContain ": A(id)"
            text(out, "C.kt") shouldContain ": B(id, name)"
            text(out, "A.kt") shouldNotContain "data class"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("abstract base with abstract and open operations, override in the child") {
            val (out, _) =
                run(
                    UmlClass(
                        id = "A",
                        name = "A",
                        isAbstract = true,
                        operations = listOf(op("a", "String").copy(isAbstract = true), op("b", "String")),
                    ),
                    UmlClass(id = "C", name = "C", operations = listOf(op("a", "String"), op("b", "String"))),
                    gen("g", "C", "A"),
                )
            text(out, "A.kt") shouldContain "open fun b()"
            text(out, "C.kt") shouldContain "override fun a()"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("interfaces: realization, generalization, interface extends and generated override stubs") {
            val (out, _) =
                run(
                    UmlInterface(id = "I1", name = "I1", operations = listOf(op("ping", "String"))),
                    UmlInterface(id = "I2", name = "I2", operations = listOf(op("pong", null, "x" to "Int"))),
                    UmlInterface(id = "Both", name = "Both"),
                    UmlClass(id = "Base", name = "Base", attributes = listOf(prop("id", "Long"))),
                    UmlClass(id = "Child", name = "Child", operations = listOf(op("ping", "String"))),
                    gen("g1", "Child", "Base"),
                    UmlInterfaceRealization(id = "r1", implementingId = "Child", interfaceId = "I1"),
                    gen("g2", "Child", "I2"),
                    gen("g3", "Both", "I1"),
                    gen("g4", "Both", "I2"),
                )
            val child = text(out, "Child.kt")
            child shouldContain ": Base(id), I2, I1"
            child shouldContain "override fun ping()"
            child shouldContain "override fun pong(x: Int)"
            text(out, "Both.kt") shouldContain "interface Both : I1, I2"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("an abstract implementer needs no stubs, its concrete child gets them") {
            val (out, _) =
                run(
                    UmlInterface(id = "I", name = "I", operations = listOf(op("run"))),
                    UmlClass(id = "A", name = "A", isAbstract = true),
                    UmlClass(id = "C", name = "C"),
                    UmlInterfaceRealization(id = "r", implementingId = "A", interfaceId = "I"),
                    gen("g", "C", "A"),
                )
            text(out, "A.kt") shouldNotContain "fun run"
            text(out, "C.kt") shouldContain "override fun run()"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("several superclasses: the first is used, the rest becomes a comment") {
            val (out, _) =
                run(
                    UmlClass(id = "A", name = "A"),
                    UmlClass(id = "B", name = "B"),
                    UmlClass(id = "C", name = "C"),
                    gen("g1", "C", "A"),
                    gen("g2", "C", "B"),
                )
            text(out, "C.kt") shouldContain ": A()"
            text(out, "C.kt") shouldContain "additional superclass B ignored"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test(
            "a class with a parent that has children stays a plain class, a leaf without constructor parameters in the parent may stay data",
        ) {
            val (out, _) =
                run(
                    UmlClass(id = "A", name = "A"),
                    UmlClass(id = "B", name = "B", attributes = listOf(prop("x", "Int"))),
                    gen("g", "B", "A"),
                )
            text(out, "B.kt") shouldContain "data class B"
            text(out, "B.kt") shouldContain ": A()"
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("an inheritance cycle does not hang and the output compiles") {
            val (out, _) =
                run(
                    UmlClass(id = "A", name = "A"),
                    UmlClass(id = "B", name = "B"),
                    gen("g1", "A", "B"),
                    gen("g2", "B", "A"),
                )
            KotlinCompileSupport.compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("path traversal through a package name is rejected") {
            listOf("../evil", "a/b", "", "a.b").forEach { bad ->
                val base = Files.createTempDirectory("kuml-kt-f2-trav").toFile()
                shouldThrow<UnsafeGeneratedNameException> {
                    KotlinCodeGenerator().generate(
                        diagram =
                            KumlDiagram(
                                name = "D",
                                elements = listOf(UmlPackage(id = "p", name = bad, members = listOf(UmlClass(id = "A", name = "A")))),
                            ),
                        outputDir = File(base, "out"),
                        options = emptyMap(),
                    )
                }
                base.walkTopDown().filter { it.isFile }.toList() shouldBe emptyList()
                base.deleteRecursively()
            }
        }

        test("two types with the same name in one package are rejected") {
            shouldThrow<UnsafeGeneratedNameException> {
                run(
                    UmlPackage(id = "p", name = "m", members = listOf(UmlClass(id = "A1", name = "A"))),
                    UmlPackage(id = "q", name = "m", members = listOf(UmlClass(id = "A2", name = "A"))),
                )
            }
        }

        test("a package cycle terminates") {
            val p = UmlPackage(id = "p", name = "p", members = listOf(UmlClass(id = "A", name = "A")))
            val (out, files) = run(p, p)
            files.size shouldBe 1
            out.deleteRecursively()
        }

        test("packages nested deeper than the limit are rejected") {
            var pkg = UmlPackage(id = "leaf", name = "x", members = listOf(UmlClass(id = "A", name = "A")))
            repeat(70) { pkg = UmlPackage(id = "n$it", name = "x", members = listOf(pkg)) }
            shouldThrow<UnsafeGeneratedNameException> { run(pkg) }
        }
    })
