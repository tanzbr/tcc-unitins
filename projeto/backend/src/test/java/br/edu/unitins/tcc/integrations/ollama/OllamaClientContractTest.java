package br.edu.unitins.tcc.integrations.ollama;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.recomendacao.GenerationSettingsFixtures;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatApiRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatApiResponse;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatMessage;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.EmbedApiRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.EmbedApiResponse;
import jakarta.ws.rs.ProcessingException;
import io.smallrye.mutiny.Uni;

class OllamaClientContractTest {

    @Test
    void sendsConstrainedJsonChatRequestAndReturnsRawModelContent() {
        FakeRestClient rest = new FakeRestClient();
        rest.chatResponse = new ChatApiResponse(
                "mistral:7b-instruct-v0.3-q4_K_M",
                new ChatMessage("assistant", "{\"type\":\"INFORMATIVE\"}"));
        OllamaClient client = client(rest);

        var result = client.chat(new ChatRequest(List.of(
                new ChatMessage("system", "Regras"),
                new ChatMessage("user", "Alerta")), Map.of(), List.of(), "HIGH"),
                GenerationSettingsFixtures.snapshot(), UUID.randomUUID());

        assertEquals("mistral:7b-instruct-v0.3-q4_K_M", rest.chatRequest.model());
        assertEquals(List.of(
                new ChatMessage("system", "Regras"),
                new ChatMessage("user", "Alerta")), rest.chatRequest.messages());
        var format = (io.vertx.core.json.JsonObject) rest.chatRequest.format();
        assertEquals("object", format.getString("type"));
        assertEquals(false, format.getBoolean("additionalProperties"));
        assertEquals(List.of(
                "type", "classification", "summary", "rationale",
                "actionSlug", "parameters", "historicalCaseIds"),
                format.getJsonArray("required").getList());
        assertEquals(0, format.getJsonObject("properties")
                .getJsonObject("historicalCaseIds").getInteger("maxItems"));
        assertEquals(List.of("INFORMATIVE"), format.getJsonObject("properties")
                .getJsonObject("type").getJsonArray("enum").getList());
        assertEquals(List.of("HIGH"), format.getJsonObject("properties")
                .getJsonObject("classification").getJsonArray("enum").getList());
        assertEquals(false, format.getJsonObject("properties")
                .getJsonObject("parameters").getBoolean("additionalProperties"));
        assertEquals(0.0, rest.chatRequest.options().temperature());
        assertEquals(42, rest.chatRequest.options().seed());
        assertEquals(false, rest.chatRequest.stream());
        assertEquals("{\"type\":\"INFORMATIVE\"}", result.rawResponse());
    }

    @Test
    void returnsValidEmbeddingAndRejectsEmptyWrongSizedOrNanVectors() {
        FakeRestClient rest = new FakeRestClient();
        OllamaClient client = client(rest);
        float[] valid = vector(768, 0.25f);
        rest.embedResponse = new EmbedApiResponse(List.of(valid));

        var configuration = GenerationSettingsFixtures.snapshot();
        UUID alertId = UUID.randomUUID();
        assertArrayEquals(valid, client.embed("nomic-embed-text:v1.5", "alerta", configuration, alertId));
        assertEquals(new EmbedApiRequest("nomic-embed-text:v1.5", "alerta"), rest.embedRequest);

        rest.embedResponse = new EmbedApiResponse(List.of());
        assertThrows(InvalidEmbeddingException.class,
                () -> client.embed("nomic-embed-text:v1.5", "alerta", configuration, alertId));

        rest.embedResponse = new EmbedApiResponse(List.of(vector(767, 0.25f)));
        assertThrows(InvalidEmbeddingException.class,
                () -> client.embed("nomic-embed-text:v1.5", "alerta", configuration, alertId));

        float[] nan = vector(768, 0.25f);
        nan[12] = Float.NaN;
        rest.embedResponse = new EmbedApiResponse(List.of(nan));
        assertThrows(InvalidEmbeddingException.class,
                () -> client.embed("nomic-embed-text:v1.5", "alerta", configuration, alertId));
    }

    @Test
    void mapsTransportFailureToTypedUnavailableError() {
        FakeRestClient rest = new FakeRestClient();
        rest.chatFailure = new ProcessingException("timeout");
        OllamaClient client = client(rest);

        assertThrows(LlmUnavailableException.class,
                () -> client.chat(
                        new ChatRequest(List.of(new ChatMessage("user", "alerta"))),
                        GenerationSettingsFixtures.snapshot(), UUID.randomUUID()));
    }

    @Test
    void mapsRefusedConnectionToTypedUnavailableError() {
        FakeRestClient rest = new FakeRestClient();
        rest.chatFailure = new java.net.ConnectException("Connection refused");
        rest.embedFailure = new java.net.ConnectException("Connection refused");
        OllamaClient client = client(rest);

        assertThrows(LlmUnavailableException.class,
                () -> client.chat(
                        new ChatRequest(List.of(new ChatMessage("user", "alerta"))),
                        GenerationSettingsFixtures.snapshot(), UUID.randomUUID()));
        assertThrows(LlmUnavailableException.class,
                () -> client.embed("nomic-embed-text:v1.5", "alerta", GenerationSettingsFixtures.snapshot(),
                        UUID.randomUUID()));
    }

    private static float[] vector(int size, float value) {
        float[] vector = new float[size];
        java.util.Arrays.fill(vector, value);
        return vector;
    }

    private static OllamaClient client(OllamaRestClient restClient) {
        OllamaCallBudget budget = new OllamaCallBudget();
        return new OllamaClient(configuration -> restClient, budget);
    }

    private static final class FakeRestClient implements OllamaRestClient {
        private ChatApiRequest chatRequest;
        private ChatApiResponse chatResponse;
        private EmbedApiRequest embedRequest;
        private EmbedApiResponse embedResponse;
        private Throwable chatFailure;
        private Throwable embedFailure;

        @Override
        public Uni<ChatApiResponse> chat(ChatApiRequest request) {
            chatRequest = request;
            if (chatFailure != null) {
                return Uni.createFrom().failure(chatFailure);
            }
            return Uni.createFrom().item(chatResponse);
        }

        @Override
        public Uni<EmbedApiResponse> embed(EmbedApiRequest request) {
            embedRequest = request;
            if (embedFailure != null) {
                return Uni.createFrom().failure(embedFailure);
            }
            return Uni.createFrom().item(embedResponse);
        }
    }
}
