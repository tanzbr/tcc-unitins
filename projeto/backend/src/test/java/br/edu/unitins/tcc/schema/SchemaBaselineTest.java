package br.edu.unitins.tcc.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
class SchemaBaselineTest {

    @Inject
    DataSource dataSource;

    @Test
    void baselineConsolidadaMigraV1V2AvaliacaoV3SemEstadoDoAlertaV4ESemReavaliacaoV5EMetadadosV6() throws SQLException {
        assertEquals(List.of("1", "2", "3", "4", "5", "6"), strings(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank"));
        assertEquals(List.of(), strings("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'alert' AND column_name = 'state'
                """));
        assertEquals(List.of(), strings("""
                SELECT table_name || '.' || column_name FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND (column_name IN ('round', 'recheck', 'recheck_seed'))
                  AND table_name IN ('evaluation_campaign', 'evaluation_case', 'judgment', 'judgment_revision')
                """));
    }

    @Test
    void tabelasOperacionaisRemovidasNaoExistem() throws SQLException {
        assertEquals(List.of(), strings("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('app_user', 'audit_record', 'action_execution', 'alert_embedding',
                                     'embedding_dispatch_outbox', 'runtime_configuration_revision',
                                     'technical_event')
                """));
    }

    @Test
    void catalogoTemCincoAcoesAtivasComComandoCorrigido() throws SQLException {
        assertEquals(List.of(
                "bloquear-ip-firewall", "desabilitar-conta", "forcar-scan-integridade",
                "isolar-agente-quarentena", "notificar-analistas"),
                strings("SELECT slug FROM catalog_action WHERE active ORDER BY slug"));
        assertEquals(List.of("disable-account0"), strings(
                "SELECT execution_config->>'command' FROM catalog_action WHERE slug = 'desabilitar-conta'"));
    }

    @Test
    void rejeicaoSemJustificativaViolaConstraint() throws SQLException {
        UUID alertId = insertAlert();
        UUID recommendationId = insertRecommendation(alertId, "ao-vivo");

        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO decision (id, recommendation_id, outcome, justification, operator, created_at)
                VALUES ('%s', '%s', 'REJEITADA', '   ', 'pesquisador', now())
                """.formatted(UUID.randomUUID(), recommendationId)));
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO decision (id, recommendation_id, outcome, operator, created_at)
                VALUES ('%s', '%s', 'AJUSTADA', 'pesquisador', now())
                """.formatted(UUID.randomUUID(), recommendationId)));
    }

    @Test
    void recomendacaoDuplicadaNaMesmaRodadaViolaConstraint() throws SQLException {
        UUID alertId = insertAlert();
        insertRecommendation(alertId, "principal-42");
        insertRecommendation(alertId, "suplementar-43");

        assertThrows(SQLException.class, () -> insertRecommendation(alertId, "principal-42"));
    }

    private UUID insertAlert() throws SQLException {
        UUID id = UUID.randomUUID();
        execute("""
                INSERT INTO alert (id, external_id, origin, scenario_id, content_sha256, rule_id, level,
                                   description, agent_id, occurred_at, received_at, payload, payload_raw)
                VALUES ('%s', '%s', 'CORPUS', NULL, '%s', '5712', 10, 'teste', '001', now(), now(),
                        '{}'::jsonb, '{}')
                """.formatted(id, "schema-" + id, "a".repeat(64)));
        return id;
    }

    private UUID insertRecommendation(UUID alertId, String runLabel) throws SQLException {
        UUID id = UUID.randomUUID();
        execute("""
                INSERT INTO recommendation (id, alert_id, run_label, seed, state, created_at)
                VALUES ('%s', '%s', '%s', 42, 'GERANDO', now())
                """.formatted(id, alertId, runLabel));
        return id;
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private List<String> strings(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            List<String> values = new ArrayList<>();
            while (result.next()) {
                values.add(result.getString(1));
            }
            return values;
        }
    }
}
