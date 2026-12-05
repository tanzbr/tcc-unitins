package br.edu.unitins.tcc.integrations.ollama;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import br.edu.unitins.tcc.integrations.llm.LlmProvider;
import br.edu.unitins.tcc.integrations.openai.OpenAiConfig;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Verifica, antes de uma rodada, se o Ollama responde e tem os dois modelos congelados. Usa um
 * cliente próprio para {@code GET /api/tags}; o cliente do núcleo gerador não é tocado. No braço
 * hospedado ({@code tcc.llm.provider=openai}) o Ollama só precisa do embedding e a chave da API
 * precisa estar no ambiente; a OpenAI não é chamada aqui.
 */
@ApplicationScoped
public class OllamaReadiness {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @Inject
    OllamaConfig config;

    @Inject
    OpenAiConfig hosted;

    @ConfigProperty(name = "tcc.llm.provider")
    String provider;

    @Path("/api/tags")
    @Produces(MediaType.APPLICATION_JSON)
    public interface TagsClient {
        @GET
        Tags tags();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tags(List<Model> models) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Model(String name, String model) {
    }

    /** Problemas encontrados; lista vazia significa pronto. */
    public List<String> problems(GenerationSettings settings) {
        Tags tags;
        try {
            tags = QuarkusRestClientBuilder.newBuilder()
                    .baseUri(config.baseUrl())
                    .connectTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                    .readTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                    .build(TagsClient.class)
                    .tags();
        } catch (RuntimeException exception) {
            return List.of("O Ollama não respondeu em " + config.baseUrl() + "/api/tags");
        }
        Set<String> available = tags == null || tags.models() == null ? Set.of() : tags.models().stream()
                .flatMap(model -> java.util.stream.Stream.of(model.name(), model.model()))
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        List<String> problems = new ArrayList<>();
        boolean hostedChat = LlmProvider.of(provider) == LlmProvider.OPENAI;
        if (hostedChat && hosted.apiKey().filter(key -> !key.isBlank()).isEmpty()) {
            problems.add("OPENAI_API_KEY não está configurada no ambiente do backend");
        }
        List<String> requiredModels = hostedChat
                ? List.of(settings.embeddingModel())
                : List.of(settings.llmModel(), settings.embeddingModel());
        for (String required : requiredModels) {
            if (!available.contains(required)) {
                problems.add("O Ollama não tem o modelo " + required + " (baixe com ollama pull " + required + ")");
            }
        }
        return problems;
    }
}
