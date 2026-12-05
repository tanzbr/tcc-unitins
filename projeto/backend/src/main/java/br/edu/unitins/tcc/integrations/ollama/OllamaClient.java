package br.edu.unitins.tcc.integrations.ollama;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;

import br.edu.unitins.tcc.integrations.llm.ChatGateway;
import br.edu.unitins.tcc.integrations.llm.ChatMetadata;
import br.edu.unitins.tcc.integrations.llm.LlmProvider;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatApiRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatApiResponse;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatOptions;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatResult;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.EmbedApiRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.EmbedApiResponse;
import io.smallrye.mutiny.TimeoutException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

@ApplicationScoped
@Typed(OllamaClient.class)
public class OllamaClient implements ChatGateway {

    static final int EMBEDDING_DIMENSIONS = 768;

    private final OllamaRestClientFactory clients;
    private final OllamaCallBudget budget;

    @Inject
    public OllamaClient(OllamaRestClientFactory clients, OllamaCallBudget budget) {
        this.clients = clients;
        this.budget = budget;
    }

    @Override
    public LlmProvider provider() {
        return LlmProvider.OLLAMA;
    }

    @Override
    public ChatResult chat(ChatRequest request, GenerationSettings configuration, UUID alertId) {
        if (configuration == null) {
            throw new IllegalArgumentException("A configuração runtime é obrigatória");
        }
        if (request == null || request.messages().isEmpty()) {
            throw new IllegalArgumentException("A conversa do Ollama não pode estar vazia");
        }
        ChatApiRequest apiRequest = new ChatApiRequest(
                configuration.llmModel(),
                request.messages(),
                OllamaDtos.recommendationFormat(
                        request.allowedActions(), request.allowedHistoricalCaseIds(),
                        request.requiredClassification()),
                new ChatOptions(configuration.temperature(), configuration.seed()),
                false);
        try {
            ChatApiResponse response = clients.create(configuration).chat(apiRequest)
                    .await().atMost(budget.callDeadline(configuration));
            String content = response == null || response.message() == null
                    ? null
                    : response.message().content();
            if (content == null || content.isBlank()) {
                throw new LlmUnavailableException("O Ollama retornou uma resposta vazia", null);
            }
            // O format do Ollama impõe o schema inteiro na decodificação, sempre com semente.
            return new ChatResult(content, new ChatMetadata(
                    LlmProvider.OLLAMA.id(), response.model(), null, response.promptEvalCount(),
                    response.evalCount(), null, true, true, null, response.doneReason()));
        } catch (TimeoutException exception) {
            throw new LlmTimeoutException("O modelo não respondeu dentro do limite configurado", exception);
        } catch (ProcessingException | WebApplicationException | CompletionException exception) {
            throw new LlmUnavailableException("O Ollama não está disponível", exception);
        }
    }

    public float[] embed(
            String model, String text, GenerationSettings configuration, UUID alertId) {
        if (configuration == null || model == null || model.isBlank() || text == null || text.isBlank()) {
            throw new IllegalArgumentException("Modelo e texto do embedding são obrigatórios");
        }
        try {
            EmbedApiResponse response = clients.create(configuration).embed(new EmbedApiRequest(model, text))
                    .await().atMost(budget.callDeadline(configuration));
            List<float[]> embeddings = response == null ? null : response.embeddings();
            float[] vector = embeddings == null || embeddings.size() != 1 ? null : embeddings.getFirst();
            validate(vector);
            return vector.clone();
        } catch (TimeoutException | ProcessingException | WebApplicationException | CompletionException exception) {
            throw new LlmUnavailableException("O Ollama não respondeu dentro do limite configurado", exception);
        }
    }

    private static void validate(float[] vector) {
        if (vector == null || vector.length != EMBEDDING_DIMENSIONS) {
            throw new InvalidEmbeddingException("O embedding deve conter exatamente 768 dimensões");
        }
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                throw new InvalidEmbeddingException("O embedding contém valor não finito");
            }
        }
    }
}
