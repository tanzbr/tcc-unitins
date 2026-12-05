package br.edu.unitins.tcc.support;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

/** Limpeza e consultas diretas para testes de integração que compartilham o mesmo banco. */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static void cleanOperational(DataSource dataSource) {
        execute(dataSource, "DELETE FROM evaluation_export");
        execute(dataSource, "DELETE FROM judgment_revision");
        execute(dataSource, "DELETE FROM judgment");
        execute(dataSource, "DELETE FROM evaluation_case");
        execute(dataSource, "DELETE FROM evaluation_campaign");
        execute(dataSource, "DELETE FROM run_reopening");
        execute(dataSource, "DELETE FROM decision");
        execute(dataSource, "DELETE FROM recommendation");
        execute(dataSource, "DELETE FROM alert");
        execute(dataSource, "DELETE FROM corpus_import");
        execute(dataSource, "UPDATE alert_poll_cursor SET cursor_at = '1970-01-01T00:00:00Z'");
    }

    public static void execute(DataSource dataSource, String sql) {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public static long count(DataSource dataSource, String sql) {
        return Long.parseLong(strings(dataSource, sql).getFirst());
    }

    public static List<String> strings(DataSource dataSource, String sql) {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            List<String> values = new ArrayList<>();
            while (result.next()) {
                values.add(result.getString(1));
            }
            return values;
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
