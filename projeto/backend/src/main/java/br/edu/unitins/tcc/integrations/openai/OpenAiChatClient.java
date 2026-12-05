package br.edu.unitins.tcc.integrations.openai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;

import org.jboss.logging.Logger;

import br.edu.unitins.tcc.integrations.llm.ChatGateway;
import br.edu.unitins.tcc.integrations.llm.ChatMetadata;
import br.edu.unitins.tcc.integrations.llm.LlmProvider;
import br.edu.unitins.tcc.integrations.ollama.LlmTimeoutException;
import br.edu.unitins.tcc.integrations.ollama.LlmUnavailableException;
import br.edu.unitins.tcc.integrations.ollama.OllamaCallBudget;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatResult;
import br.edu.unitins.tcc.integrations.openai.OpenAiDtos.ChatCompletionRequest;
import br.edu.unitins.tcc.integrations.openai.OpenAiDtos.ChatCompletionResponse;
import br.edu.unitins.tcc.integrations.openai.OpenAiDtos.Choice;
import br.edu.unitins.tcc.integrations.openai.OpenAiDtos.Message;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import io.smallrye.mutiny.TimeoutException;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

/**
 * Chat do braço hospedado pela API da OpenAI ({@code POST /v1/chat/completions}). Envia as mesmas
 * mensagens do Ollama e o mesmo schema de {@link OllamaDtos#recommendationFormat}, com o mesmo
 * deadline absoluto. Não há retry: qualquer falha bloqueia a geração. Uma recusa do modelo vira o
 * conteúdo bruto, para o parser recusá-la como formato inválido.
 */
@ApplicationScoped
@Typed(OpenAiChatClient.class)
public class OpenAiChatClient implements ChatGateway {

    private static final Logger LOG = Logger.getLogger(OpenAiChatClient.class);

    private final OpenAiRestClientFactory clients;
    private final OllamaCallBudget budget;
    private final OpenAiConfig config;

    @Inject
    public OpenAiChatClient(OpenAiRestClientFactory clients, OllamaCallBudget budget, OpenAiConfig config) {
        this.clients = clients;
        this.budget = budget;
        this.config = config;
    }

    @Override
    public LlmProvider provider() {
        return LlmProvider.OPENAI;
    }

    @Override
    public ChatResult chat(ChatRequest request, GenerationSettings configuration, UUID alertId) {
        if (configuration == null) {
            throw new IllegalArgumentException("A configuração runtime é obrigatória");
        }
        if (request == null || request.messages().isEmpty()) {
            throw new IllegalArgumentException("A conversa não pode estar vazia");
        }
        String apiKey = config.apiKey().filter(key -> !key.isBlank())
                .orElseThrow(() -> new LlmUnavailableException("OPENAI_API_KEY não está configurada", null));
        JsonObject schema = OllamaDtos.recommendationFormat(
                request.allowedActions(), request.allowedHistoricalCaseIds(), request.requiredClassification());
        Optional<JsonObject> strict = StrictSchema.translate(schema);
        JsonObject responseFormat = new JsonObject()
                .put("type", "json_schema")
                .put("json_schema", new JsonObject()
                        .put("name", "recommendation")
                        .put("strict", strict.isPresent())
                        .put("schema", strict.orElse(schema)));
        Long seed = config.sendSeed() ? configuration.seed() : null;
        ChatCompletionRequest body = new ChatCompletionRequest(
                configuration.llmModel(), request.messages(), responseFormat, configuration.temperature(),
                config.reasoningEffort(), seed, config.maxCompletionTokens());
        try {
            ChatCompletionResponse response = clients.create(configuration).complete("Bearer " + apiKey, body)
                    .await().atMost(budget.callDeadline(configuration));
            List<Choice> choices = response == null ? null : response.choices();
            Choice choice = choices == null || choices.isEmpty() ? null : choices.getFirst();
            Message message = choice == null ? null : choice.message();
            String content = message == null ? null
                    : message.refusal() != null && !message.refusal().isBlank() ? message.refusal()
                    : message.content();
            if (content == null || content.isBlank()) {
                throw new LlmUnavailableException("A OpenAI retornou uma resposta vazia", null);
            }
            return new ChatResult(content, new ChatMetadata(
                    LlmProvider.OPENAI.id(), response.model(), response.systemFingerprint(),
                    response.usage() == null ? null : response.usage().promptTokens(),
                    response.usage() == null ? null : response.usage().completionTokens(),
                    response.usage() == null ? null : response.usage().reasoningTokens(),
                    strict.isPresent(), seed != null, config.reasoningEffort(), choice.finishReason()));
        } catch (TimeoutException exception) {
            throw new LlmTimeoutException("O modelo não respondeu dentro do limite configurado", exception);
        } catch (WebApplicationException exception) {
            LOG.warnf("A OpenAI recusou a chamada: %s", describe(exception));
            throw new LlmUnavailableException("A OpenAI não está disponível", exception);
        } catch (ProcessingException | CompletionException exception) {
            throw new LlmUnavailableException("A OpenAI não está disponível", exception);
        }
    }

    /**
     * Status HTTP e os campos {@code type}, {@code code} e {@code param} do erro. A mensagem do erro
     * não é registrada, porque a OpenAI pode ecoar parte da chave nela.
     */
    static String describe(WebApplicationException exception) {
        int status = exception.getResponse() == null ? -1 : exception.getResponse().getStatus();
        StringBuilder text = new StringBuilder("HTTP ").append(status);
        try {
            JsonObject error = new JsonObject(exception.getResponse().readEntity(String.class)).getJsonObject("error");
            if (error != null) {
                for (String field : List.of("type", "code", "param")) {
                    if (error.getValue(field) != null) {
                        text.append(' ').append(field).append('=').append(error.getValue(field));
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // corpo ausente ou não JSON: fica só o status
        }
        return text.toString();
    }
}
