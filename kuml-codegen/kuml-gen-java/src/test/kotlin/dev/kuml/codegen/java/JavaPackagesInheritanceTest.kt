package dev.kuml.codegen.java

import dev.kuml.codegen.api.UnsafeGeneratedNameException
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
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
import javax.tools.ToolProvider

/** Wave F2: classifiers in packages, inheritance and realization in the Java generator, compiled with javac. */
class JavaPackagesInheritanceTest :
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
            visibility: Visibility = Visibility.PUBLIC,
            vararg params: Pair<String, String>,
        ) = UmlOperation(
            id = "op-$name",
            name = name,
            visibility = visibility,
            returnType = ret?.let { UmlTypeRef(name = it) },
            parameters =
                params.map { (n, t) ->
                    UmlParameter(id = "pa-$n", name = n, type = UmlTypeRef(name = t), direction = ParameterDirection.IN)
                },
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
            val out = Files.createTempDirectory("kuml-java-f2").toFile()
            val files =
                JavaCodeGenerator().generate(
                    diagram = KumlDiagram(name = "D", elements = elements.toList()),
                    outputDir = out,
                    options = options,
                )
            return out to files
        }

        /** Compiles every `.java` file below [dir] with the JDK compiler and returns the error messages. */
        fun compileErrors(dir: File): List<String> {
            val compiler =
                checkNotNull(ToolProvider.getSystemJavaCompiler()) { "JDK compiler not available: run the tests on a JDK, not a JRE" }
            val sources =
                dir
                    .walkTopDown()
                    .filter { it.extension == "java" }
                    .map { it.absolutePath }
                    .toList()
            val classes = File(dir, "classes").apply { mkdirs() }
            val diag = javax.tools.DiagnosticCollector<javax.tools.JavaFileObject>()
            val fm = compiler.getStandardFileManager(diag, null, null)
            val ok =
                compiler
                    .getTask(null, fm, diag, listOf("-d", classes.absolutePath), null, fm.getJavaFileObjectsFromStrings(sources))
                    .call()
            fm.close()
            val errors = diag.diagnostics.filter { it.kind == javax.tools.Diagnostic.Kind.ERROR }.map { it.toString() }
            if (!ok && errors.isEmpty()) return listOf("compilation failed")
            return errors
        }

        fun text(
            out: File,
            rel: String,
        ) = File(out, rel).readText()

        test("a class in a package is written to its package directory with a package line") {
            val pkg = UmlPackage(id = "p", name = "model", members = listOf(UmlClass(id = "A", name = "A")))
            val (out, files) = run(pkg, options = mapOf("package" to "com.example"))
            files.map { it.relativeTo(out).path } shouldBe listOf(File("com/example/model/A.java").path)
            text(out, "com/example/model/A.java") shouldContain "package com.example.model;"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("nested packages, interface, enum and data type all land in their directories") {
            val inner =
                UmlPackage(
                    id = "in",
                    name = "inner",
                    members =
                        listOf(
                            UmlInterface(id = "I", name = "I"),
                            UmlEnumeration(id = "E", name = "E", literals = listOf(UmlEnumerationLiteral(id = "l", name = "ONE"))),
                            UmlDataType(id = "D", name = "D"),
                        ),
                )
            val (out, files) = run(UmlPackage(id = "o", name = "outer", members = listOf(inner)))
            files.map { it.relativeTo(out).path }.sorted() shouldBe
                listOf("D", "E", "I").map { File("outer/inner/$it.java").path }
            compileErrors(out) shouldBe emptyList()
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
            text(out, "b/B.java") shouldContain "import a.A;"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("extends, implements and interface extends compile") {
            val (out, _) =
                run(
                    UmlPackage(
                        id = "p",
                        name = "m",
                        members =
                            listOf(
                                UmlInterface(id = "I1", name = "I1", operations = listOf(op("ping", "String"))),
                                UmlInterface(
                                    id = "I2",
                                    name = "I2",
                                    operations = listOf(op("pong", null, Visibility.PUBLIC, "x" to "int")),
                                ),
                                UmlClass(id = "Base", name = "Base", attributes = listOf(prop("id", "Long"))),
                                UmlClass(id = "Child", name = "Child", attributes = listOf(prop("name", "String"))),
                            ),
                    ),
                    UmlInterface(id = "Both", name = "Both"),
                    gen("g1", "Child", "Base"),
                    gen("g2", "Child", "I1"),
                    UmlInterfaceRealization(id = "r1", implementingId = "Child", interfaceId = "I2"),
                    gen("g3", "Both", "I1"),
                    gen("g4", "Both", "I2"),
                )
            val child = text(out, "m/Child.java")
            child shouldContain "public class Child extends Base implements I1, I2 {"
            child shouldContain "public String ping()"
            child shouldContain "public void pong(int x)"
            text(out, "Both.java") shouldContain "public interface Both extends I1, I2 {"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("a class operation that implements an interface operation is forced to public") {
            val (out, _) =
                run(
                    UmlInterface(id = "I", name = "I", operations = listOf(op("run"))),
                    UmlClass(id = "C", name = "C", operations = listOf(op("run", visibility = Visibility.UNSPECIFIED))),
                    UmlInterfaceRealization(id = "r", implementingId = "C", interfaceId = "I"),
                )
            text(out, "C.java") shouldContain "public void run()"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("an abstract class needs no stubs; its concrete child gets them") {
            val (out, _) =
                run(
                    UmlInterface(id = "I", name = "I", operations = listOf(op("run"))),
                    UmlClass(id = "A", name = "A", isAbstract = true),
                    UmlClass(id = "C", name = "C"),
                    UmlInterfaceRealization(id = "r", implementingId = "A", interfaceId = "I"),
                    gen("g", "C", "A"),
                )
            text(out, "A.java") shouldNotContain "run()"
            text(out, "C.java") shouldContain "public void run()"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("records implement interfaces but cannot extend") {
            val (out, _) =
                run(
                    UmlInterface(id = "I", name = "I", operations = listOf(op("run"))),
                    UmlClass(id = "B", name = "B", attributes = listOf(prop("id", "Long"))),
                    UmlClass(id = "R", name = "R", attributes = listOf(prop("x", "String"))),
                    gen("g", "R", "B"),
                    gen("g2", "R", "I"),
                    options = mapOf("java-style" to "records"),
                )
            val r = text(out, "R.java")
            r shouldContain "public record R(String x) implements I {"
            r shouldNotContain "extends"
            r shouldContain "additional superclass B ignored"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("lombok child calls super in equals and toString") {
            val (out, _) =
                run(
                    UmlClass(id = "B", name = "B"),
                    UmlClass(id = "C", name = "C"),
                    gen("g", "C", "B"),
                    options = mapOf("java-style" to "lombok"),
                )
            text(out, "C.java") shouldContain "@lombok.EqualsAndHashCode(callSuper = true)"
            out.deleteRecursively()
        }

        test("several superclasses: first wins, the rest is a comment") {
            val (out, _) =
                run(
                    UmlClass(id = "A", name = "A"),
                    UmlClass(id = "B", name = "B"),
                    UmlClass(id = "C", name = "C"),
                    gen("g1", "C", "A"),
                    gen("g2", "C", "B"),
                )
            val c = text(out, "C.java")
            c shouldContain "extends A {"
            c shouldContain "additional superclass B ignored"
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("an inheritance cycle does not hang and still compiles") {
            val (out, _) =
                run(
                    UmlClass(id = "A", name = "A"),
                    UmlClass(id = "B", name = "B"),
                    gen("g1", "A", "B"),
                    gen("g2", "B", "A"),
                )
            compileErrors(out) shouldBe emptyList()
            out.deleteRecursively()
        }

        test("path traversal through a package name is rejected") {
            listOf("../evil", "a/b", "", "a.b").forEach { bad ->
                val base = Files.createTempDirectory("kuml-java-f2-trav").toFile()
                shouldThrow<UnsafeGeneratedNameException> {
                    JavaCodeGenerator().generate(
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

        test("two types with the same name in one package are rejected instead of overwritten") {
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
