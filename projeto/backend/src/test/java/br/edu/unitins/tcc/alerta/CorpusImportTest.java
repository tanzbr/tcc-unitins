package br.edu.unitins.tcc.alerta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.historico.AlertCanonicalText;
import br.edu.unitins.tcc.recomendacao.AlertSnapshot;
import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.narayana.jta.QuarkusTransaction;
import br.edu.unitins.tcc.support.Api;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;

@QuarkusTest
class CorpusImportTest {

    static final String SOURCE_1 = "{\"timestamp\":\"2026-09-20T10:00:00.000+0000\",\"id\":\"1758362400.1001\","
            + "\"rule\":{\"level\":10,\"description\":\"sshd: brute force\",\"id\":\"5712\"},"
            + "\"agent\":{\"id\":\"001\",\"name\":\"web-01\"},"
            + "\"data\":{\"srcip\":\"203.0.113.45\",\"dstuser\":\"root\",\"password\":\"segredo\"},"
            + "\"full_log\":\"Failed password for root\",\"location\":\"/var/log/auth.log\"}";
    static final String SOURCE_2 = "{\"timestamp\":\"2026-09-20T10:05:00.000+0000\",\"id\":\"1758362700.1002\","
            + "\"rule\":{\"level\":5,\"description\":\"sshd: invalid user\",\"id\":\"5710\"},"
            + "\"agent\":{\"id\":\"002\"},\"data\":{\"srcip\":\"198.51.100.77\",\"ratio\":0.5}}";

    @Inject
    CorpusImportService service;

    @Inject
    AlertRepository alerts;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void clean() {
        TestDatabase.cleanOperational(dataSource);
    }

    @Test
    void loteValidoCriaAlertasCorpusSemRecomendacaoComHashDosBytesRecebidos() {
        CorpusImportResult result = service.importBatch(batch(
                entry("SYN-01", SOURCE_1), entry("SYN-02", SOURCE_2)));

        assertEquals(2, result.created());
        assertEquals(2, TestDatabase.count(dataSource,
                "SELECT count(*) FROM alert WHERE origin = 'CORPUS'"));
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM recommendation"));
        assertEquals(List.of(sha256(SOURCE_1)), TestDatabase.strings(dataSource,
                "SELECT content_sha256 FROM alert WHERE scenario_id = 'SYN-01'"));
        assertEquals(List.of("1758362400.1001|5712|10|001"), TestDatabase.strings(dataSource,
                "SELECT external_id || '|' || rule_id || '|' || level || '|' || agent_id FROM alert WHERE scenario_id = 'SYN-01'"));
        assertEquals(List.of("0"), TestDatabase.strings(dataSource,
                "SELECT count(*) FROM alert WHERE payload::text LIKE '%segredo%'"));
        assertEquals(1, TestDatabase.count(dataSource, "SELECT count(*) FROM corpus_import"));
    }

    @Test
    void textoCanonicoSobreviveAoBancoSemAlteracao() {
        service.importBatch(batch(entry("SYN-02", SOURCE_2)));
        AlertEntity stored = QuarkusTransaction.requiringNew().call(
                () -> alerts.findByExternalId("1758362700.1002").orElseThrow());
        JsonObject original = new JsonObject(SOURCE_2);

        String fromDatabase = AlertCanonicalText.from(stored).text();
        String fromSource = AlertCanonicalText.from(new AlertSnapshot(stored.getId(), "5710", 5,
                "sshd: invalid user", "002", original)).text();

        assertEquals(fromSource, fromDatabase);
    }

    @Test
    void reimportarLoteIdenticoEIdempotente() {
        byte[] content = batch(entry("SYN-01", SOURCE_1), entry("SYN-02", SOURCE_2));
        service.importBatch(content);

        CorpusImportResult again = service.importBatch(content);

        assertEquals(0, again.created());
        assertEquals(2, TestDatabase.count(dataSource, "SELECT count(*) FROM alert"));
        assertEquals(1, TestDatabase.count(dataSource, "SELECT count(*) FROM corpus_import"));
    }

    @Test
    void externalIdExistenteComConteudoDiferenteRecusaOLoteInteiro() {
        service.importBatch(batch(entry("SYN-01", SOURCE_1)));
        String changed = SOURCE_1.replace("203.0.113.45", "203.0.113.46");

        ClientErrorException error = assertThrows(ClientErrorException.class,
                () -> service.importBatch(batch(entry("SYN-02", SOURCE_2), entry("SYN-01", changed))));

        assertEquals(409, error.getResponse().getStatus());
        assertEquals(List.of("SYN-01"), TestDatabase.strings(dataSource, "SELECT scenario_id FROM alert"));
        assertEquals(1, TestDatabase.count(dataSource, "SELECT count(*) FROM corpus_import"));
    }

    @Test
    void scenarioIdDuplicadoNoLoteERecusadoCom400() {
        assertThrows(BadRequestException.class,
                () -> service.importBatch(batch(entry("SYN-01", SOURCE_1), entry("SYN-01", SOURCE_2))));
        assertThrows(BadRequestException.class,
                () -> service.importBatch(batch(entry("SYN-01", "{\"id\":\"sem-regra\"}"))));
        assertThrows(BadRequestException.class,
                () -> service.importBatch("{\"alerts\":[".getBytes(StandardCharsets.UTF_8)));
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM alert"));
    }

    @Test
    void tiposErradosNoSourceSao400() {
        String ruleAsText = SOURCE_2.replace("\"rule\":{\"level\":5,\"description\":\"sshd: invalid user\",\"id\":\"5710\"}",
                "\"rule\":\"5710\"");
        String levelAsText = SOURCE_2.replace("\"level\":5", "\"level\":\"cinco\"");
        String agentAsNumber = SOURCE_2.replace("\"agent\":{\"id\":\"002\"}", "\"agent\":{\"id\":2}");
        String sourceAsArray = "[1,2]";

        for (String source : List.of(ruleAsText, levelAsText, agentAsNumber)) {
            assertThrows(BadRequestException.class, () -> service.importBatch(batch(entry("SYN-T", source))), source);
        }
        assertThrows(BadRequestException.class, () -> service.importBatch(batch(entry("SYN-T", sourceAsArray))));
        Api.mutation().body(batch(entry("SYN-T", levelAsText))).post("/api/corpus/importacao").then().statusCode(400);
        assertEquals(0, TestDatabase.count(dataSource, "SELECT count(*) FROM alert"));
    }

    @Test
    void externalIdJaIngeridoPeloPollingCitaAOrigemDiferente() {
        TestDatabase.execute(dataSource, """
                INSERT INTO alert (id, external_id, origin, content_sha256, rule_id, level, description, agent_id,
                                   occurred_at, received_at, payload, payload_raw)
                VALUES (gen_random_uuid(), '1758362400.1001', 'WAZUH', '%s', '5712', 10, 'x', '001', now(), now(),
                        '{}'::jsonb, '{}')
                """.formatted("b".repeat(64)));

        ClientErrorException error = assertThrows(ClientErrorException.class,
                () -> service.importBatch(batch(entry("SYN-01", SOURCE_1))));

        assertEquals(409, error.getResponse().getStatus());
        assertTrue(error.getMessage().contains("origem WAZUH"), error.getMessage());
    }

    @Test
    void endpointDeImportacaoResponde201E409() {
        Api.mutation()
                .body(batch(entry("SYN-01", SOURCE_1)))
                .post("/api/corpus/importacao").then().statusCode(201);
        Api.mutation()
                .body(batch(entry("SYN-01", SOURCE_1.replace("root", "admin"))))
                .post("/api/corpus/importacao").then().statusCode(409);
    }

    static String entry(String scenarioId, String source) {
        return "{\"scenarioId\":\"" + scenarioId + "\",\"source\":" + source + "}";
    }

    static byte[] batch(String... entries) {
        return ("{\"alerts\":[" + String.join(",", entries) + "]}").getBytes(StandardCharsets.UTF_8);
    }

    private static String sha256(String text) {
        return FrozenManifestVerifier.sha256(text.getBytes(StandardCharsets.UTF_8));
    }
}
