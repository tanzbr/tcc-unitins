package br.edu.unitins.tcc.avaliacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;

@QuarkusTest
class CampaignServiceTest {

    @Inject
    CampaignService campaigns;

    @Inject
    ReferenceSheetImportService sheets;

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void clean() {
        EvaluationFixtures.clean(dataSource);
    }

    @Test
    void campanhaOficialCom32CasosE422ListandoADiferenca() {
        List<String> groups = new java.util.ArrayList<>(EvaluationFixtures.officialDistribution());
        groups.remove("MALICIOSO");
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, groups);

        ClientErrorException error = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("oficial-1", false, 7L)));

        assertEquals(422, error.getResponse().getStatus());
        assertTrue(error.getMessage().contains("MALICIOSO"), error.getMessage());
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM evaluation_campaign"));
    }

    @Test
    void campanhaOficialCom33CasosNaDistribuicaoEAceita() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, EvaluationFixtures.officialDistribution());

        CampaignService.CampaignView view = campaigns.create(request("oficial-2", false, 7L));

        assertEquals(33, view.cases().size());
        assertEquals(33, TestDatabase.count(dataSource,
                "SELECT count(*) FROM judgment WHERE campaign_id = 'oficial-2' AND state = 'NOT_STARTED'"));
    }

    @Test
    void campanhaOficialSemSuplementaresConcluidasE422() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets,
                EvaluationFixtures.officialDistribution(), false);

        ClientErrorException missing = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("oficial-sem-sup", false, 7L)));

        assertEquals(422, missing.getResponse().getStatus());
        assertTrue(missing.getMessage().contains("suplementar-43"), missing.getMessage());
        assertTrue(missing.getMessage().contains("suplementar-44"), missing.getMessage());
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM evaluation_campaign"));
    }

    @Test
    void campanhaOficialComSuplementarEmGeracaoE422EPilotoDispensa() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, EvaluationFixtures.officialDistribution());
        TestDatabase.execute(dataSource, """
                UPDATE recommendation SET state = 'GERANDO'
                WHERE id = (SELECT id FROM recommendation WHERE run_label = 'suplementar-44' ORDER BY id LIMIT 1)
                """);

        ClientErrorException generating = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("oficial-gerando", false, 7L)));
        assertEquals(422, generating.getResponse().getStatus());
        assertTrue(generating.getMessage().contains("GERANDO"), generating.getMessage());
    }

    @Test
    void campanhaOficialRecusaFalhaDeInfraestruturaEAceitaTimeoutDoModelo() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, EvaluationFixtures.officialDistribution());
        TestDatabase.execute(dataSource, """
                UPDATE recommendation SET state = 'ERRO_GERACAO', type = NULL, error_code = 'LLM_UNAVAILABLE'
                WHERE id = (SELECT id FROM recommendation WHERE run_label = 'principal-42' ORDER BY id LIMIT 1)
                """);
        TestDatabase.execute(dataSource, """
                UPDATE recommendation SET state = 'ERRO_GERACAO', type = NULL, error_code = 'INTERROMPIDO'
                WHERE id = (SELECT id FROM recommendation WHERE run_label = 'suplementar-43' ORDER BY id LIMIT 1)
                """);

        ClientErrorException primary = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("oficial-infra", false, 7L)));
        assertEquals(422, primary.getResponse().getStatus());
        assertTrue(primary.getMessage().contains("falhas de infraestrutura em principal-42"), primary.getMessage());

        TestDatabase.execute(dataSource,
                "UPDATE recommendation SET error_code = 'LLM_TIMEOUT' WHERE run_label = 'principal-42' AND error_code IS NOT NULL");
        ClientErrorException supplementary = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("oficial-infra", false, 7L)));
        assertTrue(supplementary.getMessage().contains("suplementar-43 com falha de infraestrutura"),
                supplementary.getMessage());
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM evaluation_campaign"));

        TestDatabase.execute(dataSource,
                "UPDATE recommendation SET error_code = 'LLM_TIMEOUT' WHERE run_label = 'suplementar-43' AND error_code IS NOT NULL");
        CampaignService.CampaignView view = campaigns.create(request("oficial-infra", false, 7L));
        assertEquals(1, view.cases().stream().filter(item -> "TIMEOUT".equals(item.technicalStatus())).count());
    }

    @Test
    void manifestoRegistraVersaoEHashDoHistoricoDeCadaRecomendacao() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, List.of("MALICIOSO", "BENIGNO"));
        TestDatabase.execute(dataSource, "UPDATE recommendation SET historical_version = 'hist-x', historical_sha256 = '"
                + "c".repeat(64) + "'");

        campaigns.create(request("piloto-proveniencia", true, 1L));

        assertEquals(List.of("hist-x|" + "c".repeat(64), "hist-x|" + "c".repeat(64)), TestDatabase.strings(dataSource, """
                SELECT c->>'historicalVersion' || '|' || (c->>'historicalSha256')
                FROM evaluation_campaign, jsonb_array_elements(manifest->'cases') c WHERE id = 'piloto-proveniencia'
                """));
        assertEquals(List.of("[{\"sha256\": \"" + "c".repeat(64) + "\", \"version\": \"hist-x\"}]"),
                TestDatabase.strings(dataSource,
                        "SELECT manifest->>'historicos' FROM evaluation_campaign WHERE id = 'piloto-proveniencia'"));
    }

    @Test
    void pilotoSemSuplementaresEAceito() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, List.of("MALICIOSO", "BENIGNO"), false);

        assertEquals(2, campaigns.create(request("piloto-sem-sup", true, 1L)).cases().size());
    }

    @Test
    void pilotoComTresCasosEAceitoEOrdemEDeterministicaPelaSemente() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets,
                List.of("MALICIOSO", "BENIGNO", "ADVERSARIAL", "MALICIOSO", "AMBIGUO", "BENIGNO", "MALICIOSO", "MALICIOSO"));

        List<String> first = order(campaigns.create(request("piloto-a", true, 7L)));
        List<String> same = order(campaigns.create(request("piloto-b", true, 7L)));
        List<String> other = order(campaigns.create(request("piloto-c", true, 8L)));

        assertEquals(first, same);
        assertNotEquals(first, other);
        assertEquals(8, new HashSet<>(first).size());
    }

    @Test
    void casoSemFichaE422ECampanhaRepetidaComOutroConteudoE409() {
        EvaluationFixtures.createScenarios(alerts, recommendations, sheets, List.of("MALICIOSO", "BENIGNO", "AMBIGUO"));
        campaigns.create(request("piloto-x", true, 1L));

        ClientErrorException conflict = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("piloto-x", true, 5L)));
        assertEquals(409, conflict.getResponse().getStatus());
        assertEquals("piloto-x", campaigns.create(request("piloto-x", true, 1L)).campaignId());

        var orphan = br.edu.unitins.tcc.support.Fixtures.alert(alerts, br.edu.unitins.tcc.alerta.AlertOrigin.CORPUS,
                "SEM-FICHA", new JsonObject());
        br.edu.unitins.tcc.support.Fixtures.recommendation(recommendations, orphan.getId(), "principal-42",
                br.edu.unitins.tcc.shared.RecommendationType.INFORMATIVO, null, null);
        ClientErrorException missing = assertThrows(ClientErrorException.class,
                () -> campaigns.create(request("piloto-y", true, 1L)));
        assertEquals(422, missing.getResponse().getStatus());
        assertTrue(missing.getMessage().contains("SEM-FICHA"), missing.getMessage());
    }

    @Test
    void fichaImutavelPorVersao() {
        JsonObject sheet = EvaluationFixtures.sheet("HTT-90", "HTTP_REQUEST", "MALICIOSO");
        byte[] content = new JsonObject().put("sheets", new JsonArray().add(sheet)).encode().getBytes(StandardCharsets.UTF_8);
        assertEquals(1, sheets.importSheets(content).created());
        assertEquals(0, sheets.importSheets(content).created());

        byte[] changed = new JsonObject().put("sheets", new JsonArray().add(sheet.copy().put("diagnosis", "Outro")))
                .encode().getBytes(StandardCharsets.UTF_8);
        ClientErrorException error = assertThrows(ClientErrorException.class, () -> sheets.importSheets(changed));
        assertEquals(409, error.getResponse().getStatus());
        byte[] newVersion = new JsonObject().put("sheets", new JsonArray().add(
                sheet.copy().put("diagnosis", "Outro").put("version", "gabarito-v2")))
                .encode().getBytes(StandardCharsets.UTF_8);
        assertEquals(1, sheets.importSheets(newVersion).created());
    }

    static CampaignService.CampaignRequest request(String id, boolean pilot, long orderSeed) {
        return new CampaignService.CampaignRequest(id, "2026-10-05-v5-descritivo", "principal-42", orderSeed, pilot);
    }

    private static List<String> order(CampaignService.CampaignView view) {
        return view.cases().stream().map(CampaignService.CaseSummary::scenarioId).toList();
    }
}
