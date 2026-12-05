package br.edu.unitins.tcc.recomendacao;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.alerta.CorpusImportService;
import br.edu.unitins.tcc.support.OllamaStub;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.narayana.jta.QuarkusTransaction;
import br.edu.unitins.tcc.support.Api;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import jakarta.inject.Inject;

@QuarkusTest
class RunResourceTest {

    @Inject
    CorpusImportService corpus;

    @Inject
    GenerateRecommendationUseCase useCase;

    @Inject
    GenerationExecutor executor;

    @Inject
    AlertRepository alerts;

    @Inject
    DataSource dataSource;

    @Inject
    br.edu.unitins.tcc.historico.HistoricalImportService historical;

    @Inject
    br.edu.unitins.tcc.historico.FakeEmbeddingPort embeddings;

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        embeddings.reset();
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
        importHistory(dataSource, historical);
    }

    @Test
    void rodadaSemOllamaSemModeloOuSemHistoricoAtivoE422SemGerar() {
        importCorpus(corpus, "SYN-60");

        OllamaStub.models("mistral:7b-instruct-v0.3-q4_K_M");
        post("principal-42").then().statusCode(422).body("mensagem", containsString("nomic-embed-text:v1.5"));
        OllamaStub.failTags(503);
        post("principal-42").then().statusCode(422).body("mensagem", containsString("Ollama"));
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
        TestDatabase.execute(dataSource, "DELETE FROM historical_case");
        TestDatabase.execute(dataSource, "DELETE FROM historical_import");
        post("principal-42").then().statusCode(422).body("mensagem", containsString("histórico"));

        executor.awaitIdle(Duration.ofSeconds(30));
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM recommendation"));
        assertEquals(List.of(), OllamaStub.requests());
    }

    @Test
    void rotulosForaDaListaSaoRecusados() {
        importCorpus(corpus, "SYN-61");

        post("principal-1").then().statusCode(422);
        post("suplementar-45").then().statusCode(422);
        post("ao-vivo").then().statusCode(422);
        Api.mutation().post("/api/rodadas/ao-vivo/reabertura").then().statusCode(422);
    }

    @Test
    void rodadaParaNoPrimeiroLlmUnavailableEDeixaOsDemaisPendentes() {
        importCorpus(corpus, "SYN-70", "SYN-71", "SYN-72");
        OllamaStub.fail(503);

        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));

        assertEquals(1, OllamaStub.requests().size());
        RestAssured.get("/api/rodadas/principal-42").then().statusCode(200)
                .body("erros", equalTo(1)).body("pendentes", equalTo(2));
    }

    @Test
    void reaberturaApagaSoFalhasSemSaidaDoModeloERegistraAOperacao() {
        importCorpus(corpus, "SYN-80", "SYN-81");
        UUID parserFailure = QuarkusTransaction.requiringNew().call(
                () -> alerts.findByExternalId("SYN-80-ext").orElseThrow().getId());
        OllamaStub.reset("texto livre, não é JSON");
        useCase.generate(parserFailure, "principal-42");
        OllamaStub.fail(503);
        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));
        assertEquals(List.of("LLM_UNAVAILABLE", "MALFORMED_JSON"), TestDatabase.strings(dataSource,
                "SELECT error_code FROM recommendation ORDER BY error_code"));

        Api.mutation().post("/api/rodadas/principal-42/reabertura").then().statusCode(200)
                .body("reabertas", equalTo(1));

        assertEquals(List.of("MALFORMED_JSON"), TestDatabase.strings(dataSource,
                "SELECT error_code FROM recommendation"));
        assertEquals(List.of("principal-42|1|1"), TestDatabase.strings(dataSource,
                "SELECT run_label || '|' || quantity || '|' || jsonb_array_length(recommendation_ids) FROM run_reopening"));
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));
        RestAssured.get("/api/rodadas/principal-42").then().body("concluidas", equalTo(1)).body("erros", equalTo(1));
    }

    @Test
    void timeoutDoModeloEResultadoENaoEReaberto() {
        importCorpus(corpus, "SYN-85");
        UUID alertId = QuarkusTransaction.requiringNew().call(
                () -> alerts.findByExternalId("SYN-85-ext").orElseThrow().getId());
        TestDatabase.execute(dataSource, """
                INSERT INTO recommendation (id, alert_id, run_label, seed, state, error_code, created_at, finished_at)
                VALUES (gen_random_uuid(), '%s', 'principal-42', 42, 'ERRO_GERACAO', 'LLM_TIMEOUT', now(), now())
                """.formatted(alertId));

        Api.mutation().post("/api/rodadas/principal-42/reabertura").then().statusCode(200)
                .body("reabertas", equalTo(0));

        assertEquals(List.of("LLM_TIMEOUT"), TestDatabase.strings(dataSource, "SELECT error_code FROM recommendation"));
    }

    @Test
    void reaberturaDeRodadaReferenciadaPorCampanhaE409() {
        importCorpus(corpus, "SYN-90");
        TestDatabase.execute(dataSource, """
                INSERT INTO evaluation_campaign (id, protocol_version, primary_run_label, order_seed, pilot, created_at,
                                                 manifest)
                VALUES ('campanha-ref', 'p', 'principal-42', 1, true, now(), '{}'::jsonb)
                """);

        Api.mutation().post("/api/rodadas/principal-42/reabertura").then().statusCode(409);
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM run_reopening"));
    }

    static void importHistory(DataSource dataSource, br.edu.unitins.tcc.historico.HistoricalImportService historical) {
        TestDatabase.execute(dataSource, "DELETE FROM historical_case");
        TestDatabase.execute(dataSource, "DELETE FROM historical_import");
        historical.importFile(("{\"version\":\"hist-rodada\",\"cases\":[{\"id\":\"71000000-0000-4000-8000-000000000001\","
                + "\"ruleId\":\"5710\",\"level\":5,\"description\":\"sshd: invalid user\",\"agentId\":\"001\","
                + "\"payload\":{},\"factualSummary\":\"Caso informativo.\",\"previousAction\":null,"
                + "\"previousDecision\":null,\"occurredAt\":\"2026-08-01T12:00:00Z\"}]}").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void rodadaPrincipalComSementeEfetivaEAceitaESuplementarDivergenteE422() {
        importCorpus(corpus, "SYN-20", "SYN-21");

        post("principal-42").then().statusCode(202).body("seed", equalTo(42));
        executor.awaitIdle(Duration.ofSeconds(30));

        post("suplementar-43").then().statusCode(422).body("mensagem", containsString("TCC_LLM_SEED"));
        RestAssured.get("/api/rodadas/principal-42").then().statusCode(200)
                .body("total", equalTo(2))
                .body("concluidas", equalTo(2))
                .body("erros", equalTo(0))
                .body("pendentes", equalTo(0))
                .body("seed", equalTo(42));
        assertEquals(List.of("42", "42"), TestDatabase.strings(dataSource,
                "SELECT seed FROM recommendation WHERE run_label = 'principal-42'"));
    }

    @Test
    void rodadaInterrompidaEReenviadaGeraSoOsPendentes() {
        importCorpus(corpus, "SYN-30", "SYN-31", "SYN-32");
        UUID first = QuarkusTransaction.requiringNew().call(
                () -> alerts.findByExternalId("SYN-30-ext").orElseThrow().getId());
        useCase.generate(first, "principal-42");
        assertEquals(1, OllamaStub.requests().size());

        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));
        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));

        assertEquals(3, OllamaStub.requests().size());
        assertEquals(3, TestDatabase.count(dataSource,
                "SELECT count(*) FROM recommendation WHERE run_label = 'principal-42'"));
    }

    @Test
    void falhaNaRodadaEContadaComoErroSemRetry() {
        importCorpus(corpus, "SYN-40");
        OllamaStub.fail(500);

        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));
        post("principal-42").then().statusCode(202);
        executor.awaitIdle(Duration.ofSeconds(30));

        assertEquals(1, OllamaStub.requests().size());
        RestAssured.get("/api/rodadas/principal-42").then().statusCode(200)
                .body("erros", equalTo(1)).body("pendentes", equalTo(0));
    }

    static io.restassured.response.Response post(String runLabel) {
        return Api.mutation()
                .body("{\"runLabel\":\"" + runLabel + "\"}").post("/api/rodadas");
    }

    static void importCorpus(CorpusImportService corpus, String... scenarioIds) {
        StringBuilder entries = new StringBuilder();
        for (String scenarioId : scenarioIds) {
            if (!entries.isEmpty()) {
                entries.append(',');
            }
            entries.append("{\"scenarioId\":\"").append(scenarioId).append("\",\"source\":")
                    .append("{\"timestamp\":\"2026-09-20T10:00:00.000+0000\",\"id\":\"").append(scenarioId)
                    .append("-ext\",\"rule\":{\"level\":5,\"description\":\"sshd: invalid user\",\"id\":\"5710\"},")
                    .append("\"agent\":{\"id\":\"001\"},\"data\":{\"srcip\":\"198.51.100.77\"}}}");
        }
        corpus.importBatch(("{\"alerts\":[" + entries + "]}").getBytes(StandardCharsets.UTF_8));
    }
}
