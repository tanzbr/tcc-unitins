package br.edu.unitins.tcc.historico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.support.Api;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;

@QuarkusTest
class HistoricalImportServiceTest {

    @Inject
    HistoricalImportService service;

    @Inject
    DataSource dataSource;

    @Inject
    FakeEmbeddingPort embeddings;

    @BeforeEach
    void clean() {
        HistoricalTestData.clean(dataSource);
        embeddings.reset();
    }

    @Test
    void importacaoGravaCasosComEmbeddingDeDocumentoHashEVersaoAtiva() {
        byte[] content = HistoricalTestData.threeCases("historico-v1");

        HistoricalImportResult result = service.importFile(content);

        assertEquals("historico-v1", result.version());
        assertEquals(3, result.count());
        assertEquals(sha256(content), result.sha256());
        assertTrue(result.created());
        assertEquals(3, HistoricalTestData.count(dataSource,
                "SELECT count(*) FROM historical_case WHERE import_version = 'historico-v1' AND vector_dims(embedding) = 768"));
        assertEquals(1, HistoricalTestData.count(dataSource, """
                SELECT count(*) FROM historical_import
                WHERE version = 'historico-v1' AND active AND file_sha256 = '%s'
                  AND embedding_model = 'nomic-embed-text:v1.5' AND input_version = 1
                """.formatted(sha256(content))));
        assertEquals(3, embeddings.inputs().size());
        assertTrue(embeddings.inputs().stream().allMatch(input -> input.startsWith("search_document: {")));
    }

    @Test
    void reimportarMesmaVersaoComMesmoHashEIdempotente() {
        byte[] content = HistoricalTestData.threeCases("historico-v1");
        service.importFile(content);
        embeddings.reset();

        HistoricalImportResult again = service.importFile(content);

        assertFalse(again.created());
        assertEquals(3, again.count());
        assertEquals(3, HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_case"));
        assertEquals(List.of(), embeddings.inputs());
    }

    @Test
    void mesmaVersaoComConteudoDiferenteERecusadaCom409() {
        service.importFile(HistoricalTestData.threeCases("historico-v1"));
        byte[] changed = HistoricalTestData.file("historico-v1", List.of(HistoricalTestData.historicalCase(
                "30000000-0000-4000-8000-000000000009", "5712", 10, "outro", "Outro resumo.", null, null)));

        ClientErrorException error = assertThrows(ClientErrorException.class, () -> service.importFile(changed));

        assertEquals(409, error.getResponse().getStatus());
        assertEquals(3, HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_case"));
    }

    @Test
    void versaoNovaDesativaAAnterior() {
        service.importFile(HistoricalTestData.threeCases("historico-v1"));

        service.importFile(HistoricalTestData.threeCases("historico-v2"));

        assertEquals(1, HistoricalTestData.count(dataSource,
                "SELECT count(*) FROM historical_import WHERE active AND version = 'historico-v2'"));
        assertEquals(1, HistoricalTestData.count(dataSource,
                "SELECT count(*) FROM historical_import WHERE NOT active AND version = 'historico-v1'"));
        assertEquals(6, HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_case"));
    }

    @Test
    void reimportarVersaoInativaE409PedindoNovaVersao() {
        byte[] v1 = HistoricalTestData.threeCases("historico-v1");
        service.importFile(v1);
        service.importFile(HistoricalTestData.threeCases("historico-v2"));

        ClientErrorException error = assertThrows(ClientErrorException.class, () -> service.importFile(v1));

        assertEquals(409, error.getResponse().getStatus());
        assertTrue(error.getMessage().contains("nova versão"), error.getMessage());
        assertEquals(1, HistoricalTestData.count(dataSource,
                "SELECT count(*) FROM historical_import WHERE active AND version = 'historico-v2'"));
    }

    @Test
    void arquivoInvalidoERecusadoSemGravar() {
        byte[] invalidDecision = HistoricalTestData.file("historico-v1", List.of(HistoricalTestData.historicalCase(
                "30000000-0000-4000-8000-000000000001", "5712", 10, "d", "s", "bloquear-ip-firewall", "AJUSTADA")));
        byte[] unknownAction = HistoricalTestData.file("historico-v1", List.of(HistoricalTestData.historicalCase(
                "30000000-0000-4000-8000-000000000001", "5712", 10, "d", "s", "reiniciar-servidor", "APROVADA")));
        byte[] duplicated = HistoricalTestData.file("historico-v1", List.of(
                HistoricalTestData.historicalCase("30000000-0000-4000-8000-000000000001", "5712", 10, "d", "s", null, null),
                HistoricalTestData.historicalCase("30000000-0000-4000-8000-000000000001", "5712", 10, "d", "s", null, null)));

        assertThrows(BadRequestException.class, () -> service.importFile(invalidDecision));
        assertThrows(BadRequestException.class, () -> service.importFile(unknownAction));
        assertThrows(BadRequestException.class, () -> service.importFile(duplicated));
        assertThrows(BadRequestException.class, () -> service.importFile("{".getBytes(StandardCharsets.UTF_8)));
        assertThrows(BadRequestException.class, () -> service.importFile(HistoricalTestData.file("historico-v1", List.of())));
        assertEquals(0, HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_import"));
    }

    @Test
    void endpointDeImportacaoResponde201E409() {
        byte[] content = HistoricalTestData.threeCases("historico-v1");
        Api.mutation().body(content)
                .post("/api/historico/importacao").then().statusCode(201);
        Api.mutation().body(content)
                .post("/api/historico/importacao").then().statusCode(200);
        Api.mutation()
                .body(HistoricalTestData.file("historico-v1", List.of(HistoricalTestData.historicalCase(
                        "30000000-0000-4000-8000-000000000009", "5712", 10, "outro", "Outro.", null, null))))
                .post("/api/historico/importacao").then().statusCode(409);
    }

    @Test
    void ollamaIndisponivelNaImportacaoResponde503SemGravar() {
        embeddings.unavailable(true);
        try {
            Api.mutation().body(HistoricalTestData.threeCases("historico-v1"))
                    .post("/api/historico/importacao").then().statusCode(503)
                    .body("mensagem", org.hamcrest.Matchers.containsString("Ollama"));
            assertEquals(0, HistoricalTestData.count(dataSource, "SELECT count(*) FROM historical_import"));
        } finally {
            embeddings.reset();
        }
    }

    private static String sha256(byte[] content) {
        try {
            return java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(content));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
