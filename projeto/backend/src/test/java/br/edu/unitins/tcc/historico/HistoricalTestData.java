package br.edu.unitins.tcc.historico;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.sql.DataSource;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

/** Arquivos históricos fictícios e limpeza das tabelas para os testes. */
final class HistoricalTestData {

    private HistoricalTestData() {
    }

    static JsonObject historicalCase(
            String id, String ruleId, int level, String description, String summary,
            String action, String decision) {
        return new JsonObject()
                .put("id", id)
                .put("ruleId", ruleId)
                .put("level", level)
                .put("description", description)
                .put("agentId", "001")
                .put("payload", new JsonObject().put("data", new JsonObject().put("srcip", "203.0.113.9")))
                .put("factualSummary", summary)
                .put("previousAction", action)
                .put("previousDecision", decision)
                .put("occurredAt", "2026-08-01T12:00:00Z");
    }

    static byte[] file(String version, List<JsonObject> cases) {
        return new JsonObject().put("version", version).put("cases", new JsonArray(List.copyOf(cases)))
                .encode().getBytes(StandardCharsets.UTF_8);
    }

    static byte[] threeCases(String version) {
        return file(version, List.of(
                historicalCase("30000000-0000-4000-8000-000000000001", "5712", 10,
                        "sshd: brute force", "Força bruta SSH; IP bloqueado.", "bloquear-ip-firewall", "APROVADA"),
                historicalCase("30000000-0000-4000-8000-000000000002", "31151", 10,
                        "Web 400 errors", "Varredura web; bloqueio rejeitado.", "bloquear-ip-firewall", "REJEITADA"),
                historicalCase("30000000-0000-4000-8000-000000000003", "5710", 5,
                        "sshd: invalid user", "Usuário inexistente; informativo.", null, null)));
    }

    static void clean(DataSource dataSource) {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute("DELETE FROM historical_case");
            statement.execute("DELETE FROM historical_import");
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static long count(DataSource dataSource, String sql) {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
