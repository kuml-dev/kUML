package dev.kuml.ai.koog

import ai.koog.prompt.executor.clients.LLMClient

/**
 * Reflective construction of Koog [LLMClient]s for the built-in providers.
 *
 * **V3.1.15 tree-shaking:** clients are instantiated reflectively so the provider-client JARs are
 * declared `runtimeOnly` in kuml-ai-core's build. A consumer can exclude a specific client JAR
 * and only that provider's factory will fail at call time ([ClassNotFoundException]) rather than
 * at startup.
 *
 * **V3.1.20 Koog 1.0.0:** clients require a `KoogHttpClient.Factory` alongside the API key,
 * resolved via ServiceLoader (the Ktor implementation registers itself).
 */
internal object KoogClients {
    private const val OPENAI_CLIENT_FQCN = "ai.koog.prompt.executor.clients.openai.OpenAILLMClient"
    private const val ANTHROPIC_CLIENT_FQCN = "ai.koog.prompt.executor.clients.anthropic.AnthropicLLMClient"
    private const val GOOGLE_CLIENT_FQCN = "ai.koog.prompt.executor.clients.google.GoogleLLMClient"
    private const val OLLAMA_CLIENT_FQCN = "ai.koog.prompt.executor.ollama.client.OllamaClient"
    private const val HTTP_CLIENT_FACTORY_FQCN = "ai.koog.http.client.KoogHttpClient\$Factory"

    // Gonka (decentralized AI-compute network, ApiKey auth only)
    private const val GONKA_CLIENT_FQCN = "de.betchvaia.koog.gonka.GonkaLLMClient"
    private const val GONKA_AUTH_FQCN = "de.betchvaia.koog.gonka.GonkaAuth"
    private const val GONKA_AUTH_APIKEY_FQCN = "de.betchvaia.koog.gonka.GonkaAuth\$ApiKey"

    /**
     * Resolves a `KoogHttpClient.Factory` via ServiceLoader. Throws [ClassNotFoundException] if
     * the interface is missing, [IllegalStateException] if no implementation is registered.
     * Also used by `fetchOllamaModelIds`.
     */
    fun resolveHttpClientFactory(): Any {
        val factoryClass = Class.forName(HTTP_CLIENT_FACTORY_FQCN)
        val loader =
            java.util.ServiceLoader.load(
                @Suppress("UNCHECKED_CAST") (factoryClass as Class<Any>),
            )
        return loader.firstOrNull()
            ?: error(
                "No KoogHttpClient.Factory implementation found via ServiceLoader. " +
                    "Add 'ai.koog:http-client-ktor-jvm' to the runtime classpath.",
            )
    }

    private fun reflectiveClientWithKey(
        fqcn: String,
        apiKey: String?,
    ): LLMClient {
        requireNotNull(apiKey) {
            "$fqcn requires an API key — use ApiKeyVault.put() to store one."
        }
        val cls = Class.forName(fqcn)
        val factory = resolveHttpClientFactory()
        val factoryClass = Class.forName(HTTP_CLIENT_FACTORY_FQCN)
        val ctor = cls.getConstructor(String::class.java, factoryClass)

        @Suppress("UNCHECKED_CAST")
        return ctor.newInstance(apiKey, factory) as LLMClient
    }

    fun openAi(apiKey: String?): LLMClient = reflectiveClientWithKey(fqcn = OPENAI_CLIENT_FQCN, apiKey = apiKey)

    fun anthropic(apiKey: String?): LLMClient = reflectiveClientWithKey(fqcn = ANTHROPIC_CLIENT_FQCN, apiKey = apiKey)

    fun google(apiKey: String?): LLMClient = reflectiveClientWithKey(fqcn = GOOGLE_CLIENT_FQCN, apiKey = apiKey)

    fun ollama(): LLMClient {
        val cls = Class.forName(OLLAMA_CLIENT_FQCN)
        val factory = resolveHttpClientFactory()
        val factoryClass = Class.forName(HTTP_CLIENT_FACTORY_FQCN)
        val ctor = cls.getConstructor(factoryClass)

        @Suppress("UNCHECKED_CAST")
        return ctor.newInstance(factory) as LLMClient
    }

    /**
     * Reflective factory for GonkaLLMClient. The broker base URL always comes from koog-gonka's
     * own `GonkaAuth.DEFAULT_BROKER_URL` constant — there is no baseUrl override surface here,
     * closing off base-URL-injection/SSRF risk. Only ApiKey auth is wired (never Wallet).
     *
     * SECURITY NOTE: `auth` holds the plaintext API key and its upstream `toString()` renders it
     * verbatim — never log, print, or string-interpolate `auth` or an exception wrapping it.
     */
    fun gonka(apiKey: String?): LLMClient {
        requireNotNull(apiKey) {
            "$GONKA_CLIENT_FQCN requires an API key — use ApiKeyVault.put() to store one."
        }
        val brokerUrl = Class.forName(GONKA_AUTH_FQCN).getField("DEFAULT_BROKER_URL").get(null) as String
        val apiKeyCls = Class.forName(GONKA_AUTH_APIKEY_FQCN)
        val auth = apiKeyCls.getConstructor(String::class.java, String::class.java).newInstance(apiKey, brokerUrl)
        val clientCtor = Class.forName(GONKA_CLIENT_FQCN).getConstructor(apiKeyCls)

        @Suppress("UNCHECKED_CAST")
        return clientCtor.newInstance(auth) as LLMClient
    }

    /** Wraps a custom SPI provider's `buildClient` result (typed `Any` in the SPI) as an [LLMClient]. */
    @Suppress("UNCHECKED_CAST")
    fun fromSpiClient(client: Any): LLMClient = client as LLMClient
}
