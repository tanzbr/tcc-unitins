package br.edu.unitins.tcc.recomendacao;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class GenerationSettingsFixtures {
    private GenerationSettingsFixtures() {
    }

    public static GenerationSettings snapshot() {
        return snapshot("{{ALERT}}\n{{HISTORICAL_CASES}}\n{{ALLOWED_CATALOG}}");
    }

    public static GenerationSettings defaultPromptSnapshot() {
        try (var stream = GenerationSettingsFixtures.class
                .getResourceAsStream("/prompts/recommendation-v5.txt")) {
            if (stream == null) {
                throw new IllegalStateException("Template de teste não encontrado");
            }
            return snapshot(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Falha ao carregar o template de teste", exception);
        }
    }

    public static GenerationSettings snapshot(String promptText) {
        return new GenerationSettings(
                "mistral:7b-instruct-v0.3-q4_K_M",
                "nomic-embed-text:v1.5",
                "recommendation-v5",
                "/prompts/recommendation-v5.txt",
                promptText,
                5,
                0.0,
                42L,
                Duration.ofSeconds(30),
                "fingerprint-de-teste");
    }
}
