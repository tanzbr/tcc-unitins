package br.edu.unitins.tcc.decisao;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertOrigin;
import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.RecommendationType;
import br.edu.unitins.tcc.support.Api;
import br.edu.unitins.tcc.support.Fixtures;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

@QuarkusTest
class DecisionResourceTest {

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
    void aprovacaoGravaPreviaSimuladaNaoExecutada() {
        UUID id = liveBlockIp();

        decide(id, "APROVADA", null).then().statusCode(201)
                .body("resultado", equalTo("APROVADA"))
                .body("operador", equalTo("pesquisador"))
                .body("previaSimulada.executada", equalTo(false))
                .body("previaSimulada.endpoint", equalTo("/active-response?agents_list=001"))
                .body("previaSimulada.corpo.alert.data.srcip", equalTo("203.0.113.45"));

        assertEquals(List.of("APROVADA|pesquisador|false"), TestDatabase.strings(dataSource,
                "SELECT outcome || '|' || operator || '|' || (simulated_call->>'executada') FROM decision"));
    }

    @Test
    void rejeicaoSemJustificativaE422EComJustificativaE201() {
        UUID id = liveBlockIp();

        decide(id, "REJEITADA", "  ").then().statusCode(422);
        decide(id, "REJEITADA", "IP pertence a parceiro conhecido.").then().statusCode(201)
                .body("previaSimulada", nullValue())
                .body("justificativa", equalTo("IP pertence a parceiro conhecido."));
    }

    @Test
    void segundaDecisaoE409() {
        UUID id = liveBlockIp();
        decide(id, "APROVADA", null).then().statusCode(201);

        decide(id, "REJEITADA", "mudei de ideia").then().statusCode(409);
    }

    @Test
    void decisaoSobreRodadaDaCampanhaRecomendacaoComErroOuInformativaE422() {
        AlertEntity corpus = Fixtures.alert(alerts, AlertOrigin.CORPUS, "SYN-DEC", new JsonObject());
        UUID campaign = Fixtures.recommendation(recommendations, corpus.getId(), "principal-42",
                RecommendationType.COM_ACAO, "bloquear-ip-firewall", blockIp("203.0.113.45"));
        AlertEntity live = Fixtures.alert(alerts, AlertOrigin.WAZUH, null, new JsonObject());
        UUID failed = Fixtures.failedRecommendation(recommendations, live.getId(), "ao-vivo");
        AlertEntity other = Fixtures.alert(alerts, AlertOrigin.WAZUH, null, new JsonObject());
        UUID informative = Fixtures.recommendation(recommendations, other.getId(), "ao-vivo",
                RecommendationType.INFORMATIVO, null, null);

        decide(campaign, "APROVADA", null).then().statusCode(422);
        decide(failed, "APROVADA", null).then().statusCode(422);
        decide(informative, "APROVADA", null).then().statusCode(422);
        decide(UUID.randomUUID(), "APROVADA", null).then().statusCode(404);
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM decision"));
    }

    @Test
    void parametrosForaDoCatalogoSao422() {
        AlertEntity live = Fixtures.alert(alerts, AlertOrigin.WAZUH, null, new JsonObject());
        UUID id = Fixtures.recommendation(recommendations, live.getId(), "ao-vivo",
                RecommendationType.COM_ACAO, "bloquear-ip-firewall", blockIp("192.168.56.1"));

        decide(id, "APROVADA", null).then().statusCode(422);
    }

    @Test
    void mutacaoSemCabecalhoOuComOrigemDiferenteE403() {
        UUID id = liveBlockIp();
        String body = "{\"resultado\":\"APROVADA\"}";

        RestAssured.given().contentType(ContentType.JSON).header("Origin", Api.ORIGIN).body(body)
                .post("/api/recomendacoes/" + id + "/decisao").then().statusCode(403);
        RestAssured.given().contentType(ContentType.JSON).header("X-TCC-Client", "web")
                .header("Origin", "https://evil.example").body(body)
                .post("/api/recomendacoes/" + id + "/decisao").then().statusCode(403);
        RestAssured.given().contentType(ContentType.JSON).header("X-TCC-Client", "web").body(body)
                .post("/api/recomendacoes/" + id + "/decisao").then().statusCode(403);
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM decision"));
    }

    @Test
    void naoExisteClienteDoWazuhServer() {
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("br.edu.unitins.tcc.integrations.wazuh.WazuhServerRestClient"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("br.edu.unitins.tcc.integrations.wazuh.WazuhActionGateway"));
    }

    private UUID liveBlockIp() {
        AlertEntity live = Fixtures.alert(alerts, AlertOrigin.WAZUH, null, new JsonObject());
        return Fixtures.recommendation(recommendations, live.getId(), "ao-vivo",
                RecommendationType.COM_ACAO, "bloquear-ip-firewall", blockIp("203.0.113.45"));
    }

    private static JsonObject blockIp(String ip) {
        return new JsonObject().put("ip", ip).put("agentId", "001").put("timeoutSeconds", 60);
    }

    private static io.restassured.response.Response decide(UUID id, String outcome, String justification) {
        JsonObject body = new JsonObject().put("resultado", outcome).put("justificativa", justification);
        return Api.mutation().body(body.encode()).post("/api/recomendacoes/" + id + "/decisao");
    }
}
