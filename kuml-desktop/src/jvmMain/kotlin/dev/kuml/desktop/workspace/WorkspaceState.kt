package dev.kuml.desktop.workspace

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kuml.desktop.i18n.Strings
import dev.kuml.desktop.preview.UiViewState
import dev.kuml.desktop.render.DesktopRenderPipeline
import dev.kuml.desktop.render.DesktopRenderResult
import dev.kuml.markdown.CodeBlockExtractor
import dev.kuml.workspace.FrontmatterWriter
import dev.kuml.workspace.OkfDeleteResult
import dev.kuml.workspace.OkfDocument
import dev.kuml.workspace.OkfDocumentParser
import dev.kuml.workspace.OkfDocumentWriter
import dev.kuml.workspace.OkfFinding
import dev.kuml.workspace.OkfSaveGate
import dev.kuml.workspace.OkfValidator
import dev.kuml.workspace.OkfWorkspace
import dev.kuml.workspace.OkfWriteResult
import dev.kuml.workspace.WorkspaceDocumentResolver
import dev.kuml.workspace.WorkspaceGraphIndex
import dev.kuml.workspace.WorkspaceScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Content revision shared by the UI model and the MCP workspace tools: the first 16 hex characters
 * of SHA-256 over the UTF-8 bytes. A new [MessageDigest] per call keeps it thread safe.
 */
internal object DocumentRevision {
    fun of(text: String): String = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)))

    /** Same value as [of] for the file's UTF-8 content, computed from a stream (no String copy). */
    fun ofFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val chunk = ByteArray(8192)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                digest.update(chunk, 0, n)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }.take(16)
}

/** Outcome of an MCP-initiated write ([WorkspaceState.writeDocument] / [WorkspaceState.createDocument]). */
internal sealed interface WorkspaceWriteOutcome {
    data class Written(
        val revision: String,
        val created: Boolean,
        val warnings: List<OkfFinding>,
    ) : WorkspaceWriteOutcome

    /** [currentRevision] is `null` when nothing exists at the path; [exists] distinguishes "exists" for creates. */
    data class RevisionConflict(
        val currentRevision: String?,
        val exists: Boolean,
    ) : WorkspaceWriteOutcome

    /** The target is the open document and has unsaved edits; nothing was written. */
    data object Dirty : WorkspaceWriteOutcome

    data class Blocked(
        val findings: List<OkfFinding>,
    ) : WorkspaceWriteOutcome

    data object NotFound : WorkspaceWriteOutcome

    /** Path refused; [reason] is a stable code (see `WorkspacePathPolicy`). */
    data class PathRejected(
        val reason: String,
    ) : WorkspaceWriteOutcome

    data class TooLarge(
        val limit: Long,
    ) : WorkspaceWriteOutcome

    /** Only the exception class name is kept -- messages may contain absolute paths. */
    data class Failed(
        val errorClass: String,
    ) : WorkspaceWriteOutcome
}

/** Outcome of [WorkspaceState.deleteDocument]. */
internal sealed interface WorkspaceDeleteOutcome {
    data class Deleted(
        val relativePath: String,
    ) : WorkspaceDeleteOutcome

    data object Dirty : WorkspaceDeleteOutcome

    data class RevisionConflict(
        val currentRevision: String,
    ) : WorkspaceDeleteOutcome

    data object NotFound : WorkspaceDeleteOutcome

    data class PathRejected(
        val reason: String,
    ) : WorkspaceDeleteOutcome

    data class Failed(
        val errorClass: String,
    ) : WorkspaceDeleteOutcome
}

/**
 * Holds an opened Knowledge-mode [OkfWorkspace], the currently selected document, its
 * in-memory edit buffer, and its render output (V3.6.4; made editable in V-next).
 *
 * Deliberately decoupled from Compose UI beyond the `mutableStateOf` properties
 * themselves — every function here is a plain `suspend`/regular function with no internal
 * coroutine launch/cancel bookkeeping, so it is directly unit-testable
 * (`WorkspaceStateTest`, `WorkspaceStateEditingTest`) via `runTest { state.select(...) }`
 * without needing a `CoroutineScope`/Job or Compose test harness. The caller (a Composable
 * with `rememberCoroutineScope`) is responsible for launching `select`/`save` in response
 * to a tree click / Ctrl+S.
 *
 * Saving through the UI ([save]) edits the content of an existing document only (see [applySaved]);
 * the document set keeps its size there. Documents created, deleted or renamed by other tools --
 * including the MCP workspace tools ([createDocument], [deleteDocument]) -- are picked up by
 * [refreshFromDisk], which does a full [dev.kuml.workspace.WorkspaceScanner.scan]. The size of
 * [documents] therefore only changes through [refreshFromDisk], never through [applySaved].
 *
 * All disk writes (UI save and MCP writes) are serialised by [writeMutex], so a Ctrl+S cannot fall
 * between an MCP revision check and its write.
 */
class WorkspaceState(
    initialWorkspace: OkfWorkspace,
    /**
     * Dispatcher for every blocking file read/write/parse. Defaults to [Dispatchers.IO]; tests
     * inject a single-threaded dispatcher they can stall, so the interleaving of a concurrent
     * [select] and [save] is decided by the test rather than by thread scheduling.
     */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    var workspace: OkfWorkspace by mutableStateOf(initialWorkspace)
        private set

    /** Serialises every disk write of this workspace (UI save and MCP write/create/delete). */
    internal val writeMutex = Mutex()

    /**
     * `true` when the selected document has unsaved edits AND its file changed on disk behind our
     * back. The buffer is never overwritten; the UI shows a banner offering to reload or keep.
     */
    var diskConflict: Boolean by mutableStateOf(false)
        private set

    /**
     * `true` after the one-click alias action found nothing to change (the type is no longer an
     * alias). The UI resolves the localized text; reset by the next edit or selection.
     */
    var aliasNoticeVisible: Boolean by mutableStateOf(false)
        private set

    /** Documents sorted by relativePath (matches [dev.kuml.workspace.WorkspaceScanner]'s order). */
    var documents: List<OkfDocument> by mutableStateOf(initialWorkspace.documents.sortedBy { it.relativePath })
        private set

    /** Bidirectional cross-link index (ADR-0011 FT-6), rebuilt in-memory after every successful [save]. */
    var graphIndex: WorkspaceGraphIndex by mutableStateOf(WorkspaceGraphIndex.build(ws = initialWorkspace))
        private set

    var selected: OkfDocument? by mutableStateOf(null)
        private set

    /** Rendered SVG for the current buffer's first kuml block; null = no diagram / error / prose. */
    var docSvg: String? by mutableStateOf(null)
        private set

    /** Render/validation error for the current buffer; null = no error. */
    var docError: String? by mutableStateOf(null)
        private set

    var isRendering: Boolean by mutableStateOf(false)
        private set

    /**
     * The selected document's full source, loaded into memory on [select] — the single
     * source of truth for BOTH the read view and the edit view (never re-read from disk
     * mid-session; see [DocumentEditorPane]'s KDoc for why the read view must project the
     * buffer, not the file). `null` only before the first [select] call.
     */
    var buffer: String? by mutableStateOf(null)
        private set

    /** View list of [docSvg] for a UI wireframe model; set together with it. */
    internal var docUi: UiViewState? by mutableStateOf(null)
        private set

    /** Chosen view of the selected document's UI wireframe model; one choice per open document. */
    var uiWantedKey: String? by mutableStateOf(null)

    /** Bumped by the menu entry "Focus view list". */
    internal var uiListFocusSerial: Int by mutableIntStateOf(0)

    /** Makes the shown view the chosen one, which ends the fallback notice. */
    internal fun keepShownView() {
        val view = docUi ?: return
        val shown = view.info.shownKey ?: return
        uiWantedKey = shown
        docUi = view.copy(answeredKey = shown)
    }

    /**
     * The only place that assigns [selected]. Another document (by relative path) drops the image, the error, the
     * view list and the choice; a reload of the same document keeps them until its new render arrives.
     */
    private fun switchSelected(doc: OkfDocument?) {
        if (doc?.relativePath != selected?.relativePath) {
            renderToken++ // a render still running for the previous document must not land in the new one
            isRendering = false
            clearRendered()
        }
        selected = doc
    }

    private fun clearRendered() {
        docSvg = null
        docError = null
        docUi = null
        uiWantedKey = null
    }

    /** The buffer's content at the last successful [select]/[save] — [isDirty]'s comparison baseline. */
    private var savedBuffer: String? by mutableStateOf(null)

    /** `true` when [buffer] has unsaved changes relative to [savedBuffer]. */
    val isDirty: Boolean get() = buffer != null && buffer != savedBuffer

    /**
     * Whether the current document is shown in the Markdown-rendered read view or the raw
     * editor. Backed by a differently-named private property — a `var editing` here would
     * generate a synthetic `setEditing(Boolean)` JVM method that collides with this class's
     * own [setEditing] function (a Kotlin "platform declaration clash", caught at compile
     * time, not a style preference).
     */
    val editing: Boolean get() = editingState
    private var editingState: Boolean by mutableStateOf(false)

    /** Remembers each document's own Read/Edit state across a selection change, by relativePath. */
    private val editModes = mutableStateMapOf<String, Boolean>()

    /** Dokumentlokal [OkfFinding]s for the current buffer, refreshed by [revalidate] and [save]. */
    var findings: List<OkfFinding> by mutableStateOf(emptyList())
        private set

    /** The subset of [findings] that would block a [save] — see [OkfSaveGate.BLOCKING_CODES]. */
    val blockingFindings: List<OkfFinding> get() = findings.filter { it.code in OkfSaveGate.BLOCKING_CODES }

    /**
     * Monotonic guard incremented ONLY by [select], so [revalidate] can detect whether the
     * document was switched out from under a still-running validation. Deliberately
     * INDEPENDENT of [renderToken] (bugfix, review finding) — the two debounced
     * `LaunchedEffect` collectors in `KnowledgeWorkspaceScreen` (buffer-changed →
     * [revalidate], kuml-block-changed → [renderCurrentBlock]) run concurrently on every
     * edit, and [renderCurrentBlock] bumping THIS same counter used to make a
     * still-in-flight [revalidate] discard its own result merely because a same-document
     * re-render happened to land in between — [findings] then never updated at all for that
     * edit (e.g. typing `type: Quatsch` never showed the OKF-W-002 banner until a failed
     * save). [revalidate] only READS this field, never writes it — [save]/[applySaved] do too
     * (bugfix, review finding, CRITICAL): [save] snapshots this field before its write starts
     * and gates every state mutation that follows (`savedBuffer`/`findings`, and — inside
     * [applySaved] — `selected` and the closing [renderCurrentBlock]) on the snapshot still
     * matching by the time each one runs, so a [select] that lands on a different document
     * while an earlier [save]'s write is still in flight can never be reverted by that save
     * once it finally resolves.
     */
    private var selectionToken = 0

    /**
     * Monotonic guard incremented by [renderCurrentBlock] on every call — including the one
     * [select] makes — so a newer render for the SAME document supersedes an older
     * still-running one (e.g. rapid edits). Separate from [selectionToken] on purpose; see
     * that field's KDoc for why conflating the two was the bug.
     */
    private var renderToken = 0

    /**
     * Selects [doc], loads its full source into [buffer], restores its remembered
     * [editing] state, and renders its first ` ```kuml ` block (if any) via
     * [renderCurrentBlock].
     *
     * [doc] is resolved against the current [documents] list by `relativePath` rather than
     * assigned to [selected] as-is (bugfix, review finding): callers can hold a stale
     * [OkfDocument] instance across a suspension — e.g. `MainWindow`'s
     * `confirmUnsavedAndThen` captures the tree row clicked *before* a pending [save]
     * completes, then invokes `select` with that pre-save instance once the save (and its
     * `applySaved` swap of a freshly reparsed instance into [documents]) has already
     * finished. Assigning such a stale instance directly would leave [selected] pointing at
     * an [OkfDocument] that is data-class-UNEQUAL to its own entry in [documents] (any
     * edited field — frontmatter, kuml blocks, links — differs), so `doc == selected`
     * checks in [dev.kuml.desktop.workspace.WorkspaceTreePane] (row highlighting, and the
     * live type badge gated on `isSelected`) would fail for every row until the user clicks
     * again. Falling back to [doc] itself when no matching entry exists yet keeps this a
     * no-op for the ordinary case (first selection right after a fresh scan, where the
     * clicked instance IS the list's instance).
     */
    suspend fun select(
        doc: OkfDocument,
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ) {
        val token = ++selectionToken
        val resolved = documents.find { it.relativePath == doc.relativePath } ?: doc
        switchSelected(resolved)
        editingState = editModes[resolved.relativePath] ?: false
        findings = emptyList()
        buffer = null
        savedBuffer = null
        diskConflict = false
        aliasNoticeVisible = false

        val text = withContext(ioDispatcher) { runCatching { resolved.file.readText(Charsets.UTF_8) }.getOrDefault("") }
        if (token != selectionToken) return // superseded by a newer selection

        buffer = text
        savedBuffer = text

        renderCurrentBlock(themeName = themeName, strings = strings, watermark = watermark)
    }

    /**
     * Re-scans the workspace directory after files changed on disk (created, deleted, edited
     * by another tool) and brings the tree, the link index and the open document up to date.
     *
     * The open document is only reloaded when the buffer is clean and the file's text really
     * differs from what was loaded — unsaved edits are never overwritten, and a save of our own
     * (which also changes the file's timestamp) does not cause a pointless reload. A document
     * that disappeared while it has unsaved changes stays open so the work is not lost; a clean
     * one is deselected.
     */
    suspend fun refreshFromDisk(
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ) {
        val token = selectionToken
        val rescanned =
            withContext(ioDispatcher) { runCatching { WorkspaceScanner.scan(root = workspace.root) } }.getOrNull() ?: return
        workspace = rescanned
        documents = rescanned.documents.sortedBy { it.relativePath }
        graphIndex = WorkspaceGraphIndex.build(ws = rescanned)

        val current = selected ?: return
        if (token != selectionToken) return // a newer selection owns the buffer now
        val fresh = documents.find { it.relativePath == current.relativePath }
        if (fresh == null) {
            if (!isDirty) clearSelection()
            return
        }
        if (isDirty) {
            switchSelected(fresh)
            val onDiskDirty = withContext(ioDispatcher) { runCatching { fresh.file.readText(Charsets.UTF_8) }.getOrNull() }
            if (token == selectionToken && isDirty && onDiskDirty != null) diskConflict = onDiskDirty != savedBuffer
            return
        }
        val onDisk = withContext(ioDispatcher) { runCatching { fresh.file.readText(Charsets.UTF_8) }.getOrNull() }
        if (token != selectionToken || isDirty) return
        if (onDisk != null && onDisk != savedBuffer) {
            select(doc = fresh, themeName = themeName, strings = strings, watermark = watermark)
        } else {
            switchSelected(fresh)
        }
    }

    private fun clearSelection() {
        selectionToken++
        diskConflict = false
        aliasNoticeVisible = false
        switchSelected(null)
        buffer = null
        savedBuffer = null
        clearRendered()
        findings = emptyList()
    }

    /** Toggles the Read/Edit view for the current document, remembered by [editModes]. */
    fun setEditing(value: Boolean) {
        editingState = value
        selected?.let { editModes[it.relativePath] = value }
    }

    /** Replaces [buffer] wholesale (the [dev.kuml.desktop.editor.SyntaxTextEditor]'s `onTextChange`). */
    fun updateBuffer(text: String) {
        buffer = text
        aliasNoticeVisible = false
    }

    /**
     * Applies the alias fix (OKF-I-001) to the CURRENT buffer, never to disk (Nacharbeit 122b).
     * [applyUndoable] is non-null only in edit mode, where it replaces the editor text as a single
     * undoable edit; the buffer is then set explicitly too (idempotent). When the type is no longer
     * an alias, nothing changes and [aliasNoticeVisible] is raised.
     */
    fun normaliseAliasType(applyUndoable: ((String) -> Unit)? = null) {
        val current = buffer ?: return
        val updated = normaliseAliasTypeInBuffer(current)
        if (updated == null) {
            aliasNoticeVisible = true
            return
        }
        applyUndoable?.invoke(updated)
        buffer = updated
        aliasNoticeVisible = false
    }

    /**
     * Reverts [buffer] to [savedBuffer] — i.e. discards any in-memory edits without writing
     * anything to disk (bugfix, review finding). [isDirty] is a *derived* property
     * (`buffer != savedBuffer`), so there was previously no way for `MainWindow`'s
     * "Verwerfen" (Discard) choice in `confirmUnsavedAndThen` to actually clear it for an
     * open Knowledge document: the fallthrough branch there proceeded with the requested
     * action (switch document, close workspace, open a different workspace, quit) but left
     * [buffer] — and therefore [isDirty] — untouched, so the very next tree click re-armed
     * the very same "unsaved changes" dialog the user had just dismissed. No-op before the
     * first [select] (both are `null` then).
     */
    fun discardChanges() {
        buffer = savedBuffer
        diskConflict = false
    }

    /**
     * Resolves a [diskConflict]. `keepMine`: the buffer stays, the baseline moves to the file's
     * current text (so the banner does not come back and the next save deliberately overwrites the
     * external change). Otherwise the buffer is dropped and the document is reloaded from disk.
     */
    suspend fun resolveDiskConflict(
        keepMine: Boolean,
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ) {
        val doc = selected ?: return
        if (keepMine) {
            val onDisk = withContext(ioDispatcher) { runCatching { doc.file.readText(Charsets.UTF_8) }.getOrNull() }
            if (onDisk != null) savedBuffer = onDisk
            diskConflict = false
        } else {
            discardChanges()
            select(doc = doc, themeName = themeName, strings = strings, watermark = watermark)
        }
    }

    /** The unsaved buffer of [relativePath] if it is the selected document and dirty, else `null`. */
    internal fun dirtyBufferOf(relativePath: String): String? = if (selected?.relativePath == relativePath && isDirty) buffer else null

    /**
     * MCP update of an EXISTING document on disk (same gate as Ctrl+S: [OkfDocumentWriter.save]).
     * Never touches unsaved work: a dirty open target yields [WorkspaceWriteOutcome.Dirty]. The
     * revision is compared against the file's current content under [writeMutex].
     */
    internal suspend fun writeDocument(
        relativePath: String,
        content: String,
        baseRevision: String,
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ): WorkspaceWriteOutcome =
        writeMutex.withLock {
            if (selected?.relativePath == relativePath && isDirty) return@withLock WorkspaceWriteOutcome.Dirty
            val root = workspace.root
            val file =
                withContext(ioDispatcher) { WorkspaceDocumentResolver.resolve(root = root, requested = relativePath) }
                    .getOrElse { e -> return@withLock resolveFailureToWrite(e) }
            val currentRevision =
                withContext(ioDispatcher) { runCatching { DocumentRevision.ofFile(file) }.getOrNull() }
                    ?: return@withLock WorkspaceWriteOutcome.NotFound
            if (currentRevision != baseRevision) {
                return@withLock WorkspaceWriteOutcome.RevisionConflict(currentRevision = currentRevision, exists = true)
            }
            val known = documents.map { it.file }
            val token = selectionToken
            val result =
                withContext(ioDispatcher) {
                    OkfDocumentWriter.save(root = root, target = file, content = content, knownDocuments = known)
                }
            when (result) {
                is OkfWriteResult.Written -> {
                    applyExternalWrite(
                        file = result.file,
                        relativePath = relativePath,
                        content = content,
                        warnings = result.warnings,
                        token = token,
                        themeName = themeName,
                        strings = strings,
                        watermark = watermark,
                    )
                    WorkspaceWriteOutcome.Written(
                        revision = DocumentRevision.of(content),
                        created = false,
                        warnings = result.warnings,
                    )
                }
                else -> writeResultToOutcome(result)
            }
        }

    /** MCP creation of a NEW document (with missing parent directories); the document set is re-scanned. */
    internal suspend fun createDocument(
        relativePath: String,
        content: String,
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ): WorkspaceWriteOutcome =
        writeMutex.withLock {
            val root = workspace.root
            val result = withContext(ioDispatcher) { OkfDocumentWriter.create(root = root, relativePath = relativePath, content = content) }
            when (result) {
                is OkfWriteResult.Written -> {
                    refreshFromDisk(themeName = themeName, strings = strings, watermark = watermark)
                    WorkspaceWriteOutcome.Written(revision = DocumentRevision.of(content), created = true, warnings = result.warnings)
                }
                is OkfWriteResult.CreateRejected ->
                    if (result.rejection == WorkspaceDocumentResolver.Rejection.ALREADY_EXISTS) {
                        val file = File(WorkspaceScanner.canonicalRoot(root), relativePath.replace('\\', '/'))
                        val rev = withContext(ioDispatcher) { runCatching { DocumentRevision.ofFile(file) }.getOrNull() }
                        WorkspaceWriteOutcome.RevisionConflict(currentRevision = rev, exists = true)
                    } else {
                        WorkspaceWriteOutcome.PathRejected(reason = result.rejection.name)
                    }
                else -> writeResultToOutcome(result)
            }
        }

    /** MCP hard-delete of an existing document. [baseRevision], when given, must match the file's content. */
    internal suspend fun deleteDocument(
        relativePath: String,
        baseRevision: String?,
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ): WorkspaceDeleteOutcome =
        writeMutex.withLock {
            if (selected?.relativePath == relativePath && isDirty) return@withLock WorkspaceDeleteOutcome.Dirty
            val root = workspace.root
            val file =
                withContext(ioDispatcher) { WorkspaceDocumentResolver.resolve(root = root, requested = relativePath) }
                    .getOrElse { e ->
                        val rej = (e as? WorkspaceDocumentResolver.DocumentResolutionException)?.rejection
                        return@withLock when (rej) {
                            WorkspaceDocumentResolver.Rejection.NOT_FOUND -> WorkspaceDeleteOutcome.NotFound
                            null -> WorkspaceDeleteOutcome.Failed(errorClass = e.javaClass.simpleName)
                            else -> WorkspaceDeleteOutcome.PathRejected(reason = rej.name)
                        }
                    }
            if (baseRevision != null) {
                val current =
                    withContext(ioDispatcher) { runCatching { DocumentRevision.ofFile(file) }.getOrNull() }
                        ?: return@withLock WorkspaceDeleteOutcome.NotFound
                if (current != baseRevision) return@withLock WorkspaceDeleteOutcome.RevisionConflict(currentRevision = current)
            }
            val known = documents.map { it.file }
            when (val r = withContext(ioDispatcher) { OkfDocumentWriter.delete(root = root, target = file, knownDocuments = known) }) {
                is OkfDeleteResult.Deleted -> {
                    refreshFromDisk(themeName = themeName, strings = strings, watermark = watermark)
                    WorkspaceDeleteOutcome.Deleted(relativePath = relativePath)
                }
                is OkfDeleteResult.Rejected -> WorkspaceDeleteOutcome.PathRejected(reason = r.rejection.name)
                is OkfDeleteResult.Failed -> WorkspaceDeleteOutcome.Failed(errorClass = r.cause.javaClass.simpleName)
            }
        }

    private fun resolveFailureToWrite(e: Throwable): WorkspaceWriteOutcome {
        val rej = (e as? WorkspaceDocumentResolver.DocumentResolutionException)?.rejection
        return when (rej) {
            WorkspaceDocumentResolver.Rejection.NOT_FOUND -> WorkspaceWriteOutcome.NotFound
            null -> WorkspaceWriteOutcome.Failed(errorClass = e.javaClass.simpleName)
            else -> WorkspaceWriteOutcome.PathRejected(reason = rej.name)
        }
    }

    private fun writeResultToOutcome(result: OkfWriteResult): WorkspaceWriteOutcome =
        when (result) {
            is OkfWriteResult.Written -> WorkspaceWriteOutcome.Failed(errorClass = "UnexpectedWritten")
            is OkfWriteResult.Blocked -> WorkspaceWriteOutcome.Blocked(findings = result.blocking + result.warnings)
            is OkfWriteResult.Rejected -> WorkspaceWriteOutcome.PathRejected(reason = result.rejection.name)
            is OkfWriteResult.CreateRejected -> WorkspaceWriteOutcome.PathRejected(reason = result.rejection.name)
            is OkfWriteResult.TooLarge -> WorkspaceWriteOutcome.TooLarge(limit = result.limit)
            is OkfWriteResult.Failed -> WorkspaceWriteOutcome.Failed(errorClass = result.cause.javaClass.simpleName)
        }

    /**
     * Swaps a document written by [writeDocument] into [documents] in place (same size) and, if it
     * is the selected, clean document, moves [buffer]/[savedBuffer] to the new content and re-renders.
     */
    private suspend fun applyExternalWrite(
        file: File,
        relativePath: String,
        content: String,
        warnings: List<OkfFinding>,
        token: Int,
        themeName: String,
        strings: Strings,
        watermark: Boolean,
    ) {
        val root = workspace.root
        val parsed = withContext(ioDispatcher) { runCatching { OkfDocumentParser.parseFile(root = root, file = file) } }
        val reparsed = parsed.getOrNull()
        if (reparsed == null) {
            refreshFromDisk(themeName = themeName, strings = strings, watermark = watermark)
            return
        }
        val newDocs = documents.map { if (it.relativePath == reparsed.relativePath) reparsed else it }
        workspace = workspace.copy(documents = newDocs)
        documents = newDocs
        graphIndex = WorkspaceGraphIndex.build(ws = workspace)
        if (token == selectionToken && selected?.relativePath == relativePath && !isDirty) {
            switchSelected(reparsed)
            savedBuffer = content
            buffer = content
            diskConflict = false
            findings = warnings
            renderCurrentBlock(themeName = themeName, strings = strings, watermark = watermark)
        } else if (selected?.relativePath == relativePath && isDirty) {
            // Editor became dirty during the write: never let Ctrl+S silently overwrite it.
            diskConflict = true
        }
    }

    /**
     * Splices `key: value` into [buffer]'s frontmatter via [FrontmatterWriter.setField] — a
     * projection into the SAME buffer, never a second, competing representation (Alan Kay's
     * "the buffer is the model"). No-op before the first [select].
     */
    fun setFrontmatterField(
        key: String,
        value: String,
    ) {
        val current = buffer ?: return
        buffer = FrontmatterWriter.setField(markdown = current, key = key, value = value)
    }

    /**
     * Re-runs [dev.kuml.workspace.OkfValidator.validateDocument] against the CURRENT
     * in-memory [buffer] (never against disk) on `Dispatchers.Default`, always with
     * `strictVocabulary = true` — the findings are surfaced as a banner; `OKF-W-002` is
     * non-blocking (only `OKF-E-001` blocks a save, see `OkfSaveGate`'s KDoc).
     * Meant to be called from a debounced collector in the hosting screen, not per
     * keystroke directly.
     */
    suspend fun revalidate() {
        val token = selectionToken
        val currentBuffer = buffer ?: return
        val currentDoc = selected ?: return
        val root = workspace.root
        val result =
            withContext(Dispatchers.Default) {
                val candidate = OkfDocumentParser.parse(root = root, file = currentDoc.file, text = currentBuffer)
                OkfValidator.validateDocument(root = root, doc = candidate, strictVocabulary = true)
            }
        if (token != selectionToken) return // a different document was selected meanwhile
        findings = result
    }

    /**
     * Renders the buffer's first ` ```kuml ` block (if any) via [DesktopRenderPipeline] on
     * `Dispatchers.IO`.
     *
     * - No kuml block (prose document) → [docSvg] / [docError] both `null`.
     * - Otherwise → runs the block through the normal single-file render pipeline (ERM included).
     */
    suspend fun renderCurrentBlock(
        themeName: String,
        @Suppress("UNUSED_PARAMETER") strings: Strings,
        watermark: Boolean = false,
    ) {
        val token = ++renderToken
        // Reset immediately after the token bump (bugfix, review finding): this call's new
        // token already supersedes whatever render is still in flight, so any earlier call's
        // `finally` block (line ~290) is now guaranteed to lose its own `token == renderToken`
        // check and skip clearing `isRendering` itself — without this line, THIS call's three
        // early returns below (no buffer, no kuml block) would then leave
        // `isRendering` stuck at `true` forever, with `docSvg`/`docError` both `null`, which
        // `WorkspacePreviewPane` renders as an unbounded "Rendering..." message even though
        // nothing is actually rendering. If this call proceeds past the early returns, it sets
        // `isRendering = true` again below before doing any real work.
        isRendering = false

        // The last image stays until the new one (or the decision that there is none) is there.
        val currentBuffer = buffer ?: return
        val block = CodeBlockExtractor.extract(currentBuffer).firstOrNull()
        if (block == null) {
            clearRendered()
            return
        }
        val wanted = uiWantedKey

        isRendering = true
        try {
            val result =
                withContext(ioDispatcher) {
                    DesktopRenderPipeline.render(
                        script = block.source,
                        themeName = themeName,
                        watermark = watermark,
                        uiArtefact = wanted,
                    )
                }
            if (token != renderToken) return // superseded by a newer selection/render
            when (result) {
                is DesktopRenderResult.Svg -> {
                    docSvg = result.svg
                    docUi = result.ui?.let { UiViewState(info = it, answeredKey = wanted) }
                    docError = null
                }
                is DesktopRenderResult.Error -> docError = result.message
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token == renderToken) {
                docError = "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}"
            }
        } finally {
            if (token == renderToken) isRendering = false
        }
    }

    /**
     * Saves [buffer] to the selected document's file via [OkfDocumentWriter], gated by
     * [dev.kuml.workspace.WorkspaceWriteGuard] and [OkfSaveGate]. On [OkfWriteResult.Written],
     * the document set is incrementally re-parsed via [applySaved] rather than a full
     * workspace re-scan (see this class's KDoc for the invariant that makes that valid).
     */
    suspend fun save(
        themeName: String,
        strings: Strings,
        watermark: Boolean = false,
    ): OkfWriteResult {
        val doc = selected ?: return OkfWriteResult.Failed(cause = IllegalStateException("No document selected"))
        val content = buffer ?: return OkfWriteResult.Failed(cause = IllegalStateException("No buffer to save"))
        // Captured BEFORE the write suspends (bugfix, review finding, CRITICAL): `select()`
        // increments `selectionToken` synchronously as its very first statement, so if a tree
        // click / wikilink / backlink navigation switches the selection while THIS save's
        // `withContext(ioDispatcher)` write is still in flight, `selectionToken` will have
        // moved on by the time that write returns. Everything below that would otherwise touch
        // fields now owned by the NEWLY selected document (`savedBuffer`, `findings`, and
        // `applySaved`'s `selected`/render step) is gated on `token == selectionToken` — see
        // that guard for the concrete corruption this closes (a stale `selected` reassignment
        // pointing the tree/header back at THIS document while `buffer` already holds the OTHER
        // one's text, so the next Ctrl+S would overwrite this document with the other's content).
        val token = selectionToken
        val root = workspace.root
        val knownDocuments = documents.map { it.file }

        val result =
            writeMutex.withLock {
                withContext(ioDispatcher) {
                    OkfDocumentWriter.save(root = root, target = doc.file, content = content, knownDocuments = knownDocuments)
                }
            }

        when (result) {
            is OkfWriteResult.Written -> {
                // `savedBuffer`/`findings` MUST be updated before `applySaved` (bugfix, review
                // finding): `applySaved` suspends twice — a `Dispatchers.IO` re-parse of the
                // just-written file, then a full `renderCurrentBlock` (script eval + ELK layout,
                // documented elsewhere as 1-3s). While either suspension is in flight, `buffer`
                // still differs from a not-yet-updated `savedBuffer`, so `isDirty` stays `true`
                // for up to seconds AFTER the bytes are already on disk. A "Verwerfen" (discard)
                // click landing in that window (e.g. the user switches to another document right
                // after Ctrl+S) would reset `buffer` to the OLD `savedBuffer`, and this
                // assignment running afterwards would then overwrite `savedBuffer` with the NEW
                // content — leaving `buffer` (old) != `savedBuffer` (new), so `isDirty` flips
                // back to `true` with stale text in the editor, and the next Ctrl+S would write
                // the old content back over the just-saved new content. Setting both fields
                // synchronously, before the first suspension point, closes that window entirely.
                //
                // Guarded by `token == selectionToken` (bugfix, review finding, CRITICAL): if the
                // selection moved on while the write above was in flight, `savedBuffer` and
                // `findings` now belong to a DIFFERENT document's in-memory state (the one
                // `select()` just loaded) — writing this document's saved content into them would
                // silently corrupt that other document's dirty-tracking and findings display.
                if (token == selectionToken) {
                    savedBuffer = content
                    findings = result.warnings
                    diskConflict = false
                }
                applySaved(savedFile = result.file, token = token, themeName = themeName, strings = strings, watermark = watermark)
            }
            is OkfWriteResult.Blocked -> {
                // Same guard as the `Written` branch above: a `Blocked` result still describes
                // THIS document's (unwritten) content, not whatever is selected by the time the
                // gate check returns.
                if (token == selectionToken) {
                    findings = result.blocking + result.warnings
                }
            }
            is OkfWriteResult.Rejected, is OkfWriteResult.CreateRejected, is OkfWriteResult.TooLarge, is OkfWriteResult.Failed -> {
                // Surfaced by the caller (a modal dialog in MainWindow) — nothing in this
                // state needs to change, the file was never touched.
            }
        }
        return result
    }

    /**
     * Incrementally re-parses the just-saved file and swaps it into [documents]/[workspace]
     * in place, rebuilds [graphIndex] purely in-memory (no filesystem re-scan), re-points
     * [selected] at the fresh object (data-class equality would otherwise keep the tree's
     * "is this the selected row" check pinned to a stale instance), and re-renders.
     *
     * See this class's KDoc: valid ONLY because the document set itself never changes size
     * here; sizes change solely via [refreshFromDisk].
     *
     * Both the read and the parse run on `Dispatchers.IO` (bugfix, review finding) — this
     * function used to run [OkfDocumentParser.parseFile] on the CALLER's dispatcher, which
     * for every call site here is the Compose/Swing UI thread, freezing the UI while a large
     * document is re-read and re-parsed. The read+parse is also wrapped in [runCatching]
     * (bugfix): the write itself already succeeded by the time this runs (only called after
     * [OkfWriteResult.Written]), but the immediate re-read can still fail (e.g. the file was
     * removed or made unreadable out from under us between the write and this point) — an
     * uncaught [java.io.IOException] there used to kill the whole Compose coroutine instead
     * of degrading gracefully. On that failure, fall back to a full [WorkspaceScanner.scan]
     * (also off the UI thread, also guarded); if even that fails, the in-memory state is left
     * as-is (stale but not crashed) and only the render is retried.
     *
     * @param token The caller's [selectionToken] snapshot, taken BEFORE [save]'s write started
     *  (bugfix, review finding, CRITICAL). `documents`/`workspace`/`graphIndex` are updated
     *  unconditionally — the file on disk really did change, regardless of what is selected
     *  now — but re-pointing [selected] at [reparsed] (or the rescanned equivalent) and the
     *  closing [renderCurrentBlock] are gated on `token == selectionToken`. Without this guard,
     *  a [select] that ran concurrently with the write (e.g. a tree click right after Ctrl+S)
     *  would already have moved [selected]/[buffer] on to a DIFFERENT document, and this
     *  function would then unconditionally stomp [selected] back onto the just-saved one —
     *  leaving [selected] pointing at document A while [buffer] holds document B's text, so the
     *  next save would overwrite A on disk with B's content. [select]'s own token check (line
     *  ~152) can't catch this from the other side: it only fires when ITS OWN pending read
     *  returns, not when an unrelated in-flight [save] resolves after it.
     */
    private suspend fun applySaved(
        savedFile: File,
        token: Int,
        themeName: String,
        strings: Strings,
        watermark: Boolean,
    ) {
        val previousRelativePath = selected?.relativePath
        val reparsed =
            withContext(ioDispatcher) {
                runCatching { OkfDocumentParser.parseFile(root = workspace.root, file = savedFile) }
            }.getOrNull()

        if (reparsed != null) {
            val newDocs = documents.map { if (it.relativePath == reparsed.relativePath) reparsed else it }
            workspace = workspace.copy(documents = newDocs)
            documents = newDocs
            graphIndex = WorkspaceGraphIndex.build(ws = workspace)
            if (token == selectionToken) switchSelected(reparsed)
        } else {
            val rescanned =
                withContext(ioDispatcher) {
                    runCatching { WorkspaceScanner.scan(root = workspace.root) }
                }.getOrNull()
            if (rescanned != null) {
                workspace = rescanned
                documents = rescanned.documents.sortedBy { it.relativePath }
                graphIndex = WorkspaceGraphIndex.build(ws = rescanned)
                if (token == selectionToken) {
                    switchSelected(documents.find { it.relativePath == previousRelativePath })
                }
            }
        }
        if (token == selectionToken) {
            renderCurrentBlock(themeName = themeName, strings = strings, watermark = watermark)
        }
    }
}
