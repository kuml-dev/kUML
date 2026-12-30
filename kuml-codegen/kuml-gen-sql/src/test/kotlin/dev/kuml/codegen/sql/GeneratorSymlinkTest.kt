package dev.kuml.codegen.sql

import dev.kuml.codegen.api.ErmCodeGenerator
import dev.kuml.codegen.api.KumlCodeGenerator
import dev.kuml.codegen.api.UnsafeGeneratedNameException
import dev.kuml.core.model.KumlDiagram
import dev.kuml.erm.dsl.ermModel
import dev.kuml.erm.model.ErmDataType
import dev.kuml.erm.model.ErmModel
import dev.kuml.uml.UmlClass
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class GeneratorSymlinkTest :
    FunSpec({
        val posix = !System.getProperty("os.name").startsWith("Windows")
        lateinit var root: File
        lateinit var out: File

        val model = ermModel(name = "M") { entity(name = "users") { id(name = "id", type = ErmDataType.Integer(64)) } }

        beforeEach {
            root = Files.createTempDirectory("kuml-sql-link").toFile()
            out = File(root, "gen").apply { mkdirs() }
        }
        afterEach { root.deleteRecursively() }

        fun link(
            name: String,
            target: File,
        ) = Files.createSymbolicLink(File(out, name).toPath(), target.toPath())

        test("a dangling link as target file is refused").config(enabled = posix) {
            val outside = File(root, "outside.sql")
            link(name = "schema.sql", target = outside)
            link(name = "V1__init.sql", target = outside)

            shouldThrow<UnsafeGeneratedNameException> {
                ErmSqlDdlGenerator().generate(
                    model = model,
                    outputDir = out,
                    options = emptyMap(),
                )
            }
            shouldThrow<UnsafeGeneratedNameException> {
                ErmFlywayBaselineGenerator().generate(
                    model = model,
                    outputDir = out,
                    options = emptyMap(),
                )
            }
            outside.exists() shouldBe false
        }

        val diagram = KumlDiagram(name = "D", elements = listOf(UmlClass(id = "u", name = "User")))

        // Both baseline generators, each with its real delegate unless one is given.
        val baselines: List<Pair<String, (((File) -> Unit)?) -> Unit>> =
            listOf(
                "UML" to { inScratch ->
                    val real = SqlDdlGenerator()
                    val delegate =
                        object : KumlCodeGenerator by real {
                            override fun generate(
                                diagram: KumlDiagram,
                                outputDir: File,
                                options: Map<String, String>,
                            ): List<File> =
                                real
                                    .generate(
                                        diagram = diagram,
                                        outputDir = outputDir,
                                        options = options,
                                    ).also { inScratch?.invoke(outputDir) }
                        }
                    FlywayBaselineGenerator(delegate = delegate).generate(diagram = diagram, outputDir = out, options = emptyMap())
                },
                "ERM" to { inScratch ->
                    val real = ErmSqlDdlGenerator()
                    val delegate =
                        object : ErmCodeGenerator by real {
                            override fun generate(
                                model: ErmModel,
                                outputDir: File,
                                options: Map<String, String>,
                            ): List<File> =
                                real.generate(model = model, outputDir = outputDir, options = options).also { inScratch?.invoke(outputDir) }
                        }
                    ErmFlywayBaselineGenerator(delegate = delegate).generate(model = model, outputDir = out, options = emptyMap())
                },
            )

        fun victim(): File =
            File(root, "victim").apply {
                File(this, "sub").mkdirs()
                File(this, "kept.txt").writeText("x")
            }

        fun assertIntact(victim: File) {
            File(victim, "kept.txt").readText() shouldBe "x"
            File(victim, "sub").isDirectory shouldBe true
        }

        baselines.forEach { (name, generate) ->
            test("$name baseline leaves an existing scratch directory with an inner link alone").config(enabled = posix) {
                val victim = victim()
                val scratch = File(out, ".flyway-baseline-scratch").apply { mkdirs() }
                val inner = Files.createSymbolicLink(File(scratch, "x").toPath(), Path.of("../../victim"))

                generate(null)

                assertIntact(victim)
                Files.isSymbolicLink(inner) shouldBe true
                out.list().orEmpty().sorted() shouldBe listOf(".flyway-baseline-scratch", "V1__init.sql")
            }

            test("$name baseline ignores a linked scratch directory").config(enabled = posix) {
                val victim = victim()
                link(name = ".flyway-baseline-scratch", target = victim)

                generate(null)

                assertIntact(victim)
                victim.list().orEmpty().sorted() shouldBe listOf("kept.txt", "sub")
            }

            test("$name baseline removes its scratch directory without following links").config(enabled = posix) {
                val victim = victim()
                var used: File? = null

                generate { scratch ->
                    used = scratch
                    Files.createSymbolicLink(File(scratch, "x").toPath(), victim.toPath())
                }

                assertIntact(victim)
                used!!.exists() shouldBe false
            }

            test("$name baseline removes its scratch directory when the delegate fails").config(enabled = posix) {
                var used: File? = null

                shouldThrow<IllegalStateException> {
                    generate { scratch ->
                        used = scratch
                        error("delegate failed")
                    }
                }

                used!!.exists() shouldBe false
                out.list().orEmpty().toList() shouldBe emptyList()
            }
        }
    })
