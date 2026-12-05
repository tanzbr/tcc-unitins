package br.edu.unitins.tcc.integrations.openai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import br.edu.unitins.tcc.integrations.llm.ChatMetadata;
import br.edu.unitins.tcc.integrations.ollama.LlmTimeoutException;
import br.edu.unitins.tcc.integrations.ollama.LlmUnavailableException;
import br.edu.unitins.tcc.integrations.ollama.OllamaCallBudget;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatMessage;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatResult;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

/**
 * Corpo, cabeçalho e mapeamento de respostas do cliente OpenAI, no fio, contra um servidor HTTP
 * local. A API real nunca é chamada.
 */
@QuarkusTest
class OpenAiChatClientTest {

    private static final String KEY = "chave-de-teste";
    private static final UUID HISTORICAL = UUID.fromString("20000000-0000-4000-8000-000000000021");
    private static final JsonObject BLOCK_SCHEMA = new JsonObject(
            "{\"type\":\"object\",\"required\":[\"ip\",\"agentId\",\"timeoutSeconds\"],\"additionalProperties\":false,"
                    + "\"properties\":{\"ip\":{\"type\":\"string\"},\"agentId\":{\"type\":\"string\"},"
                    + "\"timeoutSeconds\":{\"type\":\"integer\"}}}");
    private static final JsonObject NOTIFY_SCHEMA = new JsonObject(
            "{\"type\":\"object\",\"required\":[\"subject\",\"summary\"],\"additionalProperties\":false,"
                    + "\"properties\":{\"subject\":{\"type\":\"string\"},\"summary\":{\"type\":\"string\"}}}");

    private static HttpServer server;
    private static final List<JsonObject> BODIES = new ArrayList<>();
    private static final List<String> AUTHORIZATIONS = new ArrayList<>();
    private static volatile int status;
    private static volatile String response;
    private static volatile long delayMillis;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", OpenAiChatClientTest::handle);
        server.start();
    }

    @AfterAll
    static void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @BeforeEach
    void reset() {
        synchronized (BODIES) {
            BODIES.clear();
            AUTHORIZATIONS.clear();
        }
        status = 200;
        delayMillis = 0;
        response = completion(new JsonObject().put("role", "assistant").put("content", "{\"ok\":true}"));
    }

    @Test
    void corpoComSchemaEstritoTemperaturaEsforcoESemente() {
        ChatRequest request = singleAction();

        ChatResult result = client(true).chat(request, settings(42L, Duration.ofSeconds(5)), UUID.randomUUID());

        JsonObject body = onlyBody();
        assertEquals("Bearer " + KEY, AUTHORIZATIONS.getFirst());
        assertEquals("gpt-6-luna", body.getString("model"));
        assertEquals(new JsonArray().add(new JsonObject().put("role", "user").put("content", "PROMPT")),
                body.getJsonArray("messages"));
        assertEquals(0.0, body.getDouble("temperature"));
        assertEquals("none", body.getString("reasoning_effort"));
        assertEquals(42L, body.getLong("seed"));
        assertEquals(2048, body.getInteger("max_completion_tokens"));
        JsonObject format = body.getJsonObject("response_format");
        assertEquals("json_schema", format.getString("type"));
        JsonObject jsonSchema = format.getJsonObject("json_schema");
        assertEquals("recommendation", jsonSchema.getString("name"));
        assertTrue(jsonSchema.getBoolean("strict"));
        JsonObject expected = OllamaDtos.recommendationFormat(
                request.allowedActions(), request.allowedHistoricalCaseIds(), request.requiredClassification());
        expected.getJsonObject("properties").getJsonObject("summary").remove("minLength");
        expected.getJsonObject("properties").getJsonObject("rationale").remove("minLength");
        assertEquals(expected, jsonSchema.getJsonObject("schema"));
        assertFalse(jsonSchema.getJsonObject("schema").encode().contains("minLength"));
        assertEquals("{\"ok\":true}", result.rawResponse());
    }

    @Test
    void objetoLivreSegueComOMesmoSchemaSemModoEstrito() {
        ChatRequest request = new ChatRequest(
                List.of(new ChatMessage("user", "PROMPT")),
                Map.of("bloquear-ip-firewall", BLOCK_SCHEMA, "notificar-analistas", NOTIFY_SCHEMA),
                List.of(HISTORICAL), "HIGH");

        ChatResult result = client(true).chat(request, settings(43L, Duration.ofSeconds(5)), UUID.randomUUID());

        JsonObject jsonSchema = onlyBody().getJsonObject("response_format").getJsonObject("json_schema");
        assertFalse(jsonSchema.getBoolean("strict"));
        assertEquals(OllamaDtos.recommendationFormat(
                request.allowedActions(), request.allowedHistoricalCaseIds(), request.requiredClassification()),
                jsonSchema.getJsonObject("schema"));
        assertFalse(result.metadata().strictSchema());
    }

    @Test
    void sementeDesligadaNaoEnviaSeed() {
        ChatResult result = client(false).chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID());

        assertFalse(onlyBody().containsKey("seed"));
        assertFalse(result.metadata().seedSent());
    }

    @Test
    void metadadosDaResposta() {
        ChatResult result = client(true).chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID());

        ChatMetadata metadata = result.metadata();
        assertEquals("openai", metadata.provider());
        assertEquals("gpt-6-luna-2026-09-30", metadata.responseModel());
        assertEquals("fp_teste", metadata.systemFingerprint());
        assertEquals(1234, metadata.promptTokens());
        assertEquals(56, metadata.completionTokens());
        assertEquals(0, metadata.reasoningTokens());
        assertTrue(metadata.strictSchema());
        assertTrue(metadata.seedSent());
        assertEquals("none", metadata.reasoningEffort());
        assertEquals("stop", metadata.finishReason());
        assertEquals(new JsonObject()
                .put("provider", "openai").put("responseModel", "gpt-6-luna-2026-09-30")
                .put("systemFingerprint", "fp_teste").put("promptTokens", 1234).put("completionTokens", 56)
                .put("reasoningTokens", 0)
                .put("strictSchema", true).put("seedSent", true).put("reasoningEffort", "none")
                .put("finishReason", "stop"), metadata.toJson());
    }

    @Test
    void impressaoDoSistemaNulaETolerada() {
        response = new JsonObject(response).putNull("system_fingerprint").encode();

        ChatResult result = client(true).chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID());

        assertNull(result.metadata().systemFingerprint());
        assertFalse(result.metadata().toJson().containsKey("systemFingerprint"));
        assertEquals("{\"ok\":true}", result.rawResponse());
    }

    @Test
    void recusaViraConteudoBruto() {
        response = completion(new JsonObject().put("role", "assistant").putNull("content")
                .put("refusal", "Não posso ajudar com isso."));

        ChatResult result = client(true).chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID());

        assertEquals("Não posso ajudar com isso.", result.rawResponse());
    }

    @Test
    void conteudoVazioFicaIndisponivel() {
        response = completion(new JsonObject().put("role", "assistant").put("content", ""));

        assertThrows(LlmUnavailableException.class, () -> client(true)
                .chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID()));
    }

    @Test
    void erroHttpFicaIndisponivelSemRetry() {
        status = 400;
        response = "{\"error\":{\"message\":\"Incorrect API key provided: sk-abc***xyz\","
                + "\"type\":\"invalid_request_error\",\"param\":\"seed\",\"code\":\"unsupported_parameter\"}}";

        assertThrows(LlmUnavailableException.class, () -> client(true)
                .chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID()));
        assertEquals(1, bodies().size());

        status = 500;
        response = "{}";
        assertThrows(LlmUnavailableException.class, () -> client(true)
                .chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID()));
    }

    @Test
    void descricaoDoErroNaoRegistraAMensagem() {
        String description = OpenAiChatClient.describe(new jakarta.ws.rs.WebApplicationException(
                jakarta.ws.rs.core.Response.status(400).entity("{\"error\":{\"message\":\"Incorrect API key "
                        + "provided: sk-abc***xyz\",\"type\":\"invalid_request_error\",\"param\":\"seed\","
                        + "\"code\":\"unsupported_parameter\"}}").build()));

        assertEquals("HTTP 400 type=invalid_request_error code=unsupported_parameter param=seed", description);
    }

    @Test
    void prazoEsgotadoViraTimeout() {
        delayMillis = 2_000;

        assertThrows(LlmTimeoutException.class, () -> client(true)
                .chat(singleAction(), settings(42L, Duration.ofMillis(300)), UUID.randomUUID()));
    }

    @Test
    void semChaveNaoChamaAApi() {
        OpenAiChatClient client = new OpenAiChatClient(
                configuration -> rest(), new OllamaCallBudget(), new Config(Optional.empty(), true));

        assertThrows(LlmUnavailableException.class,
                () -> client.chat(singleAction(), settings(42L, Duration.ofSeconds(5)), UUID.randomUUID()));
        assertTrue(bodies().isEmpty());
    }

    private static ChatRequest singleAction() {
        return new ChatRequest(
                List.of(new ChatMessage("user", "PROMPT")),
                Map.of("bloquear-ip-firewall", BLOCK_SCHEMA), List.of(HISTORICAL), "HIGH");
    }

    private static OpenAiChatClient client(boolean sendSeed) {
        return new OpenAiChatClient(configuration -> rest(), new OllamaCallBudget(), new Config(Optional.of(KEY), sendSeed));
    }

    private static OpenAiRestClient rest() {
        return QuarkusRestClientBuilder.newBuilder()
                .baseUri(URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
                .build(OpenAiRestClient.class);
    }

    private static GenerationSettings settings(long seed, Duration timeout) {
        return new GenerationSettings("gpt-6-luna", "nomic-embed-text:v1.5", "recommendation-v5",
                "/prompts/recommendation-v5.txt", "template", 10, 0.0, seed, timeout, "fixture");
    }

    private static String completion(JsonObject message) {
        return new JsonObject()
                .put("id", "chatcmpl-teste")
                .put("model", "gpt-6-luna-2026-09-30")
                .put("system_fingerprint", "fp_teste")
                .put("choices", new JsonArray().add(new JsonObject()
                        .put("index", 0).put("message", message).put("finish_reason", "stop")))
                .put("usage", new JsonObject().put("prompt_tokens", 1234).put("completion_tokens", 56)
                        .put("total_tokens", 1290)
                        .put("completion_tokens_details", new JsonObject().put("reasoning_tokens", 0)))
                .encode();
    }

    private static JsonObject onlyBody() {
        List<JsonObject> bodies = bodies();
        assertEquals(1, bodies.size());
        return bodies.getFirst();
    }

    private static List<JsonObject> bodies() {
        synchronized (BODIES) {
            return List.copyOf(BODIES);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        synchronized (BODIES) {
            BODIES.add(new JsonObject(new String(body, StandardCharsets.UTF_8)));
            AUTHORIZATIONS.add(exchange.getRequestHeaders().getFirst("Authorization"));
        }
        if (delayMillis > 0) {
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        try {
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        } catch (IOException ignored) {
            // o cliente desistiu (prazo esgotado)
        }
    }

    private record Config(Optional<String> apiKey, boolean sendSeed) implements OpenAiConfig {
        @Override
        public URI baseUrl() {
            return URI.create("http://127.0.0.1:1");
        }

        @Override
        public String reasoningEffort() {
            return "none";
        }

        @Override
        public int maxCompletionTokens() {
            return 2048;
        }
    }
}
