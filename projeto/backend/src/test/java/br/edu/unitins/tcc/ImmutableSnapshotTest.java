package br.edu.unitins.tcc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.acao.ActionRiskLevel;
import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.acao.CatalogActionStrategy;
import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertOrigin;
import br.edu.unitins.tcc.decisao.DecisionEntity;
import br.edu.unitins.tcc.recomendacao.RecommendationDraft;
import br.edu.unitins.tcc.recomendacao.RecommendationEntity;
import br.edu.unitins.tcc.recomendacao.RecommendationEvidence;
import br.edu.unitins.tcc.shared.DecisionOutcome;
import br.edu.unitins.tcc.shared.RecommendationType;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

class ImmutableSnapshotTest {

    @Test
    void decisionSimulatedCallIsDeeplyIsolated() {
        JsonObject simulatedCall = nestedSnapshot();
        DecisionEntity decision = new DecisionEntity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                DecisionOutcome.APROVADA,
                null,
                simulatedCall,
                "pesquisador",
                instant());

        assertDeeplyIsolated(simulatedCall, decision::getSimulatedCall);
    }

    @Test
    void alertPayloadIsDeeplyIsolated() {
        JsonObject input = nestedSnapshot();
        AlertEntity alert = new AlertEntity(
                UUID.randomUUID(),
                "wazuh-42",
                AlertOrigin.WAZUH,
                null,
                "a".repeat(64),
                instant(),
                instant(),
                "100001",
                "001",
                10,
                "Tentativa de acesso indevido",
                input,
                input.encode());

        assertDeeplyIsolated(input, alert::getPayload);
    }

    @Test
    void recommendationJsonFieldsAreDeeplyIsolated() {
        JsonObject parameters = nestedSnapshot();
        JsonObject options = nestedSnapshot();
        JsonObject context = nestedSnapshot();
        RecommendationEntity recommendation = RecommendationEntity.generating(
                UUID.randomUUID(), UUID.randomUUID(), "principal-42", 42L, "f".repeat(64), instant());
        recommendation.complete(new RecommendationDraft(
                RecommendationType.COM_ACAO, "HIGH", "Bloquear origem", "Origem recorrente",
                "bloquear-ip-firewall", parameters, List.of(), "{}", "fixture", "v1",
                new RecommendationEvidence("fixture", "v1", "prompt", "a".repeat(64),
                        options, context, "{}", null, "f".repeat(64))), instant());

        assertDeeplyIsolated(parameters, recommendation::getParameters);
        assertDeeplyIsolated(options, recommendation::getModelOptions);
        assertDeeplyIsolated(context, recommendation::getRetrievedContext);
    }

    @Test
    void catalogJsonFieldsAreDeeplyIsolated() {
        JsonObject executionConfig = nestedSnapshot();
        JsonObject parameterSchema = nestedSnapshot();
        CatalogActionEntity action = new CatalogActionEntity(
                UUID.randomUUID(),
                "firewall-block",
                "Bloquear IP",
                "Bloqueia a origem",
                CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE,
                executionConfig,
                parameterSchema,
                ActionRiskLevel.ALTO,
                true,
                instant(),
                instant());

        assertDeeplyIsolated(executionConfig, action::getExecutionConfig);
        assertDeeplyIsolated(parameterSchema, action::getParameterSchema);
    }

    private static JsonObject nestedSnapshot() {
        return new JsonObject().put("events", new JsonArray()
                .add(new JsonObject().put("state", "original")));
    }

    private static JsonObject nestedValue(JsonObject snapshot) {
        return snapshot.getJsonArray("events").getJsonObject(0);
    }

    private static void assertDeeplyIsolated(JsonObject input, Supplier<JsonObject> getter) {
        nestedValue(input).put("state", "alterado-na-entrada");
        assertEquals("original", nestedValue(getter.get()).getString("state"));

        JsonObject output = getter.get();
        nestedValue(output).put("state", "alterado-na-saida");
        assertEquals("original", nestedValue(getter.get()).getString("state"));
    }

    private static Instant instant() {
        return Instant.parse("2026-07-17T10:00:00Z");
    }
}
