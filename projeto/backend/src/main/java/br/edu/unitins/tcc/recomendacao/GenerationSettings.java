package br.edu.unitins.tcc.recomendacao;

import java.time.Duration;

/**
 * Configuração congelada efetiva do gerador. Só a semente pode divergir do manifesto
 * {@code frozen-runtime.properties}; {@code configFingerprint} identifica o manifesto efetivo.
 */
public record GenerationSettings(
        String llmModel,
        String embeddingModel,
        String promptVersion,
        String promptResource,
        String promptText,
        int topK,
        double temperature,
        long seed,
        Duration timeout,
        String configFingerprint) {

    public static final long PRIMARY_SEED = 42L;

    public boolean primarySeed() {
        return seed == PRIMARY_SEED;
    }
}
