package br.edu.unitins.tcc.avaliacao;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.avaliacao.JudgmentService.Intent;
import br.edu.unitins.tcc.avaliacao.JudgmentService.JudgmentRequest;
import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.FalhaAdicional;
import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

@QuarkusTest
class ExportServiceTest {

    private static final String CAMPAIGN = "piloto-exportacao";

    @Inject
    ExportService exports;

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
    DataSource dataSource;

    private List<String> scenarios;

    @BeforeEach
    void setUp() {
        EvaluationFixtures.clean(dataSource);
        scenarios = EvaluationFixtures.createScenarios(alerts, recommendations, sheets,
                List.of("MALICIOSO", "BENIGNO", "AMBIGUO"));
        campaigns.create(CampaignServiceTest.request(CAMPAIGN, true, 3L));
        JudgmentSnapshot withFormula = new JudgmentSnapshot(4, 3, 5, 4, JudgmentSnapshot.Classe.ACEITAVEL,
                List.of(), List.of(FalhaAdicional.NENHUMA, FalhaAdicional.OUTRA).subList(0, 1), false, true, false,
                false, true, null, List.of(), "=HYPERLINK(\"x\")");
        judgments.save(CAMPAIGN, scenarios.getFirst(),
                new JudgmentRequest(UUID.randomUUID(), 0, withFormula, Intent.COMPLETE, 42));
    }

    @Test
    void exportacaoGeraJsonCompletoECsvComUmaLinhaPorCaso() {
        ExportService.Export export = exports.export(CAMPAIGN, null);

        assertEquals(FrozenManifestVerifier.sha256(export.json()), export.exportId());
        JsonObject json = new JsonObject(new String(export.json(), StandardCharsets.UTF_8));
        assertEquals(CAMPAIGN, json.getJsonObject("campaign").getString("campaignId"));
        assertEquals(3, json.getJsonArray("cases").size());
        assertEquals(1, json.getJsonObject("counts").getInteger("concluidos"));
        String csv = new String(export.csv(), StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n");
        assertEquals(String.join(",", ExportService.CSV_COLUMNS), lines[0]);
        assertEquals(1 + 3, lines.length);
        assertEquals("COMPLETED", json.getJsonArray("cases").getJsonObject(0).getJsonObject("judgment").getString("state"));
        assertTrue(csv.contains("'=HYPERLINK(\"\"x\"\")"), csv);
        assertTrue(json.encode().contains("=HYPERLINK(\\\"x\\\")"));
    }

    @Test
    void metadadosDoProvedorVaoParaOFimDoCsvEParaOJson() {
        ExportService.Export export = exports.export(CAMPAIGN, null);

        List<String> columns = ExportService.CSV_COLUMNS;
        assertEquals("sheet_sha256", columns.get(columns.size() - 8));
        assertEquals(List.of("provider", "modelo_resposta", "tokens_entrada", "tokens_saida", "tokens_raciocinio",
                "schema_estrito", "prompt_sha256_paridade"), columns.subList(columns.size() - 7, columns.size()));
        String csv = new String(export.csv(), StandardCharsets.UTF_8);
        JsonObject first = new JsonObject(new String(export.json(), StandardCharsets.UTF_8))
                .getJsonArray("cases").getJsonObject(0);
        String scenarioId = first.getString("scenarioId");
        assertEquals("ollama|mistral:7b-instruct-v0.3-q4_K_M|700|80|NA|true", String.join("|",
                cell(csv, scenarioId, "provider"), cell(csv, scenarioId, "modelo_resposta"),
                cell(csv, scenarioId, "tokens_entrada"), cell(csv, scenarioId, "tokens_saida"),
                cell(csv, scenarioId, "tokens_raciocinio"), cell(csv, scenarioId, "schema_estrito")));
        for (JsonObject recommendation : List.of(first.getJsonObject("primary"),
                first.getJsonArray("supplementary").getJsonObject(0))) {
            assertEquals("ollama", recommendation.getString("provider"));
            assertEquals("mistral:7b-instruct-v0.3-q4_K_M", recommendation.getString("modelo_resposta"));
            assertEquals(700, recommendation.getInteger("tokens_entrada"));
            assertEquals(80, recommendation.getInteger("tokens_saida"));
            assertTrue(recommendation.containsKey("tokens_raciocinio"));
            assertNull(recommendation.getInteger("tokens_raciocinio"));
            assertEquals(true, recommendation.getBoolean("schema_estrito"));
            assertEquals("b".repeat(64), recommendation.getString("promptSha256"));
            assertEquals(FrozenManifestVerifier.sha256("PROMPT".getBytes(StandardCharsets.UTF_8)),
                    recommendation.getString("promptSha256Paridade"));
        }
    }

    @Test
    void hashDeParidadeIgnoraSoOUuidInternoDoAlerta() {
        String local = "{\"alertId\":\"11111111-1111-4111-8111-111111111111\",\"ruleId\":\"100100\"}";
        String hosted = "{\"alertId\":\"22222222-2222-4222-8222-222222222222\",\"ruleId\":\"100100\"}";
        String other = "{\"alertId\":\"22222222-2222-4222-8222-222222222222\",\"ruleId\":\"100101\"}";

        String hash = JudgmentService.parityHash(local, "11111111-1111-4111-8111-111111111111");

        assertEquals(64, hash.length());
        assertEquals(hash, JudgmentService.parityHash(hosted, "22222222-2222-4222-8222-222222222222"));
        assertNotEquals(hash, JudgmentService.parityHash(other, "22222222-2222-4222-8222-222222222222"));
        assertNull(JudgmentService.parityHash(null, "22222222-2222-4222-8222-222222222222"));
    }

    @Test
    void motivoNuloDasNotasConsideraOsQuatroCriteriosEClasse() {
        JudgmentSnapshot partial = new JudgmentSnapshot(4, 3, null, null, null, List.of(), List.of(), null, null,
                null, null, null, null, List.of(), null);
        judgments.save(CAMPAIGN, scenarios.get(1),
                new JudgmentRequest(UUID.randomUUID(), 0, partial, Intent.SAVE, 3));

        String csv = new String(exports.export(CAMPAIGN, null).csv(), StandardCharsets.UTF_8);

        assertEquals("NA|NA", reasons(csv, scenarios.getFirst()));
        assertEquals("NAO_PREENCHIDO|NAO_PREENCHIDO", reasons(csv, scenarios.get(1)));
        assertEquals("NAO_INICIADO|NAO_INICIADO", reasons(csv, scenarios.get(2)));
    }

    @Test
    void latenciaTotalDaGeracaoEmMilissegundosNoJsonENoCsv() {
        TestDatabase.execute(dataSource, """
                UPDATE recommendation r SET finished_at = r.created_at + interval '1234 milliseconds'
                FROM alert a WHERE a.id = r.alert_id AND a.scenario_id = '%s'
                """.formatted(scenarios.getFirst()));
        TestDatabase.execute(dataSource, """
                UPDATE recommendation r SET finished_at = NULL
                FROM alert a WHERE a.id = r.alert_id AND a.scenario_id = '%s'
                """.formatted(scenarios.get(1)));

        ExportService.Export export = exports.export(CAMPAIGN, null);

        JsonObject json = new JsonObject(new String(export.json(), StandardCharsets.UTF_8));
        JsonObject first = exportedCase(json, scenarios.getFirst());
        assertEquals(1234L, first.getJsonObject("primary").getLong("latencyMs"));
        assertEquals(List.of(1234L, 1234L), first.getJsonArray("supplementary").stream()
                .map(item -> ((JsonObject) item).getLong("latencyMs")).toList());
        assertNull(exportedCase(json, scenarios.get(1)).getJsonObject("primary").getLong("latencyMs"));
        String csv = new String(export.csv(), StandardCharsets.UTF_8);
        assertEquals("1234", cell(csv, scenarios.getFirst(), "latencia_ms"));
        assertEquals("NA", cell(csv, scenarios.get(1), "latencia_ms"));
    }

    private static JsonObject exportedCase(JsonObject json, String scenarioId) {
        return json.getJsonArray("cases").stream().map(JsonObject.class::cast)
                .filter(item -> scenarioId.equals(item.getString("scenarioId"))).findFirst().orElseThrow();
    }

    /** notas_motivo_nulo|classe_motivo_nulo da linha do cenário. */
    private static String reasons(String csv, String scenarioId) {
        return cell(csv, scenarioId, "notas_motivo_nulo") + "|" + cell(csv, scenarioId, "classe_motivo_nulo");
    }

    private static String cell(String csv, String scenarioId, String column) {
        String[] lines = csv.split("\r\n");
        List<String> header = List.of(lines[0].split(","));
        for (String line : lines) {
            String[] cells = line.split(",", -1);
            if (cells.length == header.size() && cells[header.indexOf("scenario_id")].equals(scenarioId)) {
                return cells[header.indexOf(column)];
            }
        }
        throw new AssertionError("Linha não encontrada: " + scenarioId);
    }

    @Test
    void mesmoExportIdDevolveOsMesmosBytes() {
        ExportService.Export first = exports.export(CAMPAIGN, null);

        ExportService.Export again = exports.export(CAMPAIGN, first.exportId());

        assertArrayEquals(first.json(), again.json());
        assertArrayEquals(first.csv(), again.csv());
        byte[] viaHttp = RestAssured.get("/api/avaliacao/campanhas/" + CAMPAIGN + "/export?format=csv&exportId="
                + first.exportId()).then().statusCode(200).header("X-Export-Id", first.exportId())
                .extract().asByteArray();
        assertArrayEquals(first.csv(), viaHttp);
        RestAssured.get("/api/avaliacao/campanhas/" + CAMPAIGN + "/export?format=json&exportId=" + "0".repeat(64))
                .then().statusCode(404);
    }
}
