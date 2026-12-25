# ADR-0017: Koog isolated behind kUML types

Status: accepted (step 1 implemented in wave K1; steps 2 and 3 open).

## Context
kUML builds its AI layer on JetBrains Koog. Koog 1.0 is in feature freeze: the stable modules receive no breaking
changes, expected to hold until about May 2027 (JetBrains statement as of 2026-12). Before K1 Koog types leaked through
the public API of `kuml-ai-core`: `LLMProvider` and `LLModel` in `KumlLlmProvider`, `ProviderRegistry`, `PrivacyMode`,
`PrivacyEnforcer`, `ApiKeyVault`, `KeyVaultBackend`, `KumlAiException` and `AiBench`, plus `Prompt`, `Message`,
`StreamFrame` and `PromptExecutor` in `KumlAiExecutor`. Exchanging the backend would have touched every consumer.

## Decision
Two steps, deliberately decoupled:

1. **K1 (done): isolate provider and model identity.** New backend-neutral types in `kuml-ai-spi`:
   `KumlProviderId` (value class, because custom SPI providers use arbitrary ids) and `KumlModelRef`
   (provider + configured model id, identity only). All Koog provider markers, the model table, the reflective client
   factories and the mapping functions live in `dev.kuml.ai.koog` (`kuml-ai-core`). Public exception, privacy, vault,
   bench and registry APIs use the kUML types. `KoogImportBoundaryTest` enforces the import boundary with a whitelist
   that can only shrink.
2. **K2 (open): isolate prompt, message, stream and tool types.** `KumlAiExecutor.execute/executeStreaming`, the
   desktop agent loop (`AgentRunner`, `AiPanelState`, `KumlAgentOrchestrator`, `KumlSpecialistAgent`) and the
   annotation-driven tools in `kuml-ai-tools` (`@Tool`, `@LLMDescription`, `ToolSet`) still use Koog types. This needs
   own `KumlPrompt`/`KumlMessage`/stream-frame types and a redesign of the tool registration, and carries behaviour
   risk in the tool loop. Only after K2 can `api(koog-agents-jvm)` become `implementation`.
3. **Backend exchange: only on a trigger.** Replace Koog by LangChain4j or a thin own client if one of these occurs:
   Koog maintenance changes hands or stops, a security vulnerability without a fix, or a missing feature kUML needs.

## Alternatives considered
- Switch to LangChain4j now: large cost without a trigger; the isolation makes it cheap later.
- Own thin LLM client: same, and re-implements provider quirks Koog already handles.
- Do nothing: the next Koog-incompatible release would require touching every consumer.

## Consequences
- No user-visible change: settings keep string provider ids, and the API-key vault key strings stay byte-identical
  (`kuml.ai.openaillmprovider.apiKey`, ... `kuml.ai.gonkaprovidermarker.apiKey`), pinned by `VaultKeyStabilityTest`, so
  no keychain entry is orphaned.
- `LLModel -> KumlModelRef` is lossy on purpose: capabilities and context length stay in the catalog. A
  `KumlModelRef` carries the id as configured (for example `gemini-1.5-pro`), and the catalog resolves it when a call is
  made, so legacy aliases behave as before. The golden test in `KoogMappingTest` freezes every resolved
  `(provider, id)` pair.
- Custom SPI providers still have no Koog mapping (`toKoogOrNull() == null`) and stay blocked in privacy mode (only
  Ollama is local; unknown is not local).
- Deliberate small leaks until K2: the public bridge `KumlModelRef.toKoogModel()` and
  `ProviderRegistry.resolveKoogModel(...)` in the adapter package, used by the desktop agent loop. Public API changes
  (breaking for source consumers of `kuml-ai-core`): `KumlLlmProvider.koogProvider` and `clientFactory` are now internal,
  `ProviderRegistry.byKoogProvider/resolveModel` and `ModelCatalog.resolve/resolveOllama` were removed in favour of
  `byProviderId`, `resolveModelRef` and the adapter functions, `KumlAiException`/`PrivacyEnforcer`/`PrivacyMode`/
  `ApiKeyVault` take `KumlProviderId`, `AiBench.run` takes a `KumlModelRef`.
