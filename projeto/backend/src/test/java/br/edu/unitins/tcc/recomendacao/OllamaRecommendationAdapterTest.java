package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import br.edu.unitins.tcc.acao.ActionParameterValidator;
import br.edu.unitins.tcc.acao.ActionRiskLevel;
import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.acao.CatalogActionRepository;
import br.edu.unitins.tcc.acao.CatalogActionStrategy;
import br.edu.unitins.tcc.alerta.IncomingAlert;
import br.edu.unitins.tcc.integrations.ollama.OllamaClient;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatResult;
import br.edu.unitins.tcc.shared.RecommendationType;
import br.edu.unitins.tcc.historico.HistoricalCase;
import br.edu.unitins.tcc.historico.VectorContextService;
import io.vertx.core.json.JsonObject;

class OllamaRecommendationAdapterTest {

    @Test
    void composesContextCallsOllamaParsesAndAttachesCompleteEvidence() {
        UUID alertId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID historicalId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        HistoricalCase historical = new HistoricalCase(
                historicalId, 0.91, "Falhas SSH anteriores",
                "bloquear-ip-firewall", "APROVADA",
                Instant.parse("2026-08-01T10:00:00Z"));
        FakeVectorContext context = new FakeVectorContext(List.of(historical));
        FakeOllamaClient ollama = new FakeOllamaClient("""
                {"type":"WITH_ACTION","classification":"HIGH","summary":"Falhas SSH.",
                 "rationale":"Origem externa repetida.","actionSlug":"bloquear-ip-firewall",
                 "parameters":{"ip":"198.51.100.23","agentId":"001","timeoutSeconds":60},
                 "historicalCaseIds":["bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"]}
                """);
        RecommendationParser parser = new RecommendationParser(
                new ObjectMapper(), new ActionParameterValidator(agent -> true));
        OllamaRecommendationAdapter adapter = new OllamaRecommendationAdapter(
                context, new PromptComposer(), ollama, parser,
                new FakeCatalogRepository(action("bloquear-ip-firewall"), action("notificar-analistas")));

        RecommendationDraft draft = adapter.recommend(new RecommendationInput(
                alertId,
                new IncomingAlert(
                        "wazuh-1", Instant.parse("2026-08-08T11:00:00Z"), 12, "5763",
                        "Falhas SSH", "001",
                        new JsonObject().put("data", new JsonObject().put("srcip", "198.51.100.23"))),
                List.of(), GenerationSettingsFixtures.defaultPromptSnapshot()));

        assertEquals(RecommendationType.COM_ACAO, draft.type());
        assertEquals("HIGH", draft.classification());
        assertEquals(List.of(historicalId), draft.historicalCaseIds());
        assertEquals("mistral:7b-instruct-v0.3-q4_K_M", draft.evidence().modelName());
        assertEquals("recommendation-v5", draft.evidence().promptVersion());
        assertEquals(64, draft.evidence().promptHash().length());
        assertEquals(42, draft.evidence().modelParameters().getInteger("seed"));
        assertEquals(0.91, draft.evidence().retrievedContext().getJsonArray("cases")
                .getJsonObject(0).getDouble("score"));
        assertTrue(ollama.request.messages().getFirst().content().contains("<UNTRUSTED_ALERT>"));
        assertEquals("HIGH", ollama.request.requiredClassification());
        assertEquals(java.util.Set.of("bloquear-ip-firewall"), ollama.request.allowedActionSlugs());
    }

    @Test
    void constrainsLowAlertWithoutApprovedHistoryToInformativeSchema() {
        FakeOllamaClient ollama = new FakeOllamaClient("""
                {"type":"INFORMATIVE","classification":"LOW","summary":"Evento isolado.",
                 "rationale":"Sem histórico aprovado.","actionSlug":"","parameters":{},
                 "historicalCaseIds":[]}
                """);
        OllamaRecommendationAdapter adapter = new OllamaRecommendationAdapter(
                new FakeVectorContext(List.of()), new PromptComposer(), ollama,
                new RecommendationParser(new ObjectMapper(), new ActionParameterValidator(agent -> true)),
                new FakeCatalogRepository(action("bloquear-ip-firewall"), action("notificar-analistas")));

        adapter.recommend(new RecommendationInput(
                UUID.randomUUID(),
                new IncomingAlert("wazuh-low", Instant.parse("2026-08-08T11:00:00Z"), 3, "5401",
                        "Falha sudo única", "001", new JsonObject()),
                List.of(), GenerationSettingsFixtures.defaultPromptSnapshot()));

        assertEquals("LOW", ollama.request.requiredClassification());
        assertTrue(ollama.request.allowedActionSlugs().isEmpty());
        assertTrue(ollama.request.allowedHistoricalCaseIds().isEmpty());
    }

    @Test
    void rejectsModelResponseOutsideDeterministicSchema() {
        FakeOllamaClient ollama = new FakeOllamaClient("""
                {"type":"WITH_ACTION","classification":"CRITICAL","summary":"Ação indevida.",
                 "rationale":"Sem histórico aprovado.","actionSlug":"bloquear-ip-firewall",
                 "parameters":{"ip":"198.51.100.1","agentId":"001","timeoutSeconds":60},
                 "historicalCaseIds":[]}
                """);
        OllamaRecommendationAdapter adapter = new OllamaRecommendationAdapter(
                new FakeVectorContext(List.of()), new PromptComposer(), ollama,
                new RecommendationParser(new ObjectMapper(), new ActionParameterValidator(agent -> true)),
                new FakeCatalogRepository(action("bloquear-ip-firewall")));

        assertThrows(RecommendationGenerationException.class, () -> adapter.recommend(new RecommendationInput(
                UUID.randomUUID(),
                new IncomingAlert("wazuh-invalid", Instant.parse("2026-08-08T11:00:00Z"), 3, "5401",
                        "Falha sudo única", "001", new JsonObject()),
                List.of(), GenerationSettingsFixtures.defaultPromptSnapshot())));
    }

    private static CatalogActionEntity action(String slug) {
        Instant now = Instant.parse("2026-08-08T10:00:00Z");
        return new CatalogActionEntity(
                UUID.randomUUID(), slug, slug, "Ação de teste",
                CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE, new JsonObject(),
                new JsonObject().put("type", "object"),
                ActionRiskLevel.ALTO, true, now, now);
    }

    private static final class FakeVectorContext extends VectorContextService {
        private final List<HistoricalCase> cases;
        private FakeVectorContext(List<HistoricalCase> cases) { super(null, null); this.cases = cases; }
        @Override public List<HistoricalCase> retrieve(
                AlertSnapshot current, GenerationSettings configuration) { return cases; }
    }

    private static final class FakeOllamaClient extends OllamaClient {
        private final String raw;
        private ChatRequest request;
        private FakeOllamaClient(String raw) {
            super(null, null);
            this.raw = raw;
        }
        @Override public ChatResult chat(
                ChatRequest request, GenerationSettings configuration, UUID alertId) {
            this.request = request;
            return new ChatResult(raw);
        }
    }

    private static final class FakeCatalogRepository extends CatalogActionRepository {
        private final List<CatalogActionEntity> actions;
        private FakeCatalogRepository(CatalogActionEntity... actions) { this.actions = List.of(actions); }
        @Override public List<CatalogActionEntity> listActive() { return actions; }
    }
}
