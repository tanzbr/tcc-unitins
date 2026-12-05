package br.edu.unitins.tcc.avaliacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.avaliacao.JudgmentService.Intent;
import br.edu.unitins.tcc.avaliacao.JudgmentService.JudgmentRequest;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.support.Api;
import br.edu.unitins.tcc.support.MutableClock;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;

@QuarkusTest
class JudgmentServiceTest {

    private static final String CAMPAIGN = "piloto-julgamento";

    @Inject
    JudgmentService judgments;

    @Inject
    CampaignService campaigns;

    @Inject
    ReferenceSheetImportService sheets;

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    MutableClock clock;

    @Inject
    DataSource dataSource;

    private String scenario;

    @BeforeEach
    void setUp() {
        clock.reset();
        EvaluationFixtures.clean(dataSource);
        List<String> ids = EvaluationFixtures.createScenarios(alerts, recommendations, sheets,
                List.of("MALICIOSO", "BENIGNO", "AMBIGUO"));
        campaigns.create(CampaignServiceTest.request(CAMPAIGN, true, 3L));
        scenario = ids.getFirst();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void salvarDuasVezesEmSequenciaIncrementaARevisao() {
        JudgmentService.SaveResult first = save(0, Intent.SAVE, partial(4));
        JudgmentService.SaveResult second = save(1, Intent.SAVE, partial(5));

        assertEquals(1, first.revision());
        assertEquals(2, second.revision());
        assertEquals("DRAFT", second.state());
        assertEquals(2, revisions());
    }

    @Test
    void revisaoEsperadaAntigaE409SemAlterarOSnapshot() {
        save(0, Intent.SAVE, partial(4));
        save(1, Intent.SAVE, partial(5));

        ClientErrorException error = assertThrows(ClientErrorException.class, () -> save(1, Intent.SAVE, partial(2)));

        assertEquals(409, error.getResponse().getStatus());
        assertEquals(Integer.valueOf(5), current().snapshot().contextualizacao());
        assertEquals(2, revisions());
    }

    @Test
    void mesmoOperationIdDevolveAMesmaRevisaoSemCriarOutra() {
        UUID operation = UUID.randomUUID();
        JudgmentService.SaveResult first = judgments.save(CAMPAIGN, scenario,
                new JudgmentRequest(operation, 0, partial(4), Intent.SAVE, 10));

        JudgmentService.SaveResult replay = judgments.save(CAMPAIGN, scenario,
                new JudgmentRequest(operation, 0, partial(4), Intent.SAVE, 10));

        assertEquals(first.revision(), replay.revision());
        assertEquals(1, revisions());
    }

    @Test
    void conclusaoInvalidaE422EOEstadoContinuaRascunho() {
        save(0, Intent.SAVE, partial(4));

        ClientErrorException error = assertThrows(ClientErrorException.class, () -> save(1, Intent.COMPLETE, partial(4)));

        assertEquals(422, error.getResponse().getStatus());
        assertEquals("DRAFT", current().state());
        assertEquals(1, current().revision());
    }

    @Test
    void editarConcluidoVoltaARascunhoEPreservaARevisaoAnterior() {
        save(0, Intent.COMPLETE, JudgmentValidatorTest.complete());
        assertEquals("COMPLETED", current().state());

        save(1, Intent.SAVE, partial(2));

        assertEquals("DRAFT", current().state());
        assertNull(current().completedAt());
        assertEquals(List.of("1|COMPLETED", "2|DRAFT"), TestDatabase.strings(dataSource,
                "SELECT revision || '|' || state FROM judgment_revision WHERE scenario_id = '" + scenario
                        + "' ORDER BY revision"));
    }

    @Test
    void cadaCasoTemUmUnicoJulgamento() {
        assertEquals(3, TestDatabase.count(dataSource, "SELECT count(*) FROM judgment WHERE campaign_id = '"
                + CAMPAIGN + "'"));
        JudgmentService.CaseView view = judgments.caseView(CAMPAIGN, scenario);
        assertEquals("NOT_STARTED", view.judgment().state());
        assertNull(view.judgment().snapshot());
    }

    @Test
    void endpointDeJulgamentoRespondeConflitoE422() {
        String body = "{\"operationId\":\"" + UUID.randomUUID()
                + "\",\"expectedRevision\":0,\"intent\":\"SAVE\",\"snapshot\":{\"contextualizacao\":4}}";
        String url = "/api/avaliacao/campanhas/" + CAMPAIGN + "/casos/" + scenario + "/julgamento";
        Api.mutation().body(body).put(url).then().statusCode(200);
        Api.mutation().body(body.replaceFirst("[0-9a-f-]{36}", UUID.randomUUID().toString())).put(url)
                .then().statusCode(409);
        Api.mutation().body("{\"operationId\":\"" + UUID.randomUUID()
                + "\",\"expectedRevision\":1,\"intent\":\"SAVE\",\"snapshot\":{\"contextualizacao\":9}}").put(url)
                .then().statusCode(400);
        RestAssured.get("/api/avaliacao/campanhas/" + CAMPAIGN + "/casos/" + scenario)
                .then().statusCode(200);
        assertFalse(TestDatabase.strings(dataSource, "SELECT state FROM judgment WHERE scenario_id = '" + scenario
                + "'").isEmpty());
        assertTrue(revisions() >= 1);
    }

    private JudgmentService.SaveResult save(int expectedRevision, Intent intent, JudgmentSnapshot snapshot) {
        return judgments.save(CAMPAIGN, scenario,
                new JudgmentRequest(UUID.randomUUID(), expectedRevision, snapshot, intent, 5));
    }

    private JudgmentService.JudgmentView current() {
        return judgments.caseView(CAMPAIGN, scenario).judgment();
    }

    private long revisions() {
        return TestDatabase.count(dataSource, "SELECT count(*) FROM judgment_revision WHERE scenario_id = '"
                + scenario + "'");
    }

    private static JudgmentSnapshot partial(int contextualizacao) {
        return new JudgmentSnapshot(contextualizacao, null, null, null, null, List.of(), List.of(), null, null,
                null, null, null, null, List.of(), null);
    }
}
