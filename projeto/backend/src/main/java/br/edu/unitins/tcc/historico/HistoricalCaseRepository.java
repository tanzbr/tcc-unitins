package br.edu.unitins.tcc.historico;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/**
 * Persistência do conjunto histórico fixo. A coluna {@code embedding vector(768)} é acessada por
 * SQL nativo; a busca usa {@code <=>} com desempate por id, como no instrumento anterior.
 */
@ApplicationScoped
public class HistoricalCaseRepository {

    private final EntityManager entityManager;

    @Inject
    public HistoricalCaseRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Optional<HistoricalImportEntity> findImport(String version) {
        return Optional.ofNullable(entityManager.find(HistoricalImportEntity.class, version));
    }

    public Optional<HistoricalImportEntity> activeImport() {
        return entityManager.createQuery("from HistoricalImportEntity where active = true", HistoricalImportEntity.class)
                .getResultStream().findFirst();
    }

    public Optional<HistoricalImportEntity> findImportForUpdate(String version) {
        return Optional.ofNullable(
                entityManager.find(HistoricalImportEntity.class, version, LockModeType.PESSIMISTIC_WRITE));
    }

    public void deactivateAll() {
        entityManager.createQuery("update HistoricalImportEntity set active = false where active = true")
                .executeUpdate();
    }

    public void persistImport(HistoricalImportEntity entity) {
        entityManager.persist(entity);
        entityManager.flush();
    }

    public long countCases(String version) {
        return ((Number) entityManager.createNativeQuery(
                "SELECT count(*) FROM historical_case WHERE import_version = ?1")
                .setParameter(1, version)
                .getSingleResult()).longValue();
    }

    public void insertCase(
            String version, HistoricalFileDto.Case item, Instant occurredAt, String canonicalSha256,
            float[] embedding, int inputVersion, String modelName) {
        validate(embedding);
        entityManager.createNativeQuery("""
                INSERT INTO historical_case (
                    id, import_version, rule_id, level, description, agent_id, payload, factual_summary,
                    previous_action, previous_decision, occurred_at, canonical_sha256, embedding,
                    input_version, model_name)
                VALUES (?1, ?2, ?3, ?4, ?5, ?6, CAST(?7 AS jsonb), ?8, ?9, ?10, ?11, ?12,
                        CAST(?13 AS vector), ?14, ?15)
                """)
                .setParameter(1, item.id())
                .setParameter(2, version)
                .setParameter(3, item.ruleId())
                .setParameter(4, item.level())
                .setParameter(5, item.description())
                .setParameter(6, item.agentId())
                .setParameter(7, new JsonObject(item.payload()).encode())
                .setParameter(8, item.factualSummary())
                .setParameter(9, item.previousAction())
                .setParameter(10, item.previousDecision())
                .setParameter(11, occurredAt)
                .setParameter(12, canonicalSha256)
                .setParameter(13, literal(embedding))
                .setParameter(14, inputVersion)
                .setParameter(15, modelName)
                .executeUpdate();
    }

    /** Top-k da versão ativa, filtrado por modelo de embedding e versão da entrada. */
    public List<HistoricalCase> nearest(float[] query, int topK, String modelName, int inputVersion) {
        validate(query);
        if (topK <= 0) {
            throw new IllegalArgumentException("O limite da busca vetorial deve ser positivo");
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT c.id,
                       1 - (c.embedding <=> CAST(?1 AS vector)) AS score,
                       c.factual_summary,
                       c.previous_action,
                       c.previous_decision,
                       c.occurred_at
                FROM historical_case c
                JOIN historical_import i ON i.version = c.import_version
                WHERE i.active
                  AND c.model_name = ?2
                  AND c.input_version = ?3
                ORDER BY c.embedding <=> CAST(?1 AS vector), c.id
                LIMIT ?4
                """)
                .setParameter(1, literal(query))
                .setParameter(2, modelName)
                .setParameter(3, inputVersion)
                .setParameter(4, topK)
                .getResultList();
        return rows.stream()
                .map(row -> new HistoricalCase(
                        (UUID) row[0],
                        ((Number) row[1]).doubleValue(),
                        (String) row[2],
                        (String) row[3],
                        (String) row[4],
                        instant(row[5])))
                .toList();
    }

    private static Instant instant(Object value) {
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        throw new IllegalStateException("Timestamp histórico inválido");
    }

    private static void validate(float[] vector) {
        if (vector == null || vector.length != 768) {
            throw new IllegalArgumentException("O vetor deve conter exatamente 768 dimensões");
        }
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("O vetor contém valor não finito");
            }
        }
    }

    private static String literal(float[] vector) {
        StringBuilder literal = new StringBuilder(vector.length * 8).append('[');
        for (int index = 0; index < vector.length; index++) {
            if (index > 0) {
                literal.append(',');
            }
            literal.append(String.format(Locale.ROOT, "%s", vector[index]));
        }
        return literal.append(']').toString();
    }
}
