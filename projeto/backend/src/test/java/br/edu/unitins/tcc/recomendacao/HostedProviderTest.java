package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import br.edu.unitins.tcc.alerta.CorpusImportService;
import br.edu.unitins.tcc.integrations.llm.ChatGateway;
import br.edu.unitins.tcc.integrations.llm.LlmProvider;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

/**
 * Braço hospedado de ponta a ponta com {@code tcc.llm.provider=openai}: manifesto próprio,
 * cliente OpenAI escolhido, metadados gravados e pré-verificação sem o modelo de chat no Ollama.
 * Um servidor local faz o papel da OpenAI e do {@code /api/tags} do Ollama.
 */
@QuarkusTest
@TestProfile(HostedProviderTest.Hosted.class)
class HostedProviderTest {

    private static final int PORT = 18436;

    public static class Hosted implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "tcc.llm.provider", "openai",
                    "tcc.llm.model", "gpt-6-luna",
                    "tcc.llm.hosted.base-url", "http://127.0.0.1:" + PORT,
                    "tcc.llm.hosted.api-key", "chave-de-teste",
                    "tcc.ollama.base-url", "http://127.0.0.1:" + PORT);
        }
    }

    private static HttpServer server;
    private static final List<JsonObject> REQUESTS = new ArrayList<>();

    @Inject
    ChatGateway gateway;

    @Inject
    GenerationSettings settings;

    @Inject
    RunService runs;

    @Inject
    CorpusImportService corpus;

    @Inject
    GenerationExecutor executor;

    @Inject
    DataSource dataSource;

    @Inject
    br.edu.unitins.tcc.historico.HistoricalImportService historical;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.createContext("/v1/chat/completions", HostedProviderTest::completion);
        server.createContext("/api/tags", exchange -> respond(exchange, new JsonObject().put("models", new JsonArray()
                .add(new JsonObject().put("name", "nomic-embed-text:v1.5").put("model", "nomic-embed-text:v1.5")))
                .encode()));
        server.start();
    }

    @AfterAll
    static void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        synchronized (REQUESTS) {
            REQUESTS.clear();
        }
        RunResourceTest.importHistory(dataSource, historical);
    }

    @Test
    void providerOpenaiUsaOManifestoHospedado() {
        assertEquals(LlmProvider.OPENAI, gateway.provider());
        assertEquals("gpt-6-luna", settings.llmModel());
        assertEquals("nomic-embed-text:v1.5", settings.embeddingModel());
        assertEquals(FrozenManifestVerifier.fingerprint(
                GenerationSettingsProducer.loadManifest(GenerationSettingsProducer.HOSTED_MANIFEST), 42L),
                settings.configFingerprint());
        assertNotEquals(FrozenManifestVerifier.fingerprint(GenerationSettingsProducer.loadManifest(), 42L),
                settings.configFingerprint());
    }

    @Test
    void preVerificacaoExigeSoOEmbeddingNoOllama() {
        assertEquals(List.of(), runs.problems());
    }

    @Test
    void rodadaGeraPelaOpenAiEGravaOsMetadados() {
        RunResourceTest.importCorpus(corpus, "SYN-60");

        RunResourceTest.post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));

        assertEquals(List.of("INFORMATIVO|gpt-6-luna|" + settings.configFingerprint()), TestDatabase.strings(dataSource,
                "SELECT state || '|' || llm_model || '|' || config_fingerprint FROM recommendation"));
        assertEquals(List.of("openai|gpt-6-luna-2026-09-30|fp_teste|900|40|0|true|true|none"),
                TestDatabase.strings(dataSource, """
                        SELECT concat_ws('|', generation_metadata->>'provider', generation_metadata->>'responseModel',
                               generation_metadata->>'systemFingerprint', generation_metadata->>'promptTokens',
                               generation_metadata->>'completionTokens', generation_metadata->>'reasoningTokens',
                               generation_metadata->>'strictSchema',
                               generation_metadata->>'seedSent', generation_metadata->>'reasoningEffort')
                        FROM recommendation
                        """));
        List<JsonObject> requests;
        synchronized (REQUESTS) {
            requests = List.copyOf(REQUESTS);
        }
        assertEquals(1, requests.size());
        assertEquals("gpt-6-luna", requests.getFirst().getString("model"));
        assertEquals(42L, requests.getFirst().getLong("seed"));
        assertEquals(new JsonArray().add(new JsonObject().put("role", "user")
                        .put("content", TestDatabase.strings(dataSource, "SELECT prompt_text FROM recommendation").getFirst())),
                requests.getFirst().getJsonArray("messages"));
        assertTrue(requests.getFirst().getJsonObject("response_format").getJsonObject("json_schema").getBoolean("strict"));
    }

    private static void completion(HttpExchange exchange) throws IOException {
        JsonObject body = new JsonObject(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        synchronized (REQUESTS) {
            REQUESTS.add(body);
        }
        respond(exchange, new JsonObject()
                .put("model", "gpt-6-luna-2026-09-30")
                .put("system_fingerprint", "fp_teste")
                .put("choices", new JsonArray().add(new JsonObject()
                        .put("message", new JsonObject().put("role", "assistant").put("content", GenerationFlowTest.INFORMATIVE))
                        .put("finish_reason", "stop")))
                .put("usage", new JsonObject().put("prompt_tokens", 900).put("completion_tokens", 40)
                        .put("completion_tokens_details", new JsonObject().put("reasoning_tokens", 0)))
                .encode());
    }

    private static void respond(HttpExchange exchange, String response) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
