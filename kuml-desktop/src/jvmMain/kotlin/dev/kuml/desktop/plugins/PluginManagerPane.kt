package dev.kuml.desktop.plugins

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import coil3.compose.AsyncImage
import dev.kuml.codegen.m2m.TransformerRegistry
import dev.kuml.desktop.AppVersion
import dev.kuml.desktop.i18n.Strings
import dev.kuml.desktop.ui.ButtonAction
import dev.kuml.desktop.ui.IconLabel
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.registry.EffectiveKeyStatus
import dev.kuml.plugin.loader.registry.PluginAssessment
import dev.kuml.plugin.loader.registry.PluginAssessor
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.PluginStatsFormat
import dev.kuml.plugin.loader.registry.PluginWarning
import dev.kuml.plugin.loader.registry.PluginWarningCode
import dev.kuml.plugin.loader.registry.PluginWarningSeverity
import dev.kuml.plugin.loader.registry.UpdateCheckResult
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.renderer.theme.core.ThemeRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.URI
import java.time.LocalDate

/**
 * V3.0.13 — Plugin-Manager-Dialog.
 *
 * Listet alle via ServiceLoader geladenen Erweiterungen auf vier Tabs:
 * - Themes (ThemeRegistry)
 * - Transformers (TransformerRegistry)
 * - Reverse-Engines (ReverseEngineRegistry, via Reflection — graceful fallback)
 * - Registry (V3.1.12) — Browse available plugins from plugins.kuml.dev, with the warnings of [PluginAssessor]
 */
@Composable
fun PluginManagerPane(
    strings: Strings,
    onClose: () -> Unit,
) {
    // Lazy update-badge fetch: fires once when the pane opens, off the UI thread.
    // On registry failure the badge stays null — silent graceful degradation.
    var updateBadge by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        updateBadge =
            withContext(Dispatchers.IO) {
                runCatching {
                    val runtimeVersion = PluginVersion.parse(AppVersion.current)
                    computeUpdateBadge(UpdateCheckService(runtimeVersion = runtimeVersion).check())
                }.getOrNull()
            }
    }

    var registry by remember { mutableStateOf<RegistryTabState>(RegistryTabState.Loading) }
    LaunchedEffect(Unit) {
        // Fetched and assessed off the UI thread. A cancellation is not caught.
        registry =
            withContext(Dispatchers.IO) {
                try {
                    registryTabState(
                        index = PluginRegistryClient().fetchIndex(),
                        runtimeVersion = PluginVersion.parseOrNull(AppVersion.current),
                        today = LocalDate.now(),
                    )
                } catch (e: PluginRegistryException) {
                    RegistryTabState.Unavailable
                }
            }
    }

    DialogWindow(
        onCloseRequest = onClose,
        title = strings.pluginManagerTitle,
        state = rememberDialogState(width = 700.dp, height = 500.dp),
    ) {
        MaterialTheme {
            Surface(Modifier.fillMaxSize()) {
                PluginManagerContent(strings = strings, updateBadge = updateBadge, registry = registry, onClose = onClose)
            }
        }
    }
}

/** What the registry tab shows. */
internal sealed interface RegistryTabState {
    data object Loading : RegistryTabState

    data object Unavailable : RegistryTabState

    class Loaded(
        val items: List<RegistryItem>,
        val skippedCount: Int,
    ) : RegistryTabState
}

/** A registry entry with its warnings, computed once after loading. */
internal class RegistryItem(
    val entry: PluginRegistryEntry,
    val assessment: PluginAssessment,
)

/** One item per plugin id: the first entry wins, as for installing. */
internal fun registryTabState(
    index: PluginRegistryIndex,
    runtimeVersion: PluginVersion?,
    today: LocalDate,
): RegistryTabState.Loaded =
    RegistryTabState.Loaded(
        items =
            index.plugins.distinctBy { it.id }.map { entry ->
                RegistryItem(
                    entry = entry,
                    assessment =
                        PluginAssessor.ofEntry(entry = entry, index = index, runtimeVersion = runtimeVersion, today = today),
                )
            },
        skippedCount = index.skippedCount,
    )

/** The dialog content, without the window, so that it can be laid out in tests. */
@Composable
internal fun PluginManagerContent(
    strings: Strings,
    updateBadge: String?,
    registry: RegistryTabState,
    initialTab: Int = 0,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = strings.pluginManagerHeadline,
                style = MaterialTheme.typography.headlineSmall,
            )
            if (updateBadge != null) {
                Surface(
                    color = MaterialTheme.colorScheme.error,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = updateBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        var selected by remember { mutableStateOf(initialTab) }
        val tabs = registryTabLabels(strings)
        PrimaryTabRow(selectedTabIndex = selected) {
            tabs.forEachIndexed { i, title ->
                Tab(
                    selected = i == selected,
                    onClick = { selected = i },
                    text = { Text(title) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // Takes the remaining height, so that a long tab cannot push the close button out of the window.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (selected) {
                0 ->
                    PluginSection(
                        items = loadThemes(),
                        emptyText = strings.pluginManagerNoThemes,
                    )
                1 ->
                    PluginSection(
                        items = loadTransformers(),
                        emptyText = strings.pluginManagerNoTransformers,
                    )
                2 ->
                    PluginSection(
                        items = loadReverseEngines(),
                        emptyText = strings.pluginManagerNoReverseEngines,
                    )
                3 -> RegistryBrowseSection(registry = registry, strings = strings)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = onClose) { IconLabel(action = ButtonAction.CLOSE, text = strings.dialogClose) }
        }
    }
}

/** Returns the ordered tab label list for the Plugin Manager. Extracted for testability. */
internal fun registryTabLabels(strings: Strings): List<String> =
    listOf(
        strings.pluginManagerTabThemes,
        strings.pluginManagerTabTransformers,
        strings.pluginManagerTabReverseEngines,
        strings.pluginManagerTabRegistry,
    )

// ── Registry Browse Tab (V3.1.12) ─────────────────────────────────────────────

@Composable
private fun RegistryBrowseSection(
    registry: RegistryTabState,
    strings: Strings,
) {
    val texts = strings.pluginWarnings
    when (registry) {
        RegistryTabState.Loading ->
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        RegistryTabState.Unavailable ->
            Column {
                MutedText(strings.pluginManagerRegistryUnreachable)
                MutedText(texts.unavailableNote)
            }
        is RegistryTabState.Loaded -> RegistryList(registry = registry, strings = strings)
    }
}

@Composable
private fun MutedText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The scrollable registry list. It can take the keyboard focus (shown by a frame) and scrolls with the arrow and
 * page keys, so that warnings further down are reachable without a mouse.
 */
@Composable
private fun RegistryList(
    registry: RegistryTabState.Loaded,
    strings: Strings,
) {
    val texts = strings.pluginWarnings
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val arrowStep = with(LocalDensity.current) { ARROW_SCROLL.toPx() }
    val frame = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent
    Box(
        Modifier
            .fillMaxSize()
            .testTag(REGISTRY_LIST_TAG)
            .border(width = 2.dp, color = frame)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val page = listState.layoutInfo.viewportSize.height * PAGE_FRACTION
                val distance =
                    when (event.key) {
                        Key.DirectionDown -> arrowStep
                        Key.DirectionUp -> -arrowStep
                        Key.PageDown -> page
                        Key.PageUp -> -page
                        else -> return@onKeyEvent false
                    }
                scope.launch { listState.scrollBy(distance) }
                true
            }.focusable(interactionSource = interaction)
            .padding(4.dp),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column {
                    MutedText(texts.disclaimer)
                    if (registry.skippedCount > 0) MutedText(texts.skipped.format(registry.skippedCount))
                    if (registry.items.any { !it.assessment.versionRangeChecked }) MutedText(texts.rangeNotChecked)
                }
            }
            if (registry.items.isEmpty()) {
                item { MutedText(strings.pluginManagerRegistryEmpty) }
            }
            items(registry.items, key = { it.entry.id }) { item ->
                RegistryEntryCard(item = item, strings = strings)
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun RegistryWarnings(
    assessment: PluginAssessment,
    strings: Strings,
) {
    val texts = strings.pluginWarnings
    for (warning in assessment.warnings) {
        val isWarning = warning.code.severity == PluginWarningSeverity.WARNING
        val color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        val format = if (isWarning) texts.warningLine else texts.noteLine
        Spacer(Modifier.height(4.dp))
        Text(
            text = format.format(warningText(code = warning.code, strings = strings)),
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
        warningDetail(warning = warning, strings = strings)?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = color)
        }
    }
}

@Composable
private fun RegistryEntryCard(
    item: RegistryItem,
    strings: Strings,
) {
    val entry = item.entry
    var expanded by remember { mutableStateOf(false) }
    var fullScreenUrl by remember { mutableStateOf<String?>(null) }
    val allReviews = entry.reviews.sortedByDescending { it.date }
    val previewReviews = allReviews.take(3)

    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp)) {
            // ── Title row ─────────────────────────────────────────────────────
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(PluginDisplayText.sanitize(raw = entry.name), style = MaterialTheme.typography.titleSmall)
                    MutedText(
                        "v${PluginDisplayText.sanitize(raw = entry.version)}  ·  ${PluginDisplayText.sanitize(raw = entry.category)}",
                    )
                }
                // Download chip
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = "${PluginStatsFormat.compactDownloads(entry.downloadCount)} ↓",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            RegistryWarnings(assessment = item.assessment, strings = strings)
            Spacer(Modifier.height(4.dp))
            // ── Stats subtitle ────────────────────────────────────────────────
            Text(
                text = registryCardSubtitle(entry),
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (entry.rating != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
            // ── Signing keys (V3.1.14) ───────────────────────────────────────
            if (entry.signingKeys.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                SigningKeysRow(entry = entry, strings = strings)
            }
            // ── Screenshot gallery (V3.1.13) ──────────────────────────────────
            ScreenshotGallery(entry = entry, onThumbnailClick = { fullScreenUrl = it })
            // ── Reviews ───────────────────────────────────────────────────────
            val displayReviews = if (expanded) allReviews else previewReviews
            if (displayReviews.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                for (review in displayReviews) {
                    val stars =
                        PluginStatsFormat.stars(
                            PluginStatsFormat.clampStars(review.rating).toDouble(),
                        )
                    // Neutralised first, then cut.
                    val author = PluginDisplayText.sanitize(raw = review.author)
                    val date = PluginDisplayText.sanitize(raw = review.date)
                    val comment = PluginStatsFormat.truncate(comment = PluginDisplayText.sanitize(raw = review.comment))
                    Text(
                        text = "$stars $author ($date): $comment",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (allReviews.size > 3) {
                    // no-icon: DISCLOSURE
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(
                            if (expanded) {
                                strings.pluginManagerShowLess
                            } else {
                                strings.pluginManagerShowAllReviews.format(allReviews.size)
                            },
                        )
                    }
                }
            }
        }
    }

    // ── Full-size screenshot overlay (V3.1.13) ─────────────────────────────────
    val url = fullScreenUrl
    if (url != null) {
        DialogWindow(
            onCloseRequest = { fullScreenUrl = null },
            title = strings.pluginManagerScreenshotTitle,
            state = rememberDialogState(width = 900.dp, height = 650.dp),
        ) {
            MaterialTheme {
                Surface(Modifier.fillMaxSize().clickable { fullScreenUrl = null }) {
                    Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = url,
                            contentDescription = "Plugin screenshot",
                            imageLoader = screenshotImageLoader(),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                            Button(
                                onClick = { fullScreenUrl = null },
                            ) { IconLabel(action = ButtonAction.CLOSE, text = strings.dialogClose) }
                        }
                    }
                }
            }
        }
    }
}

/** Eintrag für die Plugin-Liste. */
data class PluginEntry(
    val id: String,
    val kind: String,
    val description: String,
)

@Composable
private fun PluginSection(
    items: List<PluginEntry>,
    emptyText: String,
) {
    if (items.isEmpty()) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
        )
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(items, key = { it.id }) { entry ->
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.id, style = MaterialTheme.typography.titleSmall)
                        Text(entry.description, style = MaterialTheme.typography.bodySmall)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = entry.kind,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

// ── Loader-Funktionen (internal für Testbarkeit) ───────────────────────────

internal fun loadThemes(): List<PluginEntry> =
    ThemeRegistry.names().map { name -> PluginEntry(id = name, kind = "Theme", description = name) }

/**
 * Lädt alle Transformer aus dem [TransformerRegistry].
 * Verwendet `ids()` + `descriptions()` — kein `all()`-Call nötig.
 */
internal fun loadTransformers(): List<PluginEntry> =
    try {
        val descriptions = TransformerRegistry.descriptions()
        TransformerRegistry.ids().map { id ->
            PluginEntry(id = id, kind = "Transformer", description = descriptions[id] ?: id)
        }
    } catch (_: Exception) {
        emptyList()
    }

/**
 * Lädt Reverse-Engines via Reflection — graceful Fallback wenn das Modul
 * nicht auf dem Classpath liegt.
 */
internal fun loadReverseEngines(): List<PluginEntry> =
    try {
        val registryClass = Class.forName("dev.kuml.codegen.reverse.registry.ReverseEngineRegistry")
        val allMethod = registryClass.getDeclaredMethod("all")

        @Suppress("UNCHECKED_CAST")
        val engines = allMethod.invoke(null) as? List<*> ?: emptyList<Any>()
        engines.mapNotNull { e ->
            val idField = e?.javaClass?.getDeclaredField("id")?.also { it.isAccessible = true }
            val id = idField?.get(e) as? String ?: return@mapNotNull null
            PluginEntry(id = id, kind = "Reverse-Engine", description = id)
        }
    } catch (_: Exception) {
        emptyList()
    }

// ── Registry card helpers (V3.1.12, internal for testability) ─────────────────

/**
 * Composes the star + rating subtitle text for a registry entry card.
 *
 * Extracted as an `internal` pure function so it can be unit-tested headlessly
 * without a Compose test harness, following the same convention as [computeUpdateBadge].
 *
 * Examples:
 * - rated entry: `"★★★★☆  4.3/5.0 (12 ratings)"`
 * - unrated entry: `"☆☆☆☆☆  no ratings yet"`
 */
internal fun registryCardSubtitle(entry: PluginRegistryEntry): String {
    val stars = PluginStatsFormat.stars(entry.rating)
    val ratingText = PluginStatsFormat.ratingLine(rating = entry.rating, count = entry.ratingCount)
    return "$stars  $ratingText"
}

// ── Signing Keys helpers (V3.1.14, internal for testability) ─────────────────────

/**
 * `<keyId>: <status>` for [key], by its effective status: an `ACTIVE` key whose `validUntil` is in the past is
 * shown as expired, one whose `validFrom` is in the future as not yet valid.
 *
 * @param today injectable for deterministic testing.
 */
internal fun signingKeyBadge(
    key: PluginSigningKey,
    strings: Strings,
    today: LocalDate,
): String {
    val texts = strings.pluginWarnings
    val status =
        when (key.effectiveStatus(today)) {
            EffectiveKeyStatus.ACTIVE -> texts.keyActive
            EffectiveKeyStatus.NOT_YET_VALID -> texts.keyNotYetValid
            EffectiveKeyStatus.EXPIRED -> texts.keyExpired
            EffectiveKeyStatus.REVOKED -> texts.keyRevoked
            EffectiveKeyStatus.UNREADABLE_DATE -> texts.keyUnreadableDate
        }
    return "${PluginDisplayText.sanitize(raw = key.keyId)}: $status"
}

/** At most [MAX_KEY_BADGES] keys, revoked ones first, and the number of keys left out. */
internal fun visibleSigningKeys(
    keys: List<PluginSigningKey>,
    today: LocalDate,
): Pair<List<PluginSigningKey>, Int> {
    val sorted = keys.sortedBy { if (it.effectiveStatus(today) == EffectiveKeyStatus.REVOKED) 0 else 1 }
    return sorted.take(MAX_KEY_BADGES) to maxOf(0, sorted.size - MAX_KEY_BADGES)
}

/** The sentence for [code] in the language of [strings]. */
internal fun warningText(
    code: PluginWarningCode,
    strings: Strings,
): String {
    val texts = strings.pluginWarnings
    return when (code) {
        PluginWarningCode.LOCAL_NOT_LOADABLE -> texts.localNotLoadable
        PluginWarningCode.LOCAL_INCOMPATIBLE -> texts.localIncompatible
        PluginWarningCode.SIGNATURE_NOT_VERIFIED -> texts.signatureNotVerified
        PluginWarningCode.SIGNATURE_CHECK_SKIPPED -> texts.signatureCheckSkipped
        PluginWarningCode.SIGNATURE_NOT_CHECKED -> texts.signatureNotChecked
        PluginWarningCode.REGISTRY_DUPLICATE_ID -> texts.duplicateId
        PluginWarningCode.REGISTRY_ENTRY_PARTLY_UNREADABLE -> texts.entryPartlyUnreadable
        PluginWarningCode.REGISTRY_NO_SIGNING_KEY -> texts.noSigningKey
        PluginWarningCode.REGISTRY_NO_USABLE_KEY -> texts.noUsableKey
        PluginWarningCode.REGISTRY_NO_COMPATIBLE_RELEASE -> texts.noCompatibleRelease
        PluginWarningCode.REGISTRY_VERSION_NOT_LISTED -> texts.versionNotListed
        PluginWarningCode.REGISTRY_VERSION_AMBIGUOUS -> texts.versionAmbiguous
        PluginWarningCode.REGISTRY_HASH_DIFFERS -> texts.hashDiffers
        PluginWarningCode.REGISTRY_KEY_REVOKED -> texts.keyRevokedNote
        PluginWarningCode.REGISTRY_NO_RELEASE -> texts.noRelease
    }
}

/** The (English) detail line, only where it says more than the sentence. */
internal fun warningDetail(
    warning: PluginWarning,
    strings: Strings,
): String? {
    val shown =
        warning.code == PluginWarningCode.REGISTRY_NO_COMPATIBLE_RELEASE ||
            warning.code == PluginWarningCode.REGISTRY_DUPLICATE_ID
    return warning.detail?.takeIf { shown }?.let { strings.pluginWarnings.detail.format(it) }
}

/** One badge per signing key of [entry], wrapping onto further lines. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SigningKeysRow(
    entry: PluginRegistryEntry,
    strings: Strings,
) {
    val today = remember { LocalDate.now() }
    val (keys, more) = visibleSigningKeys(keys = entry.signingKeys, today = today)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (key in keys) {
            KeyBadge(signingKeyBadge(key = key, strings = strings, today = today))
        }
        if (more > 0) KeyBadge("+$more")
    }
}

@Composable
private fun KeyBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ── Screenshot Gallery helpers (V3.1.13, internal for testability) ─────────────

internal const val REGISTRY_LIST_TAG = "plugin-registry-list"
private const val MAX_KEY_BADGES = 6
private const val PAGE_FRACTION = 0.9f
private val ARROW_SCROLL = 48.dp

internal const val SCREENSHOT_BASE_URL = "https://plugins.kuml.dev"
internal const val MAX_GALLERY_THUMBS = 3

/** Returns up to [MAX_GALLERY_THUMBS] screenshot URLs for the gallery row. Empty list → no gallery. */
internal fun galleryThumbnails(entry: PluginRegistryEntry): List<String> = entry.screenshotUrls.take(MAX_GALLERY_THUMBS)

/**
 * Validates that [url] is safe to fetch as a screenshot image.
 *
 * Blocks:
 * - Non-http/https schemes (ftp, file, data, etc.)
 * - RFC 1918 private ranges: 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16
 * - Loopback: 127.0.0.0/8 (IPv4), ::1 (IPv6)
 * - Link-local: 169.254.0.0/16 (IPv4), fe80::/10 (IPv6)
 * - Any other special-purpose address reported by the JVM
 *
 * Returns `true` if the URL is safe, `false` otherwise.
 * DNS resolution is performed to catch hostname-based SSRF attempts.
 */
internal fun validateScreenshotUrl(
    url: String,
    resolveHost: (String) -> InetAddress? = ::defaultResolveHost,
): Boolean {
    val uri =
        runCatching { URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "http" && scheme != "https") return false
    val host = uri.host ?: return false
    val addr =
        resolveHost(host) ?: return false
    if (addr.isLoopbackAddress) return false
    if (addr.isSiteLocalAddress) return false
    if (addr.isLinkLocalAddress) return false
    if (addr.isAnyLocalAddress) return false
    if (addr.isMulticastAddress) return false
    // Additional explicit range checks for completeness
    val raw = addr.address
    if (raw != null && raw.size == 4) {
        val b0 = raw[0].toInt() and 0xFF
        val b1 = raw[1].toInt() and 0xFF
        // 10.0.0.0/8
        if (b0 == 10) return false
        // 172.16.0.0/12
        if (b0 == 172 && b1 in 16..31) return false
        // 192.168.0.0/16
        if (b0 == 192 && b1 == 168) return false
        // 169.254.0.0/16 (link-local — belt-and-suspenders)
        if (b0 == 169 && b1 == 254) return false
    }
    return true
}

/**
 * Default host resolver: performs a real DNS lookup via [InetAddress.getByName].
 *
 * Factored out so [validateScreenshotUrl] / [screenshotAbsoluteUrl] can be tested
 * deterministically with an injected resolver, without depending on live DNS
 * (which is unavailable in sandboxed CI environments).
 */
private fun defaultResolveHost(host: String): InetAddress? = runCatching { InetAddress.getByName(host) }.getOrNull()

/** Resolves a possibly-relative screenshot path against [SCREENSHOT_BASE_URL].
 *
 * Returns `null` if the resolved URL fails SSRF validation (see [validateScreenshotUrl]).
 */
internal fun screenshotAbsoluteUrl(
    raw: String,
    resolveHost: (String) -> InetAddress? = ::defaultResolveHost,
): String? {
    val resolved =
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            raw
        } else {
            "$SCREENSHOT_BASE_URL/${raw.removePrefix("/")}"
        }
    return if (validateScreenshotUrl(url = resolved, resolveHost = resolveHost)) resolved else null
}

@Composable
private fun ScreenshotGallery(
    entry: PluginRegistryEntry,
    onThumbnailClick: (String) -> Unit,
) {
    val thumbs = galleryThumbnails(entry)
    if (thumbs.isEmpty()) return

    Spacer(Modifier.height(6.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(thumbs) { raw ->
            val url = screenshotAbsoluteUrl(raw = raw) ?: return@items
            Box(
                modifier =
                    Modifier
                        .size(width = 200.dp, height = 150.dp)
                        .clip(MaterialTheme.shapes.small),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxSize(),
                ) {}
                AsyncImage(
                    model = url,
                    contentDescription = "Plugin screenshot",
                    imageLoader = screenshotImageLoader(),
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clickable { onThumbnailClick(url) },
                )
            }
        }
    }
}

// ── Update-Badge (V3.1.11) ────────────────────────────────────────────────────

/**
 * Computes the label text for the update-count badge in the Plugin Manager header.
 *
 * Returns a non-null string only when the registry was reachable AND there is at
 * least one plugin with a newer version — callers show the badge when non-null.
 *
 * This is a pure, side-effect-free function so it can be unit-tested headlessly
 * without a Compose test harness.
 */
internal fun computeUpdateBadge(result: UpdateCheckResult): String? {
    if (!result.registryReachable || result.updateCount == 0) return null
    val count = result.updateCount
    return "$count update${if (count == 1) "" else "s"}"
}
