package br.edu.unitins.tcc.historico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertOrigin;
import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.decisao.DecisionEntity;
import br.edu.unitins.tcc.decisao.DecisionRepository;
import br.edu.unitins.tcc.recomendacao.RecommendationDraft;
import br.edu.unitins.tcc.recomendacao.RecommendationEntity;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.DecisionOutcome;
import br.edu.unitins.tcc.shared.RecommendationType;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

@QuarkusTest
class HistoricalRetrievalTest {

    private static final String MODEL = "nomic-embed-text:v1.5";

    @Inject
    HistoricalImportService importer;

    @Inject
    HistoricalCaseRepository repository;

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    DecisionRepository decisions;

    @Inject
    DataSource dataSource;

    @Inject
    br.edu.unitins.tcc.historico.FakeEmbeddingPort embeddings;

    @BeforeEach
    void clean() {
        HistoricalTestData.clean(dataSource);
        embeddings.reset();
    }

    @Test
    void buscaRetornaTopKDaVersaoAtivaOrdenadoPorDistanciaEId() {
        importer.importFile(HistoricalTestData.threeCases("historico-v1"));
        List<JsonObject> cases = List.of(
                HistoricalTestData.historicalCase("40000000-0000-4000-8000-000000000005", "5712", 10,
                        "sshd: brute force", "Empate A.", "bloquear-ip-firewall", "APROVADA"),
                HistoricalTestData.historicalCase("40000000-0000-4000-8000-000000000004", "5712", 10,
                        "sshd: brute force", "Empate B.", null, null),
                HistoricalTestData.historicalCase("40000000-0000-4000-8000-000000000003", "550", 7,
                        "Integrity checksum changed", "FIM alterado.", "forcar-scan-integridade", "APROVADA"),
                HistoricalTestData.historicalCase("40000000-0000-4000-8000-000000000002", "60204", 12,
                        "Windows logon failures", "Logon falho.", "desabilitar-conta", "REJEITADA"),
                HistoricalTestData.historicalCase("40000000-0000-4000-8000-000000000001", "100500", 14,
                        "ransomware", "Ransomware.", "isolar-agente-quarentena", "APROVADA"));
        importer.importFile(HistoricalTestData.file("historico-v2", cases));
        float[] query = FakeEmbeddingPort.vector("search_query: consulta qualquer");

        List<HistoricalCase> result = repository.nearest(query, 4, MODEL, HistoricalImportService.INPUT_VERSION);

        List<String> expected = expectedOrder(cases, query).subList(0, 4);
        assertEquals(expected, result.stream().map(item -> item.alertId().toString()).toList());
        assertTrue(result.stream().allMatch(item -> item.alertId().toString().startsWith("40000000")));
        for (int index = 1; index < result.size(); index++) {
            assertTrue(result.get(index - 1).score() >= result.get(index).score());
        }
    }

    @Test
    void empateDeDistanciaEDesfeitoPeloId() {
        List<JsonObject> cases = List.of(
                HistoricalTestData.historicalCase("50000000-0000-4000-8000-000000000002", "5712", 10,
                        "sshd: brute force", "Empate B.", null, null),
                HistoricalTestData.historicalCase("50000000-0000-4000-8000-000000000001", "5712", 10,
                        "sshd: brute force", "Empate A.", "bloquear-ip-firewall", "APROVADA"));
        importer.importFile(HistoricalTestData.file("historico-empate", cases));
        String canonical = AlertCanonicalText.from(
                "5712", 10, "sshd: brute force", "001",
                new JsonObject().put("data", new JsonObject().put("srcip", "203.0.113.9"))).text();

        List<HistoricalCase> result = repository.nearest(
                FakeEmbeddingPort.vector("search_document: " + canonical), 10, MODEL,
                HistoricalImportService.INPUT_VERSION);

        assertEquals(List.of("50000000-0000-4000-8000-000000000001", "50000000-0000-4000-8000-000000000002"),
                result.stream().map(item -> item.alertId().toString()).toList());
        assertEquals("APROVADA", result.getFirst().previousDecision());
        assertEquals("bloquear-ip-firewall", result.getFirst().previousAction());
        assertEquals("Empate A.", result.getFirst().factualSummary());
        assertEquals(Instant.parse("2026-08-01T12:00:00Z"), result.getFirst().occurredAt());
    }

    @Test
    void alertasProcessadosNuncaEntramNoHistorico() {
        importer.importFile(HistoricalTestData.threeCases("historico-v1"));
        long before = HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_case");
        JsonObject payload = new JsonObject().put("data", new JsonObject().put("srcip", "203.0.113.9"));
        QuarkusTransaction.requiringNew().run(() -> {
            AlertEntity corpus = alert(AlertOrigin.CORPUS, "SYN-HIST-" + UUID.randomUUID(), payload);
            AlertEntity wazuh = alert(AlertOrigin.WAZUH, null, payload);
            alerts.persist(corpus);
            alerts.persist(wazuh);
            RecommendationEntity informative = RecommendationEntity.generating(
                    UUID.randomUUID(), corpus.getId(), "principal-42", 42L, "f".repeat(64), Instant.now());
            informative.complete(draft(RecommendationType.INFORMATIVO, null, null), Instant.now());
            RecommendationEntity approved = RecommendationEntity.generating(
                    UUID.randomUUID(), wazuh.getId(), "ao-vivo", 42L, "f".repeat(64), Instant.now());
            approved.complete(draft(RecommendationType.COM_ACAO, "bloquear-ip-firewall",
                    new JsonObject().put("ip", "203.0.113.9").put("agentId", "001").put("timeoutSeconds", 60)),
                    Instant.now());
            recommendations.persist(informative);
            recommendations.persist(approved);
            recommendations.flush();
            decisions.persist(new DecisionEntity(UUID.randomUUID(), approved.getId(), DecisionOutcome.APROVADA,
                    null, new JsonObject().put("executada", false), "pesquisador", Instant.now()));
        });
        String canonical = AlertCanonicalText.from("5712", 10, "sshd: brute force", "001", payload).text();

        List<HistoricalCase> result = repository.nearest(
                FakeEmbeddingPort.vector("search_document: " + canonical), 10, MODEL,
                HistoricalImportService.INPUT_VERSION);

        assertEquals(Set.of(
                "30000000-0000-4000-8000-000000000001",
                "30000000-0000-4000-8000-000000000002",
                "30000000-0000-4000-8000-000000000003"),
                Set.copyOf(result.stream().map(item -> item.alertId().toString()).toList()));
        assertEquals(before, HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_case"));
    }

    private static AlertEntity alert(AlertOrigin origin, String scenarioId, JsonObject payload) {
        UUID id = UUID.randomUUID();
        return new AlertEntity(id, "hist-" + id, origin, scenarioId, "a".repeat(64),
                Instant.now(), Instant.now(), "5712", "001", 10, "sshd: brute force", payload, payload.encode());
    }

    private static RecommendationDraft draft(RecommendationType type, String slug, JsonObject parameters) {
        return new RecommendationDraft(type, "HIGH", "Resumo", "Justificativa", slug, parameters,
                List.of(), "{}", "mistral", "recommendation-v5", null);
    }

    private static List<String> expectedOrder(List<JsonObject> cases, float[] query) {
        record Scored(String id, double distance) {
        }
        List<Scored> scored = new ArrayList<>();
        for (JsonObject item : cases) {
            String canonical = AlertCanonicalText.from(item.getString("ruleId"), item.getInteger("level"),
                    item.getString("description"), item.getString("agentId"), item.getJsonObject("payload")).text();
            scored.add(new Scored(item.getString("id"),
                    cosineDistance(FakeEmbeddingPort.vector("search_document: " + canonical), query)));
        }
        scored.sort(Comparator.comparingDouble(Scored::distance).thenComparing(Scored::id));
        return scored.stream().map(Scored::id).toList();
    }

    private static double cosineDistance(float[] left, float[] right) {
        double dot = 0;
        double normLeft = 0;
        double normRight = 0;
        for (int index = 0; index < left.length; index++) {
            dot += (double) left[index] * right[index];
            normLeft += (double) left[index] * left[index];
            normRight += (double) right[index] * right[index];
        }
        return 1 - dot / (Math.sqrt(normLeft) * Math.sqrt(normRight));
    }
}
