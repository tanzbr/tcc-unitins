package br.edu.unitins.tcc.integrations.openai;

import java.net.URI;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Braço hospedado ({@code tcc.llm.provider=openai}). A chave vem só de {@code OPENAI_API_KEY}
 * no ambiente e nunca é gravada nem registrada em log.
 */
@ConfigMapping(prefix = "tcc.llm.hosted")
public interface OpenAiConfig {

    @WithDefault("https://api.openai.com")
    URI baseUrl();

    Optional<String> apiKey();

    /** Envia a semente da rodada; congelado em {@code true} no manifesto hospedado. */
    @WithDefault("true")
    boolean sendSeed();

    @WithDefault("none")
    String reasoningEffort();

    @WithDefault("2048")
    int maxCompletionTokens();
}
