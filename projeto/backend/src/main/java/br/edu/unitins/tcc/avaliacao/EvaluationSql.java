package br.edu.unitins.tcc.avaliacao;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;

/**
 * Utilitários de SQL nativo para as tabelas de avaliação (chaves compostas e jsonb). As consultas
 * devolvem {@link Tuple} e as colunas são lidas pelo nome ou alias do SELECT, nunca pela posição.
 */
final class EvaluationSql {

    private EvaluationSql() {
    }

    static Query query(EntityManager entityManager, String sql, Object... parameters) {
        return bind(entityManager.createNativeQuery(sql), parameters);
    }

    @SuppressWarnings("unchecked")
    static List<Tuple> rows(EntityManager entityManager, String sql, Object... parameters) {
        return bind(entityManager.createNativeQuery(sql, Tuple.class), parameters).getResultList();
    }

    static int update(EntityManager entityManager, String sql, Object... parameters) {
        return query(entityManager, sql, parameters).executeUpdate();
    }

    private static Query bind(Query query, Object... parameters) {
        for (int index = 0; index < parameters.length; index++) {
            query.setParameter(index + 1, parameters[index]);
        }
        return query;
    }

    static String text(Tuple row, String column) {
        return text(row.get(column));
    }

    static int integer(Tuple row, String column) {
        return integer(row.get(column));
    }

    static long longValue(Tuple row, String column) {
        return longValue(row.get(column));
    }

    static Instant instant(Tuple row, String column) {
        return instant(row.get(column));
    }

    static Instant instant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime offset) {
            return offset.toInstant();
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        throw new IllegalStateException("Timestamp inválido: " + value.getClass());
    }

    static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    static int integer(Object value) {
        return ((Number) value).intValue();
    }

    static long longValue(Object value) {
        return ((Number) value).longValue();
    }
}
