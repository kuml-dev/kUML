package dev.kuml.desktop.ui.menu

import dev.kuml.renderer.theme.core.KumlThemeProvider
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.ServiceLoader

/**
 * macOS does not open a Java menu with only one or two entries while `apple.laf.useScreenMenuBar=true`
 * (disabled entries count, separators do not). The native menu bar cannot be built headless, so this test
 * reads the `MenuBar { … }` block from the sources and computes the smallest possible size of every menu.
 */
class MenuMinimumEntriesTest :
    FunSpec({
        val sourceRoot =
            listOf("src/jvmMain/kotlin", "kuml-desktop/src/jvmMain/kotlin")
                .map { File(System.getProperty("user.dir"), it) }
                .first { it.isDirectory }
        val themeCount = ServiceLoader.load(KumlThemeProvider::class.java).count()

        test("every menu and submenu has at least three entries in every state") {
            val source = sourceRoot.resolve("dev/kuml/desktop/MainWindow.kt").readText()
            val menus = MenuSource(source).menus()
            // Guards the scanner itself: a parse that finds nothing must not pass.
            menus.size shouldBeGreaterThanOrEqual 11
            menus.forEach { menu ->
                withClue(menu.title) {
                    minimumEntries(nodes = menu.body, sizes = mapOf("themeNames" to themeCount)) shouldBeGreaterThanOrEqual 3
                }
            }
        }

        test("menus are declared in MainWindow.kt only") {
            val declaring =
                sourceRoot
                    .walk()
                    .filter { it.extension == "kt" }
                    .filter {
                        Regex(
                            """(?<![\w.])(MenuBar\s*[({]|J?Menu\s*\(|androidx\.compose\.ui\.window\.Menu\b\s*\()""",
                        ).containsMatchIn(MenuSource.strip(it.readText()))
                    }.map { it.name }
                    .toList()
            declaring shouldContainExactly listOf("MainWindow.kt")
        }

        test("scanner counts branches, loops and separators conservatively") {
            val menus =
                MenuSource(
                    """
                    MenuBar {
                        Menu(a) {
                            Item("x { (", onClick = { if (y) { Item(z) } })
                            Separator()
                            // Item(comment)
                            if (flag) { Item(b) }
                            if (files.isEmpty()) { Item(c) } else { files.forEach { Item(it) } }
                            others.forEach { Item(it) }
                        }
                    }
                    """,
                ).menus()
            menus.size shouldBe 1
            minimumEntries(nodes = menus.single().body, sizes = emptyMap()) shouldBe 2
        }
    })

private sealed interface Node {
    data object Entry : Node

    data class Submenu(
        val title: String,
        val body: List<Node>,
    ) : Node

    data class Branch(
        val condition: String,
        val then: List<Node>,
        val otherwise: List<Node>,
    ) : Node

    data class Loop(
        val receiver: String,
        val body: List<Node>,
    ) : Node
}

/** Smallest number of entries [nodes] can produce; [sizes] holds the known minimum size of looped collections. */
private fun minimumEntries(
    nodes: List<Node>,
    sizes: Map<String, Int>,
): Int =
    nodes.sumOf { node ->
        when (node) {
            is Node.Entry, is Node.Submenu -> 1
            is Node.Loop -> {
                val size = sizes[node.receiver.removeSuffix(".toList()")] ?: 0
                size * minimumEntries(nodes = node.body, sizes = sizes)
            }
            is Node.Branch -> {
                // In the `else` of `x.isEmpty()` the collection x has at least one element.
                val nonEmpty = node.condition.removeSuffix(".isEmpty()").takeIf { it != node.condition }
                val elseSizes = if (nonEmpty == null) sizes else sizes + (nonEmpty to 1)
                minOf(
                    minimumEntries(nodes = node.then, sizes = sizes),
                    minimumEntries(nodes = node.otherwise, sizes = elseSizes),
                )
            }
        }
    }

private class MenuSource(
    source: String,
) {
    private val code = strip(source)

    /** All menus below `MenuBar { … }`, however deeply nested. */
    fun menus(): List<Node.Submenu> {
        val start = Regex("""(?<![\w.])MenuBar\s*\{""").find(code) ?: return emptyList()
        val open = start.range.last
        return collect(parse(from = open + 1, to = closing(open)))
    }

    private fun collect(nodes: List<Node>): List<Node.Submenu> =
        nodes.flatMap { node ->
            when (node) {
                is Node.Entry -> emptyList()
                is Node.Submenu -> listOf(node) + collect(node.body)
                is Node.Branch -> collect(node.then) + collect(node.otherwise)
                is Node.Loop -> collect(node.body)
            }
        }

    private fun parse(
        from: Int,
        to: Int,
    ): List<Node> {
        val nodes = mutableListOf<Node>()
        var i = from
        while (i < to) {
            val match = TOKEN.find(input = code, startIndex = i)?.takeIf { it.range.first < to } ?: break
            i = match.range.last + 1
            val receiver = match.groups["loop"]?.value
            when {
                match.value == "{" -> i = closing(match.range.first) + 1
                receiver != null -> {
                    val end = closing(match.range.last)
                    nodes += Node.Loop(receiver = receiver, body = parse(from = match.range.last + 1, to = end))
                    i = end + 1
                }
                match.value.startsWith("if") -> {
                    val conditionEnd = closing(match.range.last)
                    val condition = code.substring(match.range.last + 1, conditionEnd).trim()
                    // A braceless `if` would make its entry look unconditional, so it is rejected.
                    val thenOpen = requireNotNull(blockAt(conditionEnd + 1)) { "if without braces in MenuBar: $condition" }
                    val thenEnd = closing(thenOpen)
                    var otherwise = emptyList<Node>()
                    i = thenEnd + 1
                    val elseMatch = ELSE.matchAt(input = code, index = i)
                    require(elseMatch != null || !BARE_ELSE.matchesAt(input = code, index = i)) {
                        "`else` without braces (or `else if`) in MenuBar: $condition"
                    }
                    if (elseMatch != null) {
                        val elseEnd = closing(elseMatch.range.last)
                        otherwise = parse(from = elseMatch.range.last + 1, to = elseEnd)
                        i = elseEnd + 1
                    }
                    nodes +=
                        Node.Branch(condition = condition, then = parse(from = thenOpen + 1, to = thenEnd), otherwise = otherwise)
                }
                else -> {
                    val argumentsEnd = closing(match.range.last)
                    val arguments = code.substring(match.range.last + 1, argumentsEnd).trim()
                    i = argumentsEnd + 1
                    val block = blockAt(i)
                    if (match.value.startsWith("Menu") && block != null) {
                        val end = closing(block)
                        nodes += Node.Submenu(title = arguments, body = parse(from = block + 1, to = end))
                        i = end + 1
                    } else if (!match.value.startsWith("Separator")) {
                        nodes += Node.Entry
                    }
                }
            }
        }
        return nodes
    }

    private fun blockAt(index: Int): Int? {
        var i = index
        while (i < code.length && code[i].isWhitespace()) i++
        return i.takeIf { it < code.length && code[it] == '{' }
    }

    private fun closing(open: Int): Int {
        val opening = code[open]
        val closing = if (opening == '{') '}' else ')'
        var depth = 0
        for (i in open until code.length) {
            if (code[i] == opening) depth++
            if (code[i] == closing && --depth == 0) return i
        }
        error("unbalanced '$opening' at offset $open")
    }

    companion object {
        private val TOKEN =
            Regex(
                """(?<loop>[\w.()]+)\.forEach\s*\{|(?<![\w.])if\s*\(|""" +
                    """(?<![\w.])(?:Item|CheckboxItem|RadioButtonItem|Menu|Separator)\(|\{""",
            )
        private val ELSE = Regex("""\s*else\s*\{""")
        private val BARE_ELSE = Regex("""\s*else\b""")

        /** Removes comments and the contents of string and char literals, so brackets in them do not count. */
        fun strip(source: String): String =
            Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'|//[^\\n]*|/\\*[\\s\\S]*?\\*/")
                .replace(input = source) { if (it.value.startsWith("/")) " " else "\"\"" }
    }
}
