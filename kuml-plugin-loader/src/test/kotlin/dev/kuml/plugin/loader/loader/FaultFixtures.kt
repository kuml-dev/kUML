package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlThemeProvider
import java.util.ServiceLoader
import java.util.concurrent.atomic.AtomicInteger

// Fixture plugins. They are on the test classpath, so a JAR that only holds a manifest finds them through the
// parent class loader. Each class with a failing static initializer is used by exactly one test.

const val FIXTURE_THEME = "wave-a2-theme"

open class FixturePlugin : KumlPlugin {
    override val descriptor: PluginDescriptor get() = error("not used")
}

class GoodPlugin : FixturePlugin()

class CountingPlugin : FixturePlugin() {
    init {
        count.incrementAndGet()
    }

    companion object {
        val count = AtomicInteger()
    }
}

class ThrowingConstructorPlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw IllegalStateException("boom")
    }
}

class EscapeMessagePlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw IllegalStateException("\u001b[2Jsecret-text")
    }
}

class HostileMessageException : RuntimeException() {
    override val message: String get() = throw IllegalStateException("getMessage must not be called")

    override fun toString(): String = throw IllegalStateException("toString must not be called")
}

class HostileExceptionPlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw HostileMessageException()
    }
}

class StaticInitExceptionPlugin : FixturePlugin() {
    companion object {
        init {
            if (descriptorFails()) throw IllegalStateException("static")
        }
    }
}

class OomConstructorPlugin : FixturePlugin() {
    init {
        if (descriptorFails()) throw OutOfMemoryError("fixture-oom-constructor")
    }
}

class OomStaticInitPlugin : FixturePlugin() {
    companion object {
        init {
            if (descriptorFails()) throw OutOfMemoryError("fixture-oom-static")
        }
    }
}

class OomStaticInitForLoadJarPlugin : FixturePlugin() {
    companion object {
        init {
            if (descriptorFails()) throw OutOfMemoryError("fixture-oom-static-jar")
        }
    }
}

class NotAPlugin

class FixtureThemePlugin :
    FixturePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> {
        val base =
            ServiceLoader
                .load(KumlThemeProvider::class.java)
                .first()
                .theme()
        return listOf(base.copy(name = FIXTURE_THEME))
    }
}

class ThrowingThemesPlugin :
    FixturePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> = throw IllegalStateException("themes")
}

private fun descriptorFails(): Boolean = true
