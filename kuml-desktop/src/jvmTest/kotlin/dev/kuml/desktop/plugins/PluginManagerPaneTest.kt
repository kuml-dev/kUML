package dev.kuml.desktop.plugins

import dev.kuml.codegen.m2m.TransformerRegistry
import dev.kuml.desktop.i18n.Strings
import dev.kuml.plugin.loader.registry.KeyStatus
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.PluginWarningCode
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotBeBlank
import java.time.LocalDate

/**
 * V3.0.13 — Unit-Tests für Plugin-Manager-Logik.
 *
 * Kein Compose-Test-Framework nötig — die Lade-Funktionen sind `internal`
 * und direkt testbar.
 */
class PluginManagerPaneTest :
    FunSpec({

        // ── PluginEntry data class ─────────────────────────────────────────────

        test("PluginEntry speichert id, kind und description korrekt") {
            val entry = PluginEntry(id = "jpa", kind = "Transformer", description = "UML zu JPA")
            entry.id shouldBe "jpa"
            entry.kind shouldBe "Transformer"
            entry.description shouldBe "UML zu JPA"
        }

        test("PluginEntry mit leerem description ist gültig") {
            val entry = PluginEntry(id = "plain", kind = "Theme", description = "")
            entry.id shouldNotBe null
            entry.description shouldBe ""
        }

        test("PluginEntry equals und hashCode sind strukturell korrekt (data class)") {
            val a = PluginEntry(id = "id1", kind = "Theme", description = "desc")
            val b = PluginEntry(id = "id1", kind = "Theme", description = "desc")
            a shouldBe b
            a.hashCode() shouldBe b.hashCode()
        }

        // ── loadTransformers() ─────────────────────────────────────────────────

        test("loadTransformers() gibt Liste zurück — kein Crash auch wenn Registry leer") {
            // TransformerRegistry enthält im Test-Classpath evtl. keine Provider
            val transformers = loadTransformers()
            transformers shouldNotBe null
            // Liste darf leer sein — darf aber nicht null sein oder werfen
        }

        test("loadTransformers() liefert nur Einträge mit nicht-leerem id") {
            val transformers = loadTransformers()
            transformers.forEach { entry ->
                entry.id.shouldNotBeBlank()
                entry.kind shouldBe "Transformer"
            }
        }

        test("loadTransformers() registrierter Transformer erscheint in der Liste") {
            TransformerRegistry.clear()
            // Minimaler Stub-Transformer
            val stubTransformer =
                object : dev.kuml.codegen.m2m.KumlTransformer<Any, Any> {
                    override val id = "test-stub"
                    override val description = "Stub für Unit-Test"

                    override fun transform(
                        source: Any,
                        ctx: dev.kuml.codegen.m2m.TransformContext,
                    ) = dev.kuml.codegen.m2m.TransformResult.Success(
                        output = Unit,
                        trace =
                            dev.kuml.codegen.m2m
                                .TransformTrace(),
                    )
                }
            TransformerRegistry.register(stubTransformer)
            try {
                val entries = loadTransformers()
                entries.map { it.id } shouldBe listOf("test-stub")
                entries.first().description shouldBe "Stub für Unit-Test"
            } finally {
                TransformerRegistry.clear()
            }
        }

        // ── loadReverseEngines() ───────────────────────────────────────────────

        test("loadReverseEngines() gibt Liste zurück — kein Crash wenn Klasse fehlt (Reflection-Fallback)") {
            // Im Test-Classpath ist ReverseEngineRegistry evtl. nicht vorhanden →
            // die Reflection-basierte Implementierung muss gracefully emptyList() zurückgeben
            val engines = loadReverseEngines()
            engines shouldNotBe null
        }

        // ── loadThemes() ───────────────────────────────────────────────────────

        test("loadThemes() liefert Themes wenn ThemeRegistry befüllt ist") {
            ThemeRegistry.clear()
            // Stub-Provider registrieren
            ThemeRegistry.register(
                object : dev.kuml.renderer.theme.core.KumlThemeProvider {
                    override val name = "test-theme"

                    override fun theme(): dev.kuml.renderer.theme.core.KumlTheme =
                        dev.kuml.renderer.theme.core
                            .PlainTheme()
                },
            )
            try {
                val themes = loadThemes()
                themes.shouldNotBeEmpty()
                themes.first().id shouldBe "test-theme"
                themes.first().kind shouldBe "Theme"
            } finally {
                ThemeRegistry.clear()
            }
        }

        test("loadThemes() gibt leere Liste zurück wenn Registry leer") {
            ThemeRegistry.clear()
            loadThemes().shouldBeEmpty()
        }

        test("loadThemes() sortiert Themes alphabetisch (via ThemeRegistry.names())") {
            ThemeRegistry.clear()
            listOf("zebra", "alpha", "mango").forEach { name ->
                ThemeRegistry.register(
                    object : dev.kuml.renderer.theme.core.KumlThemeProvider {
                        override val name = name

                        override fun theme(): dev.kuml.renderer.theme.core.KumlTheme =
                            dev.kuml.renderer.theme.core
                                .PlainTheme()
                    },
                )
            }
            try {
                val ids = loadThemes().map { it.id }
                ids shouldBe listOf("alpha", "mango", "zebra")
            } finally {
                ThemeRegistry.clear()
            }
        }

        // ── V3.1.12: registryTabLabels() ──────────────────────────────────────────
        // V3.7.x — routed through Strings (design-review P5); signature now takes Strings.

        test("registryTabLabels(EN) contains 'Registry' as the 4th tab") {
            val tabs = registryTabLabels(Strings.EN)
            tabs shouldContain "Registry"
        }

        test("registryTabLabels(EN) has exactly 4 tabs") {
            registryTabLabels(Strings.EN).size shouldBe 4
        }

        test("registryTabLabels(EN) preserves order: Themes, Transformers, Reverse-Engines, Registry") {
            registryTabLabels(Strings.EN) shouldBe listOf("Themes", "Transformers", "Reverse-Engines", "Registry")
        }

        test("registryTabLabels(DE) uses the German 'Transformer' label but keeps the rest") {
            registryTabLabels(Strings.DE) shouldBe listOf("Themes", "Transformer", "Reverse-Engines", "Registry")
        }

        // ── warnings and key badges ──────────────────────────────────────────────

        test("every warning code has its own sentence, and DE differs from EN") {
            listOf(Strings.DE, Strings.EN).forEach { strings ->
                val texts = PluginWarningCode.entries.map { warningText(code = it, strings = strings) }
                texts.forEach { it.shouldNotBeBlank() }
                texts.distinct().size shouldBe PluginWarningCode.entries.size
            }
            PluginWarningCode.entries.forEach {
                warningText(code = it, strings = Strings.DE) shouldNotBe warningText(code = it, strings = Strings.EN)
            }
        }

        test("signingKeyBadge uses the effective status in DE and EN") {
            val today = LocalDate.of(2027, 1, 1)
            val cases =
                listOf(
                    key() to ("aktiv" to "active"),
                    key(validFrom = "2028-01-01") to ("noch nicht gültig" to "not yet valid"),
                    key(validUntil = "2026-01-01") to ("abgelaufen" to "expired"),
                    key(status = KeyStatus.REVOKED) to ("widerrufen" to "revoked"),
                    key(validFrom = "soon") to ("Datum nicht lesbar" to "unreadable date"),
                )
            cases.forEach { (key, words) ->
                signingKeyBadge(key = key, strings = Strings.DE, today = today) shouldBe "k: ${words.first}"
                signingKeyBadge(key = key, strings = Strings.EN, today = today) shouldBe "k: ${words.second}"
            }
        }

        test("signingKeyBadge neutralises the key id") {
            val badge = signingKeyBadge(key = key(keyId = "a\u001b[31m\u202eb"), strings = Strings.EN, today = LocalDate.of(2027, 1, 1))
            badge.none { it == '\u001b' || it == '\u202e' } shouldBe true
        }

        test("visibleSigningKeys puts revoked keys first and shows at most six") {
            val keys = List(8) { key(keyId = "a$it") } + key(keyId = "r", status = KeyStatus.REVOKED)

            val (shown, more) = visibleSigningKeys(keys = keys, today = LocalDate.of(2027, 1, 1))

            shown.size shouldBe 6
            shown.first().keyId shouldBe "r"
            more shouldBe 3
        }

        // ── V3.1.12: registryCardSubtitle() ──

        test("registryCardSubtitle: rated entry shows stars and rating line") {
            val entry = makeRegistryEntry(rating = 4.3, ratingCount = 12)
            val subtitle = registryCardSubtitle(entry)
            subtitle shouldContain "★"
            subtitle shouldContain "4.3/5.0"
            subtitle shouldContain "12 ratings"
        }

        test("registryCardSubtitle: unrated entry shows empty stars and 'no ratings yet'") {
            val entry = makeRegistryEntry(rating = null, ratingCount = 0)
            val subtitle = registryCardSubtitle(entry)
            subtitle shouldContain "☆☆☆☆☆"
            subtitle shouldContain "no ratings yet"
        }

        test("registryCardSubtitle: 5.0 rating with 1 rating uses singular form") {
            val entry = makeRegistryEntry(rating = 5.0, ratingCount = 1)
            val subtitle = registryCardSubtitle(entry)
            subtitle shouldContain "5.0/5.0"
            subtitle shouldContain "1 rating"
        }
    })

// ── Test helpers ──────────────────────────────────────────────────────────────

private fun key(
    keyId: String = "k",
    status: KeyStatus = KeyStatus.ACTIVE,
    validFrom: String = "2025-01-01",
    validUntil: String? = null,
) = PluginSigningKey(keyId = keyId, publicKey = "p", status = status, validFrom = validFrom, validUntil = validUntil)

private fun makeRegistryEntry(
    id: String = "dev.kuml.plugin.test",
    name: String = "Test Plugin",
    rating: Double?,
    ratingCount: Int,
    downloadCount: Long = 0,
    screenshotUrls: List<String> = emptyList(),
) = PluginRegistryEntry(
    id = id,
    category = "theme",
    name = name,
    version = "1.0.0",
    manifest = "plugins/$id/kuml-plugin.json",
    downloads = "plugins/$id/releases/",
    downloadCount = downloadCount,
    rating = rating,
    ratingCount = ratingCount,
    screenshotUrls = screenshotUrls,
)
