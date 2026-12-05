package br.edu.unitins.tcc.support;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertOrigin;
import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.recomendacao.RecommendationDraft;
import br.edu.unitins.tcc.recomendacao.RecommendationEntity;
import br.edu.unitins.tcc.recomendacao.RecommendationEvidence;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.RecommendationType;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.JsonObject;

/** Alertas e recomendações persistidos diretamente, sem passar pelo gerador. */
public final class Fixtures {

    private Fixtures() {
    }

    public static AlertEntity alert(AlertRepository alerts, AlertOrigin origin, String scenarioId, JsonObject payload) {
        UUID id = UUID.randomUUID();
        AlertEntity alert = new AlertEntity(id, "fixture-" + id, origin, scenarioId, "a".repeat(64),
                Instant.parse("2026-09-22T10:00:00Z"), Instant.parse("2026-09-22T10:00:05Z"),
                "5712", "001", 10, "sshd: brute force", payload, payload.encode());
        QuarkusTransaction.requiringNew().run(() -> alerts.persist(alert));
        return alert;
    }

    public static UUID recommendation(
            RecommendationRepository recommendations, UUID alertId, String runLabel,
            RecommendationType type, String slug, JsonObject parameters) {
        RecommendationEntity entity = RecommendationEntity.generating(
                UUID.randomUUID(), alertId, runLabel, 42L, "f".repeat(64), Instant.parse("2026-09-22T10:00:06Z"));
        entity.complete(new RecommendationDraft(type, "HIGH", "Resumo factual", "Justificativa do modelo",
                slug, parameters, List.of(), "{\"bruto\":true}", "mistral:7b-instruct-v0.3-q4_K_M",
                "recommendation-v5",
                new RecommendationEvidence("mistral:7b-instruct-v0.3-q4_K_M", "recommendation-v5", "PROMPT",
                        "b".repeat(64), new JsonObject().put("temperature", 0.0).put("seed", 42).put("topK", 10),
                        new JsonObject().put("cases", new io.vertx.core.json.JsonArray()), "{\"bruto\":true}", null,
                        "f".repeat(64), new JsonObject().put("provider", "ollama")
                                .put("responseModel", "mistral:7b-instruct-v0.3-q4_K_M").put("promptTokens", 700)
                                .put("completionTokens", 80).put("strictSchema", true))),
                Instant.parse("2026-09-22T10:00:09Z"));
        QuarkusTransaction.requiringNew().run(() -> recommendations.persist(entity));
        return entity.getId();
    }

    public static UUID failedRecommendation(RecommendationRepository recommendations, UUID alertId, String runLabel) {
        RecommendationEntity entity = RecommendationEntity.generating(
                UUID.randomUUID(), alertId, runLabel, 42L, "f".repeat(64), Instant.now());
        entity.fail(null, "LLM_UNAVAILABLE", Instant.now());
        QuarkusTransaction.requiringNew().run(() -> recommendations.persist(entity));
        return entity.getId();
    }
}
