package br.edu.unitins.tcc.alerta;

import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.RecommendationType;
import br.edu.unitins.tcc.support.Fixtures;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

@QuarkusTest
class AlertQueryResourceTest {

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void clean() {
        TestDatabase.cleanOperational(dataSource);
    }

    @Test
    void listaPaginadaFiltraPorOrigemEExpoeSoCamposPermitidos() {
        Fixtures.alert(alerts, AlertOrigin.WAZUH, null, new JsonObject());
        Fixtures.alert(alerts, AlertOrigin.CORPUS, "SYN-Q1", new JsonObject());
        Fixtures.alert(alerts, AlertOrigin.CORPUS, "SYN-Q2", new JsonObject());

        JsonPath page = RestAssured.get("/api/alertas?origem=CORPUS&page=0&size=1").then().statusCode(200)
                .body("total", equalTo(2)).body("page", equalTo(0)).body("size", equalTo(1))
                .extract().jsonPath();

        assertEquals(1, page.getList("items").size());
        Map<String, Object> item = page.getMap("items[0]");
        assertEquals(Set.of("id", "externalId", "origin", "scenarioId", "ruleId", "level", "description",
                "agentId", "occurredAt", "receivedAt", "runs"), item.keySet());
        assertEquals("CORPUS", item.get("origin"));
        RestAssured.get("/api/alertas?estado=ERRO_GERACAO").then().statusCode(200).body("total", equalTo(0));
        RestAssured.get("/api/alertas?estado=PROCESSADO").then().statusCode(400);
        RestAssured.get("/api/alertas?origem=INVALIDA").then().statusCode(400);
    }

    @Test
    void listaMostraOEstadoDeCadaRodadaEFiltraPorEstadoDaRecomendacao() {
        AlertEntity failed = Fixtures.alert(alerts, AlertOrigin.CORPUS, "SYN-Q3", new JsonObject());
        AlertEntity valid = Fixtures.alert(alerts, AlertOrigin.CORPUS, "SYN-Q4", new JsonObject());
        Fixtures.recommendation(recommendations, failed.getId(), "principal-42", RecommendationType.INFORMATIVO,
                null, null);
        Fixtures.failedRecommendation(recommendations, failed.getId(), "suplementar-43");
        Fixtures.recommendation(recommendations, valid.getId(), "principal-42", RecommendationType.INFORMATIVO,
                null, null);

        JsonPath page = RestAssured.get("/api/alertas?estado=ERRO_GERACAO").then().statusCode(200)
                .body("total", equalTo(1)).extract().jsonPath();

        assertEquals(failed.getId().toString(), page.getString("items[0].id"));
        assertEquals(List.of(Map.of("runLabel", "principal-42", "state", "INFORMATIVO"),
                Map.of("runLabel", "suplementar-43", "state", "ERRO_GERACAO")), page.getList("items[0].runs"));
    }

    @Test
    void detalheDevolveConteudoExternoComoTextoLiteralERecomendacoesPorRodada() {
        String hostile = "<script>alert('x')</script>";
        AlertEntity alert = Fixtures.alert(alerts, AlertOrigin.WAZUH, null,
                new JsonObject().put("full_log", hostile));
        UUID recommendation = Fixtures.recommendation(recommendations, alert.getId(), "ao-vivo",
                RecommendationType.COM_ACAO, "bloquear-ip-firewall",
                new JsonObject().put("ip", "203.0.113.45").put("agentId", "001").put("timeoutSeconds", 60));

        JsonPath detail = RestAssured.get("/api/alertas/" + alert.getId()).then().statusCode(200)
                .extract().jsonPath();

        assertEquals(hostile, detail.getString("payload.full_log"));
        assertEquals(Set.of("id", "externalId", "origin", "scenarioId", "ruleId", "level", "description",
                "agentId", "occurredAt", "receivedAt", "payload", "recommendations"),
                detail.getMap("$").keySet());
        Map<String, Object> rec = detail.getMap("recommendations[0]");
        assertEquals(recommendation.toString(), rec.get("id"));
        assertEquals(Set.of("id", "runLabel", "seed", "state", "type", "classification", "summary", "rationale",
                "actionSlug", "parameters", "historicalCaseIds", "retrievedContext", "rawResponse", "llmModel",
                "promptVersion", "promptSha256", "modelOptions", "errorCode", "configFingerprint", "createdAt",
                "finishedAt", "decision"), rec.keySet());
        RestAssured.get("/api/alertas/" + UUID.randomUUID()).then().statusCode(404);
    }
}
