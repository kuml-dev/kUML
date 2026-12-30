package dev.kuml.plugin.loader.install

import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.support.LockHolder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class PluginInstallStoreTest :
    FunSpec({
        lateinit var dir: File

        beforeEach { dir = Files.createTempDirectory("kuml-record-test").toFile() }
        afterEach {
            dir.setWritable(true)
            dir.deleteRecursively()
        }

        fun store(timeout: Long = 10_000) = PluginInstallStore(dir = dir.toPath(), lockTimeoutMillis = timeout)

        fun file() = File(dir, PluginInstallStore.FILE_NAME)

        fun record(
            name: String = "a.jar",
            sha256: String = "0".repeat(64),
            permissions: List<String> = emptyList(),
        ) = PluginInstallRecord(
            id = "id",
            version = "1.0.0",
            fileName = name,
            sha256 = sha256,
            source = PluginInstallSource.FILE,
            origin = name,
            signature = PluginSignatureState.VERIFIED,
            declaredPermissions = permissions,
            installedAt = "2026-01-01T00:00:00Z",
        )

        test("records round trip; a missing file means none") {
            store().records().shouldBeEmpty()
            val records = listOf(record(), record(name = "b.jar", permissions = listOf("fs.read")))
            store().update { write(records) }
            store().records() shouldBe records
            file().readText() shouldContain "\"schemaVersion\": 1"
            file().readText() shouldContain "\"declaredPermissions\""
        }

        test("unusable content is reported without absolute paths") {
            val good = """{"schemaVersion":1,"plugins":[]}"""
            val entry =
                """{"id":"i","version":"1","fileName":"%s","sha256":"%s","source":"file","origin":"o",""" +
                    """"signature":"verified","installedAt":"t"}"""

            fun with(
                name: String,
                sha: String,
            ) = """{"schemaVersion":1,"plugins":[${entry.format(name, sha)}]}"""

            val cases =
                listOf(
                    "not json",
                    good.dropLast(3),
                    "",
                    "[]",
                    """{"plugins":[]}""",
                    """{"schemaVersion":0,"plugins":[]}""",
                    """{"schemaVersion":1}""",
                    with("a.jar", "A".repeat(64)),
                    with("a.jar", "0".repeat(63)),
                    with("x/a.jar", "0".repeat(64)),
                    with("x\\\\a.jar", "0".repeat(64)),
                    with("a.zip", "0".repeat(64)),
                    with("", "0".repeat(64)),
                    good + " ".repeat(8 * 1024 * 1024),
                    "[".repeat(100_000),
                )
            cases.forEach { content ->
                file().writeText(content)
                val e = shouldThrow<PluginInstallRecordException> { store().records() }
                e.message.orEmpty() shouldContain "installed-plugins.json cannot be used"
                e.message.orEmpty() shouldNotContain dir.name
            }
            file().writeText("""{"schemaVersion":2,"somethingElse":true}""")
            shouldThrow<PluginInstallRecordException> { store().records() }.message.orEmpty() shouldContain "newer kUML"
        }

        test("a directory or a dangling symlink in place of the file is unusable") {
            file().mkdirs()
            shouldThrow<PluginInstallRecordException> { store().records() }
            file().delete()
            val linked = runCatching { Files.createSymbolicLink(file().toPath(), File(dir, "gone").toPath()) }.isSuccess
            if (linked) shouldThrow<PluginInstallRecordException> { store().records() }
        }

        test("a failing write keeps the old file and leaves no temporary file") {
            store().update { write(listOf(record())) }
            val before = file().readBytes()
            shouldThrow<IOException> { store().update { write(listOf(record(permissions = listOf("p".repeat(9 * 1024 * 1024))))) } }
            shouldThrow<IOException> { store().update { write(listOf(record(name = "a\\b.jar"))) } }
            file().readBytes() shouldBe before
            if (dir.setWritable(false) && !dir.canWrite()) {
                shouldThrow<IOException> { store().update { write(emptyList()) } }
                file().readBytes() shouldBe before
            }
            dir.setWritable(true)
            dir.list()!!.sorted() shouldBe listOf(".installed-plugins.lock", PluginInstallStore.FILE_NAME)
        }

        test("the record has the permissions of a normal new file") {
            store().update { write(listOf(record())) }
            if (Files.getFileStore(dir.toPath()).supportsFileAttributeView("posix")) {
                val reference = File.createTempFile("ref", ".tmp", dir)
                PosixFilePermissions.toString(Files.getPosixFilePermissions(file().toPath())) shouldBe
                    PosixFilePermissions.toString(Files.getPosixFilePermissions(reference.toPath()))
            }
        }

        test("concurrent updates lose no entry") {
            val threads =
                (1..8).map { n ->
                    thread { store(timeout = 60_000).update { write(records() + record(name = "p$n.jar")) } }
                }
            threads.forEach { it.join() }
            store().records() shouldHaveSize 8
        }

        test("update is not reentrant and times out instead of dropping the lock") {
            store().update {
                shouldThrow<IOException> { store(timeout = 200).update { write(emptyList()) } }
                    .message
                    .orEmpty() shouldContain "another kuml process"
            }
            store(timeout = 200).update { write(emptyList()) }
        }

        test("the lock of another process is respected and released when it dies") {
            val java = File(System.getProperty("java.home"), "bin/java").absolutePath
            val process =
                ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), LockHolder::class.java.name, dir.absolutePath)
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start()
            try {
                process.inputStream.bufferedReader().readLine() shouldBe "locked"
                shouldThrow<IOException> { store(timeout = 500).update { write(emptyList()) } }
                    .message
                    .orEmpty() shouldContain "another kuml process is changing the plugins"
                process.destroyForcibly()
                process.waitFor(60, TimeUnit.SECONDS) shouldBe true
                store(timeout = 30_000).update { write(listOf(record())) }
                store().records() shouldHaveSize 1
            } finally {
                process.destroyForcibly()
            }
        }

        test("refusal names why a recorded JAR cannot be read, and does not read an unrecorded one") {
            val dir = Files.createTempDirectory("kuml-refusal-test").toFile()
            try {
                val jar = File(dir, "p.jar")
                RandomAccessFile(jar, "rw").use { it.setLength(128L * 1024 * 1024 + 1) }
                val store = PluginInstallStore(dir = dir.toPath())

                store.refusal(jar = jar, pluginId = "p")?.reason shouldBe PluginLoadFailureReason.NOT_RECORDED

                store.update {
                    write(
                        listOf(
                            PluginInstallRecord(
                                id = "p",
                                version = "1.0.0",
                                fileName = jar.name,
                                sha256 = "0".repeat(64),
                                source = PluginInstallSource.FILE,
                                origin = jar.name,
                                signature = PluginSignatureState.NOT_CHECKED,
                                declaredPermissions = emptyList(),
                                installedAt = "2026-01-01T00:00:00Z",
                            ),
                        ),
                    )
                }
                val refusal = store.refusal(jar = jar, pluginId = "p")

                refusal?.reason shouldBe PluginLoadFailureReason.UNREADABLE_JAR
                refusal?.message shouldBe "cannot use the JAR: it is larger than 128 MiB"
            } finally {
                dir.deleteRecursively()
            }
        }
    })
