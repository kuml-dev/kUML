package dev.kuml.lsp

import org.eclipse.lsp4j.CodeActionKind
import org.eclipse.lsp4j.CodeActionOptions
import org.eclipse.lsp4j.CompletionOptions
import org.eclipse.lsp4j.InitializeParams
import org.eclipse.lsp4j.InitializeResult
import org.eclipse.lsp4j.SaveOptions
import org.eclipse.lsp4j.ServerCapabilities
import org.eclipse.lsp4j.ServerInfo
import org.eclipse.lsp4j.TextDocumentSyncKind
import org.eclipse.lsp4j.TextDocumentSyncOptions
import org.eclipse.lsp4j.services.LanguageClient
import org.eclipse.lsp4j.services.LanguageClientAware
import org.eclipse.lsp4j.services.LanguageServer
import org.eclipse.lsp4j.services.TextDocumentService
import org.eclipse.lsp4j.services.WorkspaceService
import java.util.concurrent.CompletableFuture

public class KumlLanguageServer :
    LanguageServer,
    LanguageClientAware {
    @Volatile
    public var client: LanguageClient? = null
        private set

    /** Shared, thread-safe settings holder — single source of truth for both services. */
    public val config: ServerConfig = ServerConfig()

    private val textDocumentService = KumlTextDocumentService(server = this, config = config)
    private val workspaceService = KumlWorkspaceService(config = config, docService = textDocumentService)

    override fun connect(client: LanguageClient) {
        this.client = client
    }

    override fun initialize(params: InitializeParams): CompletableFuture<InitializeResult> {
        val capabilities =
            ServerCapabilities().apply {
                // Full sync: didChange delivers the entire document text. Also
                // request didSave notifications (Wave 3: save re-triggers validation).
                setTextDocumentSync(
                    TextDocumentSyncOptions().apply {
                        openClose = true
                        change = TextDocumentSyncKind.Full
                        setSave(SaveOptions(false))
                    },
                )
                // Completion + resolve are live (Wave 4): the full 38-item
                // KumlCompletionItems catalogue on `textDocument/completion`,
                // documentation filled lazily on `completionItem/resolve`.
                completionProvider = CompletionOptions(true, listOf(".", " "))
                // Quick fix for OKF-I-001 on markdown buffers (Nacharbeit 125); QuickFix kind only.
                setCodeActionProvider(
                    CodeActionOptions(listOf(CodeActionKind.QuickFix)).apply { resolveProvider = false },
                )
                // NOTE: push diagnostics need no capability entry (no diagnosticProvider).
            }
        val info = ServerInfo("kuml-lsp", serverVersion())
        return CompletableFuture.completedFuture(InitializeResult(capabilities, info))
    }

    override fun shutdown(): CompletableFuture<Any> {
        textDocumentService.close()
        return CompletableFuture.completedFuture(null)
    }

    override fun exit() { /* launcher loop terminates when streams close */ }

    override fun getTextDocumentService(): TextDocumentService = textDocumentService

    override fun getWorkspaceService(): WorkspaceService = workspaceService

    private fun serverVersion(): String = javaClass.`package`?.implementationVersion ?: "dev"
}
