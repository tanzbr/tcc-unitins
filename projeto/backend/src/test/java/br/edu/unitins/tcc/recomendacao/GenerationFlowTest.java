package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.alerta.CorpusImportService;
import br.edu.unitins.tcc.historico.HistoricalImportService;
import br.edu.unitins.tcc.shared.RecommendationState;
import br.edu.unitins.tcc.support.OllamaStub;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

@QuarkusTest
public class GenerationFlowTest {

    public static final String INFORMATIVE = "{\"type\":\"INFORMATIVE\",\"classification\":\"MEDIUM\","
            + "\"summary\":\"Tentativa isolada.\",\"rationale\":\"Sem histórico aprovado.\","
            + "\"actionSlug\":\"\",\"parameters\":{},\"historicalCaseIds\":[]}";

    @Inject
    GenerateRecommendationUseCase useCase;

    @Inject
    CorpusImportService corpus;

    @Inject
    HistoricalImportService historical;

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    GenerationSettings settings;

    @Inject
    DataSource dataSource;

    @Inject
    br.edu.unitins.tcc.historico.FakeEmbeddingPort embeddings;

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        embeddings.reset();
        TestDatabase.execute(dataSource, "DELETE FROM historical_case");
        TestDatabase.execute(dataSource, "DELETE FROM historical_import");
        historical.importFile(("{\"version\":\"hist-fluxo\",\"cases\":[{\"id\":\"70000000-0000-4000-8000-000000000001\","
                + "\"ruleId\":\"5710\",\"level\":5,\"description\":\"sshd: invalid user\",\"agentId\":\"001\","
                + "\"payload\":{},\"factualSummary\":\"Caso informativo.\",\"previousAction\":null,"
                + "\"previousDecision\":null,\"occurredAt\":\"2026-08-01T12:00:00Z\"}]}").getBytes(StandardCharsets.UTF_8));
        OllamaStub.reset(INFORMATIVE);
    }

    @Test
    void geracaoComSucessoGravaEvidenciaCompleta() {
        UUID alertId = corpusAlert("SYN-10", "5710", 5);

        UUID recommendationId = useCase.generate(alertId, "principal-42");

        RecommendationEntity recommendation = load(recommendationId);
        assertEquals(RecommendationState.INFORMATIVO, recommendation.getState());
        assertEquals("principal-42", recommendation.getRunLabel());
        assertEquals(42L, recommendation.getSeed());
        assertEquals("mistral:7b-instruct-v0.3-q4_K_M", recommendation.getLlmModel());
        assertEquals("recommendation-v5", recommendation.getPromptVersion());
        assertTrue(recommendation.getPromptText().contains("sshd: invalid user"));
        assertEquals(FrozenManifestVerifier.sha256(
                recommendation.getPromptText().getBytes(StandardCharsets.UTF_8)), recommendation.getPromptSha256());
        assertEquals(0.0, recommendation.getModelOptions().getDouble("temperature"));
        assertEquals(42L, recommendation.getModelOptions().getLong("seed"));
        assertEquals(10, recommendation.getModelOptions().getInteger("topK"));
        assertEquals("70000000-0000-4000-8000-000000000001", recommendation.getRetrievedContext()
                .getJsonArray("cases").getJsonObject(0).getString("alertId"));
        assertEquals(INFORMATIVE, recommendation.getRawResponse());
        assertEquals(settings.configFingerprint(), recommendation.getConfigFingerprint());
        assertNotNull(recommendation.getFinishedAt());
        assertNull(recommendation.getErrorCode());
        assertEquals("hist-fluxo", recommendation.getHistoricalVersion());
        assertEquals(TestDatabase.strings(dataSource, "SELECT file_sha256 FROM historical_import WHERE active").getFirst(),
                recommendation.getHistoricalSha256());
        assertEquals("ollama", recommendation.getGenerationMetadata().getString("provider"));
        assertEquals(true, recommendation.getGenerationMetadata().getBoolean("strictSchema"));
        JsonObject chat = new JsonObject(OllamaStub.requests().getFirst());
        assertEquals(42, chat.getJsonObject("options").getInteger("seed"));
        assertEquals(recommendation.getPromptText(),
                chat.getJsonArray("messages").getJsonObject(0).getString("content"));
    }

    @Test
    void ollamaIndisponivelGravaErroGeracaoComLlmUnavailable() {
        UUID alertId = corpusAlert("SYN-11", "5710", 5);
        OllamaStub.fail(503);

        RecommendationEntity recommendation = load(useCase.generate(alertId, "principal-42"));

        assertEquals(RecommendationState.ERRO_GERACAO, recommendation.getState());
        assertEquals("LLM_UNAVAILABLE", recommendation.getErrorCode());
        assertNotNull(recommendation.getPromptText());
        assertNull(recommendation.getRawResponse());
        assertEquals(42L, recommendation.getModelOptions().getLong("seed"));
        assertEquals(settings.configFingerprint(), recommendation.getConfigFingerprint());
        assertEquals(new JsonObject().put("provider", "ollama"), recommendation.getGenerationMetadata());
    }

    @Test
    void respostaInvalidaGravaCodigoDoParserEPreservaRespostaBruta() {
        UUID alertId = corpusAlert("SYN-12", "5710", 5);
        OllamaStub.reset("Recomendo bloquear o IP imediatamente.");

        RecommendationEntity recommendation = load(useCase.generate(alertId, "principal-42"));

        assertEquals(RecommendationState.ERRO_GERACAO, recommendation.getState());
        assertEquals("MALFORMED_JSON", recommendation.getErrorCode());
        assertEquals("Recomendo bloquear o IP imediatamente.", recommendation.getRawResponse());
    }

    @Test
    void segundaGeracaoNaMesmaRodadaReaproveitaARecomendacaoSemChamarOModelo() {
        UUID alertId = corpusAlert("SYN-13", "5710", 5);
        UUID first = useCase.generate(alertId, "principal-42");

        UUID second = useCase.generate(alertId, "principal-42");

        assertEquals(first, second);
        assertEquals(1, OllamaStub.requests().size());
        assertEquals(List.of("1"), TestDatabase.strings(dataSource,
                "SELECT count(*) FROM recommendation WHERE alert_id = '" + alertId + "'"));
    }

    private UUID corpusAlert(String scenarioId, String ruleId, int level) {
        String source = "{\"timestamp\":\"2026-09-20T10:00:00.000+0000\",\"id\":\"" + scenarioId + "-ext\","
                + "\"rule\":{\"level\":" + level + ",\"description\":\"sshd: invalid user\",\"id\":\"" + ruleId + "\"},"
                + "\"agent\":{\"id\":\"001\"},\"data\":{\"srcip\":\"198.51.100.77\"}}";
        corpus.importBatch(("{\"alerts\":[{\"scenarioId\":\"" + scenarioId + "\",\"source\":" + source + "}]}")
                .getBytes(StandardCharsets.UTF_8));
        return QuarkusTransaction.requiringNew().call(
                () -> alerts.findByExternalId(scenarioId + "-ext").orElseThrow().getId());
    }

    private RecommendationEntity load(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> recommendations.findById(id));
    }
}
