package br.edu.unitins.tcc.integrations.openai;

import java.util.concurrent.TimeUnit;

import br.edu.unitins.tcc.integrations.ollama.OllamaCallBudget;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
class OpenAiClientProducer implements OpenAiRestClientFactory {
    private final OpenAiConfig config;
    private final OllamaCallBudget budget;

    @Inject
    OpenAiClientProducer(OpenAiConfig config, OllamaCallBudget budget) {
        this.config = config;
        this.budget = budget;
    }

    @Override
    public OpenAiRestClient create(GenerationSettings configuration) {
        return QuarkusRestClientBuilder.newBuilder()
                .baseUri(config.baseUrl())
                .connectTimeout(budget.connectTimeoutMillis(configuration), TimeUnit.MILLISECONDS)
                .readTimeout(budget.timeoutMillis(configuration), TimeUnit.MILLISECONDS)
                .build(OpenAiRestClient.class);
    }
}
