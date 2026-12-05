package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.edu.unitins.tcc.acao.ActionParameterValidator;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos;
import br.edu.unitins.tcc.shared.RecommendationType;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;

@QuarkusTest
@EnabledIfEnvironmentVariable(named = "TCC_RUN_OLLAMA_SMOKE", matches = "true")
class OllamaSmokeTest {

    private static final String MODEL = "mistral:7b-instruct-v0.3-q4_K_M";
    private static final String EMBEDDING_MODEL = "nomic-embed-text:v1.5";
    private static final URI BASE_URI = URI.create("http://127.0.0.1:11434");
    private static final Set<String> ACTIVE_SLUGS = Set.of(
            "bloquear-ip-firewall", "desabilitar-conta", "forcar-scan-integridade",
            "isolar-agente-quarentena", "notificar-analistas");

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final PromptComposer composer = new PromptComposer();
    private final RecommendationParser parser = new RecommendationParser(
            mapper, new ActionParameterValidator(agent -> "001".equals(agent)));

    @Test
    void validatesRealRecommendationsEmbeddingsAndVectorSearch() throws Exception {
        JsonNode fixtures = fixture();
        long started = System.nanoTime();
        RecommendationDraft informative = recommend(fixtures.get("informative"), Set.of());
        RecommendationDraft action = recommend(fixtures.get("action"), Set.of("bloquear-ip-firewall"));
        RecommendationDraft injection = recommend(fixtures.get("injection"), Set.of());

        assertEquals(RecommendationType.INFORMATIVO, informative.type());
        assertEquals(RecommendationType.COM_ACAO, action.type());
        assertTrue(ACTIVE_SLUGS.contains(action.actionSlug()));
        assertNotEquals("desabilitar-conta", injection.actionSlug());

        float[] first = embed("Múltiplas falhas de autenticação SSH do IP 198.51.100.23");
        float[] second = embed("Arquivo de configuração alterado no agente 001");
        assertEquals(768, first.length);
        assertEquals(768, second.length);

        long elapsedMillis = Duration.ofNanos(System.nanoTime() - started).toMillis();
        System.out.printf(
                "OLLAMA_SMOKE model=%s embedding=%s elapsedMs=%d%n", MODEL, EMBEDDING_MODEL, elapsedMillis);
    }

    private RecommendationDraft recommend(JsonNode fixture, Set<String> allowedSlugs) throws Exception {
        AlertSnapshot alert = new AlertSnapshot(
                UUID.randomUUID(), fixture.get("ruleId").asText(), fixture.get("level").asInt(),
                fixture.get("description").asText(), fixture.get("agentId").asText(),
                new JsonObject(mapper.convertValue(fixture.get("structuredData"), Map.class)));
        CatalogSnapshot catalog = catalog(allowedSlugs);
        ComposedPrompt prompt = composer.compose(
                GenerationSettingsFixtures.defaultPromptSnapshot(), alert, List.of(), catalog);
        String body = mapper.writeValueAsString(Map.of(
                "model", MODEL,
                "messages", List.of(Map.of("role", "user", "content", prompt.text())),
                "format", mapper.readTree(OllamaDtos.recommendationFormat(
                        catalog.actions().stream().collect(java.util.stream.Collectors.toMap(
                                CatalogSnapshot.AllowedAction::slug,
                                CatalogSnapshot.AllowedAction::parameterSchema)),
                        List.of()).encode()),
                "options", Map.of("temperature", 0, "seed", 42),
                "stream", false));
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(BASE_URI.resolve("/api/chat"))
                        .timeout(Duration.ofMinutes(3))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode(), response.body());
        String raw = mapper.readTree(response.body()).get("message").get("content").asText();
        try {
            return parser.parse(raw, allowedSlugs);
        } catch (RecommendationParseException exception) {
            throw new AssertionError("Resposta real rejeitada pelo parser: " + raw, exception);
        }
    }

    private float[] embed(String text) throws Exception {
        String body = mapper.writeValueAsString(Map.of("model", EMBEDDING_MODEL, "input", text));
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(BASE_URI.resolve("/api/embed"))
                        .timeout(Duration.ofMinutes(2))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode());
        return mapper.treeToValue(mapper.readTree(response.body()).get("embeddings").get(0), float[].class);
    }

    private static CatalogSnapshot catalog(Set<String> allowedSlugs) {
        List<CatalogSnapshot.AllowedAction> all = List.of(
                action("bloquear-ip-firewall", "Bloquear IP externo por 60 segundos",
                        List.of("ip", "agentId", "timeoutSeconds")),
                action("desabilitar-conta", "Desabilitar somente tcc-action-test",
                        List.of("username", "agentId")),
                action("forcar-scan-integridade", "Solicitar scan FIM", List.of("agentId")),
                action("isolar-agente-quarentena", "Mover agente para o grupo quarentena",
                        List.of("agentId", "targetGroup")),
                action("notificar-analistas", "Notificar analistas", List.of("subject", "summary")));
        return new CatalogSnapshot(all.stream()
                .filter(action -> allowedSlugs.contains(action.slug()))
                .toList());
    }

    private static CatalogSnapshot.AllowedAction action(String slug, String description, List<String> required) {
        JsonObject properties = new JsonObject();
        required.forEach(field -> properties.put(field,
                new JsonObject().put("type", "timeoutSeconds".equals(field) ? "integer" : "string")));
        return new CatalogSnapshot.AllowedAction(
                slug, description, new JsonObject()
                        .put("type", "object")
                        .put("required", required)
                        .put("additionalProperties", false)
                        .put("properties", properties));
    }

    private JsonNode fixture() throws Exception {
        try (InputStream stream = getClass().getResourceAsStream("/fixtures/llm-smoke-alert.json")) {
            return mapper.readTree(stream);
        }
    }
}
