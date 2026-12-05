package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.acao.CatalogActionRepository;
import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.alerta.CorpusImportService;
import br.edu.unitins.tcc.alerta.WazuhAlertSourceAdapter;
import br.edu.unitins.tcc.historico.FakeEmbeddingPort;
import br.edu.unitins.tcc.support.OllamaStub;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

/**
 * O prompt da geração é montado a partir do texto original do {@code _source} (payload_raw),
 * decodificado como o polling decodificava, e não do jsonb, que normaliza números.
 */
@QuarkusTest
class PayloadRawFidelityTest {

    static final String SOURCE = "{\"timestamp\":\"2026-09-20T10:00:00.000+0000\",\"id\":\"raw-1\","
            + "\"rule\":{\"level\":5,\"description\":\"sshd: invalid user\",\"id\":\"5710\"},"
            + "\"agent\":{\"id\":\"001\"},"
            + "\"data\":{\"srcip\":\"198.51.100.77\",\"cem\":1e2,\"ratio\":1.50,\"zero\":-0.0,\"token\":\"segredo\"}}";

    @Inject
    GenerateRecommendationUseCase useCase;

    @Inject
    CorpusImportService corpus;

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    CatalogActionRepository catalog;

    @Inject
    GenerationSettings settings;

    @Inject
    FakeEmbeddingPort embeddings;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        TestDatabase.execute(dataSource, "DELETE FROM historical_case");
        TestDatabase.execute(dataSource, "DELETE FROM historical_import");
        embeddings.reset();
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
    }

    @Test
    void promptUsaONumeroComoDecodificadoDoTextoOriginal() {
        corpus.importBatch(("{\"alerts\":[{\"scenarioId\":\"RAW-1\",\"source\":" + SOURCE + "}]}")
                .getBytes(StandardCharsets.UTF_8));
        UUID alertId = QuarkusTransaction.requiringNew().call(
                () -> alerts.findByExternalId("raw-1").orElseThrow().getId());
        assertEquals(List.of(SOURCE), TestDatabase.strings(dataSource, "SELECT payload_raw FROM alert"));

        UUID recommendationId = useCase.generate(alertId, "principal-42");

        JsonObject decoded = WazuhAlertSourceAdapter.sanitized(new JsonObject(SOURCE));
        CatalogSnapshot catalogSnapshot = QuarkusTransaction.requiringNew().call(() -> new CatalogSnapshot(
                catalog.listActive().stream()
                        .map(action -> new CatalogSnapshot.AllowedAction(
                                action.getSlug(), action.getDescription(), action.getParameterSchema()))
                        .toList()));
        String expected = new PromptComposer().compose(settings,
                new AlertSnapshot(alertId, "5710", 5, "sshd: invalid user", "001", decoded),
                List.of(), catalogSnapshot).text();
        String actual = QuarkusTransaction.requiringNew().call(
                () -> recommendations.findById(recommendationId).getPromptText());
        assertEquals(expected, actual);
        assertTrue(actual.contains("100.0") && actual.contains("1.5") && actual.contains("-0.0"), actual);
        assertTrue(!actual.contains("segredo"));
    }
}
