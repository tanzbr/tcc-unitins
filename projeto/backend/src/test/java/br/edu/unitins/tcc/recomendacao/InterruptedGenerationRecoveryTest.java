package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.support.OllamaStub;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
class InterruptedGenerationRecoveryTest {

    @Inject
    InterruptedGenerationRecovery recovery;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
    }

    @Test
    void recomendacaoPresaEmGerandoViraErroInterrompidoSemNovaChamadaAoModelo() {
        UUID alertId = UUID.randomUUID();
        UUID stuck = UUID.randomUUID();
        UUID finished = UUID.randomUUID();
        TestDatabase.execute(dataSource, """
                INSERT INTO alert (id, external_id, origin, scenario_id, content_sha256, rule_id, level, description,
                                   agent_id, occurred_at, received_at, payload, payload_raw)
                VALUES ('%s', 'interrompido-1', 'CORPUS', 'SYN-90', '%s', '5710', 5, 'teste', '001',
                        now(), now(), '{}'::jsonb, '{}')
                """.formatted(alertId, "a".repeat(64)));
        TestDatabase.execute(dataSource, """
                INSERT INTO recommendation (id, alert_id, run_label, seed, state, created_at)
                VALUES ('%s', '%s', 'principal-42', 42, 'GERANDO', now()),
                       ('%s', '%s', 'suplementar-43', 43, 'INFORMATIVO', now())
                """.formatted(stuck, alertId, finished, alertId));

        recovery.recover();

        assertEquals(List.of("ERRO_GERACAO|INTERROMPIDO|true"), TestDatabase.strings(dataSource,
                "SELECT state || '|' || error_code || '|' || (finished_at IS NOT NULL) FROM recommendation WHERE id = '"
                        + stuck + "'"));
        assertEquals(List.of("INFORMATIVO"), TestDatabase.strings(dataSource,
                "SELECT state FROM recommendation WHERE id = '" + finished + "'"));
        assertEquals(List.of(), OllamaStub.requests());
        assertEquals(1, TestDatabase.count(dataSource, "SELECT count(*) FROM recommendation WHERE alert_id = '"
                + alertId + "' AND run_label = 'principal-42'"));
    }
}
