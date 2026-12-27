package dev.kuml.lsp

import java.util.concurrent.ConcurrentHashMap

/** Thread-safe in-memory store of open documents keyed by LSP URI. Full-text model. */
public class DocumentStore {
    private val docs = ConcurrentHashMap<String, String>()

    public fun update(
        uri: String,
        text: String,
    ) {
        docs[uri] = text
    }

    public fun text(uri: String): String? = docs[uri]

    public fun remove(uri: String) {
        docs.remove(uri)
    }

    public fun uris(): Set<String> = docs.keys.toSet()
}
