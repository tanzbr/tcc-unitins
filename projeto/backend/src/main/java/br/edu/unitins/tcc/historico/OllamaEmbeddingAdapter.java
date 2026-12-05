package br.edu.unitins.tcc.historico;

import java.util.UUID;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.integrations.ollama.OllamaClient;
import io.quarkus.arc.profile.UnlessBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
@UnlessBuildProfile("test")
public class OllamaEmbeddingAdapter implements EmbeddingPort {

    private final OllamaClient client;

    @Inject
    public OllamaEmbeddingAdapter(OllamaClient client) {
        this.client = client;
    }

    @Override
    public float[] embed(
            String text, EmbeddingPurpose purpose, UUID alertId,
            GenerationSettings configuration) {
        if (purpose == null || configuration == null) {
            throw new IllegalArgumentException("Propósito e configuração do embedding são obrigatórios");
        }
        return client.embed(configuration.embeddingModel(), purpose.apply(text), configuration, alertId);
    }
}
