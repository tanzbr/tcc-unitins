package br.edu.unitins.tcc.recomendacao;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jboss.logging.Logger;

import br.edu.unitins.tcc.integrations.ollama.OllamaReadiness;
import br.edu.unitins.tcc.shared.ClockPort;
import br.edu.unitins.tcc.shared.GenerationErrorCode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.JsonArray;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

/**
 * Rodadas da campanha: pré-verificação (Ollama, modelos e histórico ativo), execução em lote na
 * thread de geração com parada na primeira falha de infraestrutura e reabertura dessas falhas
 * ({@link GenerationErrorCode#INFRASTRUCTURE}).
 */
@ApplicationScoped
public class RunService {

    /** Rótulos aceitos pela API; {@code ao-vivo} é interno ao polling. */
    public static final Set<String> CAMPAIGN_RUNS = Set.of("principal-42", "suplementar-43", "suplementar-44");
    private static final Logger LOG = Logger.getLogger(RunService.class);

    @Inject
    EntityManager entityManager;

    @Inject
    GenerationExecutor executor;

    @Inject
    GenerateRecommendationUseCase useCase;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    OllamaReadiness readiness;

    @Inject
    GenerationSettings settings;

    @Inject
    ClockPort clock;

    public record Reopening(String runLabel, int reabertas, List<String> ids) {
    }

    public List<String> problems() {
        List<String> problems = new ArrayList<>(readiness.problems(settings));
        Number active = (Number) entityManager.createNativeQuery(
                "SELECT count(*) FROM historical_import WHERE active").getSingleResult();
        if (active.longValue() == 0) {
            problems.add("Não há conjunto histórico ativo: importe o histórico antes da rodada");
        }
        return problems;
    }

    /** Enfileira a rodada como um lote serial que para na primeira falha de infraestrutura. */
    public void start(String runLabel) {
        List<UUID> pending = pendingAlerts(runLabel);
        executor.execute(() -> {
            for (UUID alertId : pending) {
                UUID recommendationId = useCase.generate(alertId, runLabel);
                String errorCode = QuarkusTransaction.requiringNew().call(
                        () -> recommendations.findById(recommendationId).getErrorCode());
                if (GenerationErrorCode.infrastructure(errorCode)) {
                    LOG.warnf("Rodada %s interrompida por %s; os alertas restantes ficam pendentes", runLabel, errorCode);
                    return;
                }
            }
        });
    }

    public Reopening reopen(String runLabel) {
        return QuarkusTransaction.requiringNew().call(() -> {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(CAST(?1 AS text), 0))")
                    .setParameter(1, "run:" + runLabel).getResultList();
            Number referenced = (Number) entityManager.createNativeQuery("""
                    SELECT (SELECT count(*) FROM evaluation_campaign WHERE primary_run_label = ?1)
                         + (SELECT count(*) FROM evaluation_case WHERE supplementary @> CAST(?2 AS jsonb))
                    """).setParameter(1, runLabel)
                    .setParameter(2, "[{\"runLabel\":\"" + runLabel + "\"}]")
                    .getSingleResult();
            if (referenced.longValue() > 0) {
                throw new ClientErrorException(
                        "A rodada " + runLabel + " já é referenciada por uma campanha e não pode ser reaberta",
                        Response.Status.CONFLICT);
            }
            @SuppressWarnings("unchecked")
            List<UUID> ids = entityManager.createNativeQuery("""
                    SELECT id FROM recommendation
                    WHERE run_label = ?1 AND state = 'ERRO_GERACAO' AND raw_response IS NULL
                      AND error_code = ANY(CAST(?2 AS text[]))
                    ORDER BY id
                    """, UUID.class).setParameter(1, runLabel)
                    .setParameter(2, GenerationErrorCode.INFRASTRUCTURE.toArray(String[]::new)).getResultList();
            if (!ids.isEmpty()) {
                entityManager.createNativeQuery("DELETE FROM recommendation WHERE id = ANY(CAST(?1 AS uuid[]))")
                        .setParameter(1, ids.stream().map(UUID::toString).toArray(String[]::new))
                        .executeUpdate();
            }
            List<String> idTexts = ids.stream().map(UUID::toString).toList();
            Instant now = clock.now();
            entityManager.createNativeQuery("""
                    INSERT INTO run_reopening (id, run_label, quantity, recommendation_ids, reopened_at)
                    VALUES (?1, ?2, ?3, CAST(?4 AS jsonb), ?5)
                    """).setParameter(1, UUID.randomUUID()).setParameter(2, runLabel).setParameter(3, ids.size())
                    .setParameter(4, new JsonArray(new ArrayList<>(idTexts)).encode()).setParameter(5, now)
                    .executeUpdate();
            return new Reopening(runLabel, ids.size(), idTexts);
        });
    }

    @SuppressWarnings("unchecked")
    List<UUID> pendingAlerts(String runLabel) {
        return entityManager.createNativeQuery("""
                SELECT a.id FROM alert a
                WHERE a.origin = 'CORPUS'
                  AND NOT EXISTS (SELECT 1 FROM recommendation r WHERE r.alert_id = a.id AND r.run_label = ?1)
                ORDER BY a.scenario_id, a.id
                """, UUID.class).setParameter(1, runLabel).getResultList();
    }
}
