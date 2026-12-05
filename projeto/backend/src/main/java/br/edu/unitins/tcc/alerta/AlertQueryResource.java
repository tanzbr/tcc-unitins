package br.edu.unitins.tcc.alerta;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import br.edu.unitins.tcc.decisao.DecisionRepository;
import br.edu.unitins.tcc.decisao.DecisionView;
import br.edu.unitins.tcc.recomendacao.RecommendationEntity;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.PersistentJson;
import br.edu.unitins.tcc.shared.RecommendationState;
import io.quarkus.panache.common.Page;
import io.quarkus.panache.common.Sort;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

/**
 * Consulta de alertas com DTOs de allowlist. O conteúdo externo (payload, resposta bruta) volta
 * como dado JSON e a interface o renderiza como texto. O alerta não tem estado próprio: a lista mostra
 * o estado da recomendação em cada rodada, e o filtro {@code estado} seleciona alertas com alguma
 * recomendação naquele estado.
 */
@Path("/api/alertas")
@Produces(MediaType.APPLICATION_JSON)
public class AlertQueryResource {

    private static final int MAX_PAGE_SIZE = 100;

    @Inject
    AlertRepository alerts;

    @Inject
    RecommendationRepository recommendations;

    @Inject
    DecisionRepository decisions;

    @GET
    public AlertPage list(
            @QueryParam("estado") String state,
            @QueryParam("origem") String origin,
            @QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Paginação inválida");
        }
        StringBuilder query = new StringBuilder("1 = 1");
        Map<String, Object> parameters = new HashMap<>();
        if (state != null && !state.isBlank()) {
            query.append(" and id in (select r.alertId from RecommendationEntity r where r.state = :state)");
            parameters.put("state", parse(RecommendationState.class, state));
        }
        if (origin != null && !origin.isBlank()) {
            query.append(" and origin = :origin");
            parameters.put("origin", parse(AlertOrigin.class, origin));
        }
        var found = alerts.find(query.toString(), Sort.descending("receivedAt").and("id"), parameters);
        long total = found.count();
        List<AlertEntity> items = found.page(Page.of(page, size)).list();
        Map<UUID, List<RunState>> runs = runStates(items);
        return new AlertPage(items.stream()
                .map(alert -> AlertSummary.of(alert, runs.getOrDefault(alert.getId(), List.of())))
                .toList(), total, page, size);
    }

    @GET
    @Path("/{id}")
    public AlertDetail get(@PathParam("id") UUID id) {
        AlertEntity alert = alerts.findById(id);
        if (alert == null) {
            throw new NotFoundException("Alerta não encontrado");
        }
        List<RecommendationView> views = new ArrayList<>();
        for (RecommendationEntity recommendation : recommendations.listByAlert(id)) {
            DecisionView decision = decisions.findByRecommendationId(recommendation.getId())
                    .map(DecisionView::of)
                    .orElse(null);
            views.add(RecommendationView.of(recommendation, decision));
        }
        return new AlertDetail(alert.getId(), alert.getExternalId(), alert.getOrigin().name(), alert.getScenarioId(),
                alert.getRuleId(), alert.getLevel(), alert.getDescription(), alert.getAgentId(),
                alert.getOccurredAt(), alert.getReceivedAt(), PersistentJson.toMap(alert.getPayload()), views);
    }

    private Map<UUID, List<RunState>> runStates(List<AlertEntity> items) {
        Map<UUID, List<RunState>> runs = new HashMap<>();
        if (items.isEmpty()) {
            return runs;
        }
        List<UUID> ids = items.stream().map(AlertEntity::getId).toList();
        recommendations.getEntityManager()
                .createQuery("""
                        select r.alertId, r.runLabel, r.state from RecommendationEntity r
                        where r.alertId in :ids order by r.runLabel
                        """, Object[].class)
                .setParameter("ids", ids)
                .getResultList()
                .forEach(row -> runs.computeIfAbsent((UUID) row[0], key -> new ArrayList<>())
                        .add(new RunState((String) row[1], ((RecommendationState) row[2]).name())));
        return runs;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Filtro inválido: " + value);
        }
    }

    public record AlertPage(List<AlertSummary> items, long total, int page, int size) {
    }

    /** Estado da recomendação do alerta numa rodada. */
    public record RunState(String runLabel, String state) {
    }

    public record AlertSummary(
            UUID id, String externalId, String origin, String scenarioId, String ruleId, int level,
            String description, String agentId, Instant occurredAt, Instant receivedAt, List<RunState> runs) {

        static AlertSummary of(AlertEntity alert, List<RunState> runs) {
            return new AlertSummary(alert.getId(), alert.getExternalId(), alert.getOrigin().name(),
                    alert.getScenarioId(), alert.getRuleId(), alert.getLevel(), alert.getDescription(),
                    alert.getAgentId(), alert.getOccurredAt(), alert.getReceivedAt(), runs);
        }
    }

    public record AlertDetail(
            UUID id, String externalId, String origin, String scenarioId, String ruleId, int level,
            String description, String agentId, Instant occurredAt, Instant receivedAt,
            Map<String, Object> payload, List<RecommendationView> recommendations) {
    }

    public record RecommendationView(
            UUID id, String runLabel, long seed, String state, String type, String classification, String summary,
            String rationale, String actionSlug, Map<String, Object> parameters, List<String> historicalCaseIds,
            Map<String, Object> retrievedContext, String rawResponse, String llmModel, String promptVersion,
            String promptSha256, Map<String, Object> modelOptions, String errorCode, String configFingerprint,
            Instant createdAt, Instant finishedAt, DecisionView decision) {

        static RecommendationView of(RecommendationEntity entity, DecisionView decision) {
            return new RecommendationView(entity.getId(), entity.getRunLabel(), entity.getSeed(),
                    entity.getState().name(), entity.getType() == null ? null : entity.getType().name(),
                    entity.getClassification(), entity.getSummary(), entity.getRationale(), entity.getActionSlug(),
                    PersistentJson.toMap(entity.getParameters()), entity.getHistoricalCaseIds(),
                    PersistentJson.toMap(entity.getRetrievedContext()), entity.getRawResponse(), entity.getLlmModel(),
                    entity.getPromptVersion(), entity.getPromptSha256(), PersistentJson.toMap(entity.getModelOptions()),
                    entity.getErrorCode(), entity.getConfigFingerprint(), entity.getCreatedAt(),
                    entity.getFinishedAt(), decision);
        }
    }
}
