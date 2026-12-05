package br.edu.unitins.tcc.integrations.ollama;

import java.util.concurrent.TimeUnit;

import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;

@ApplicationScoped
class OllamaClientProducer implements OllamaRestClientFactory {
    private final OllamaConfig config;
    private final OllamaCallBudget budget;

    @Inject
    OllamaClientProducer(OllamaConfig config, OllamaCallBudget budget) {
        this.config = config;
        this.budget = budget;
    }

    @Override
    public OllamaRestClient create(GenerationSettings configuration) {
        return QuarkusRestClientBuilder.newBuilder()
                .baseUri(config.baseUrl())
                .connectTimeout(budget.connectTimeoutMillis(configuration), TimeUnit.MILLISECONDS)
                .readTimeout(budget.timeoutMillis(configuration), TimeUnit.MILLISECONDS)
                .build(OllamaRestClient.class);
    }
}
