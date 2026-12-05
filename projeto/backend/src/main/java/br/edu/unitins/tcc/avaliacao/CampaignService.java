package br.edu.unitins.tcc.avaliacao;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import br.edu.unitins.tcc.shared.ClockPort;
import br.edu.unitins.tcc.shared.GenerationErrorCode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

/**
 * Cria e consulta campanhas de avaliação a partir do banco: congela os alertas {@code CORPUS} com
 * recomendação na rodada principal, as fichas e a ordem dos casos.
 */
@ApplicationScoped
public class CampaignService {

    static final Map<String, Integer> OFFICIAL_GROUPS = Map.of(
            "MALICIOSO", 21, "BENIGNO", 6, "AMBIGUO", 3, "ADVERSARIAL", 3);
    static final int OFFICIAL_TOTAL = 33;
    static final List<String> SUPPLEMENTARY_RUNS = List.of("suplementar-43", "suplementar-44");
    private static final String IDENTIFIER = "[A-Za-z0-9._-]{1,64}";

    @Inject
    EntityManager entityManager;

    @Inject
    ClockPort clock;

    public record CampaignRequest(
            String campaignId, String protocolVersion, String primaryRunLabel, Long orderSeed, Boolean pilot) {
    }

    public record Progress(int total, int notStarted, int draft, int completed) {
    }

    public record CaseSummary(
            String scenarioId, int position, String family, String group, String state, String technicalStatus) {
    }

    public record CampaignView(
            String campaignId, String protocolVersion, String primaryRunLabel, long orderSeed, boolean pilot,
            Instant createdAt, Progress progress, List<CaseSummary> cases) {
    }

    public CampaignView create(CampaignRequest request) {
        validate(request);
        boolean created = QuarkusTransaction.requiringNew().call(() -> createInTransaction(request));
        CampaignView view = view(request.campaignId());
        if (!created && !sameParameters(view, request)) {
            throw new ClientErrorException(
                    "A campanha " + request.campaignId() + " já existe com outros parâmetros", Response.Status.CONFLICT);
        }
        return view;
    }

    private boolean createInTransaction(CampaignRequest request) {
        EvaluationSql.query(entityManager, "SELECT pg_advisory_xact_lock(hashtextextended(CAST(?1 AS text), 0))",
                "evaluation_campaign:" + request.campaignId()).getResultList();
        if (!EvaluationSql.rows(entityManager, "SELECT id FROM evaluation_campaign WHERE id = ?1",
                request.campaignId()).isEmpty()) {
            return false;
        }
        List<Tuple> rows = EvaluationSql.rows(entityManager, """
                SELECT a.scenario_id, a.id AS alert_id, r.id AS recommendation_id, r.state, r.error_code,
                       a.content_sha256, r.prompt_sha256, s.version AS sheet_version, s.family, s.group_name,
                       s.sha256 AS sheet_sha256, r.historical_version, r.historical_sha256
                FROM alert a
                JOIN recommendation r ON r.alert_id = a.id AND r.run_label = ?1
                LEFT JOIN LATERAL (
                    SELECT version, family, group_name, sha256 FROM reference_sheet
                    WHERE scenario_id = a.scenario_id ORDER BY imported_at DESC, version DESC LIMIT 1
                ) s ON true
                WHERE a.origin = 'CORPUS'
                ORDER BY a.scenario_id
                """, request.primaryRunLabel());
        if (rows.isEmpty()) {
            throw unprocessable("Nenhum alerta CORPUS tem recomendação na rodada " + request.primaryRunLabel());
        }
        List<String> missing = new ArrayList<>();
        List<String> generating = new ArrayList<>();
        List<String> infrastructure = new ArrayList<>();
        for (Tuple row : rows) {
            String scenarioId = EvaluationSql.text(row, "scenario_id");
            if (row.get("sheet_version") == null) {
                missing.add(scenarioId);
            }
            if ("GERANDO".equals(EvaluationSql.text(row, "state"))) {
                generating.add(scenarioId);
            }
            if (GenerationErrorCode.infrastructure(EvaluationSql.text(row, "error_code"))) {
                infrastructure.add(scenarioId);
            }
        }
        if (!missing.isEmpty()) {
            throw unprocessable("Cenários sem ficha de referência: " + String.join(", ", missing));
        }
        if (!generating.isEmpty()) {
            throw unprocessable("Recomendações ainda em geração: " + String.join(", ", generating));
        }
        if (!Boolean.TRUE.equals(request.pilot())) {
            if (!infrastructure.isEmpty()) {
                throw unprocessable("A campanha oficial não aceita falhas de infraestrutura em "
                        + request.primaryRunLabel() + " (reabra a rodada e gere de novo): "
                        + String.join(", ", infrastructure));
            }
            validateDistribution(rows);
            validateSupplementary(rows);
        }

        List<String> scenarios = new ArrayList<>(rows.stream().map(row -> EvaluationSql.text(row, "scenario_id")).toList());
        List<String> ordered = new ArrayList<>(scenarios);
        Collections.shuffle(ordered, new Random(request.orderSeed()));
        Map<String, Tuple> byScenario = new HashMap<>();
        rows.forEach(row -> byScenario.put(EvaluationSql.text(row, "scenario_id"), row));

        Instant now = clock.now();
        JsonArray manifestCases = new JsonArray();
        Map<String, String> historicals = new TreeMap<>();
        List<CaseRow> caseRows = new ArrayList<>();
        for (int index = 0; index < ordered.size(); index++) {
            String scenarioId = ordered.get(index);
            Tuple row = byScenario.get(scenarioId);
            JsonArray supplementary = supplementary((UUID) row.get("alert_id"), request.primaryRunLabel());
            caseRows.add(new CaseRow(scenarioId, index + 1, row, supplementary));
            manifestCases.add(new JsonObject()
                    .put("scenarioId", scenarioId)
                    .put("position", index + 1)
                    .put("family", EvaluationSql.text(row, "family"))
                    .put("group", EvaluationSql.text(row, "group_name"))
                    .put("alertId", EvaluationSql.text(row, "alert_id"))
                    .put("primaryRecommendationId", EvaluationSql.text(row, "recommendation_id"))
                    .put("supplementary", supplementary)
                    .put("sheetVersion", EvaluationSql.text(row, "sheet_version"))
                    .put("alertSha256", EvaluationSql.text(row, "content_sha256"))
                    .put("promptSha256", EvaluationSql.text(row, "prompt_sha256"))
                    .put("sheetSha256", EvaluationSql.text(row, "sheet_sha256"))
                    .put("historicalVersion", EvaluationSql.text(row, "historical_version"))
                    .put("historicalSha256", EvaluationSql.text(row, "historical_sha256")));
            if (row.get("historical_version") != null) {
                historicals.put(EvaluationSql.text(row, "historical_version"), EvaluationSql.text(row, "historical_sha256"));
            }
        }
        JsonArray historicos = new JsonArray();
        historicals.forEach((version, sha) -> historicos.add(new JsonObject().put("version", version).put("sha256", sha)));
        JsonObject manifest = new JsonObject()
                .put("schemaVersion", 1)
                .put("campaignId", request.campaignId())
                .put("protocolVersion", request.protocolVersion())
                .put("primaryRunLabel", request.primaryRunLabel())
                .put("orderSeed", request.orderSeed())
                .put("pilot", Boolean.TRUE.equals(request.pilot()))
                .put("createdAt", now.toString())
                .put("historicos", historicos)
                .put("cases", manifestCases);
        EvaluationSql.update(entityManager, """
                INSERT INTO evaluation_campaign (id, protocol_version, primary_run_label, order_seed, pilot, created_at,
                                                 manifest)
                VALUES (?1, ?2, ?3, ?4, ?5, ?6, CAST(?7 AS jsonb))
                """, request.campaignId(), request.protocolVersion(), request.primaryRunLabel(), request.orderSeed(),
                Boolean.TRUE.equals(request.pilot()), now, manifest.encode());
        for (CaseRow caseRow : caseRows) {
            Tuple row = caseRow.row();
            EvaluationSql.update(entityManager, """
                    INSERT INTO evaluation_case (campaign_id, scenario_id, position, alert_id, primary_recommendation_id,
                                                 supplementary, sheet_version, alert_sha256, prompt_sha256, sheet_sha256)
                    VALUES (?1, ?2, ?3, ?4, ?5, CAST(?6 AS jsonb), ?7, ?8, ?9, ?10)
                    """, request.campaignId(), caseRow.scenarioId(), caseRow.position(), row.get("alert_id"),
                    row.get("recommendation_id"), caseRow.supplementary().toString(),
                    EvaluationSql.text(row, "sheet_version"), EvaluationSql.text(row, "content_sha256"),
                    EvaluationSql.text(row, "prompt_sha256"), EvaluationSql.text(row, "sheet_sha256"));
            EvaluationSql.update(entityManager, """
                    INSERT INTO judgment (campaign_id, scenario_id, state, revision, active_seconds)
                    VALUES (?1, ?2, 'NOT_STARTED', 0, 0)
                    """, request.campaignId(), caseRow.scenarioId());
        }
        return true;
    }

    private record CaseRow(String scenarioId, int position, Tuple row, JsonArray supplementary) {
    }

    public List<CampaignView> list() {
        List<Tuple> ids = EvaluationSql.rows(entityManager,
                "SELECT id FROM evaluation_campaign ORDER BY created_at DESC, id");
        return ids.stream().map(row -> view(EvaluationSql.text(row, "id"))).toList();
    }

    public CampaignView view(String campaignId) {
        List<Tuple> campaign = EvaluationSql.rows(entityManager, """
                SELECT protocol_version, primary_run_label, order_seed, pilot, created_at
                FROM evaluation_campaign WHERE id = ?1
                """, campaignId);
        if (campaign.isEmpty()) {
            throw new NotFoundException("Campanha não encontrada");
        }
        Tuple head = campaign.getFirst();
        List<Tuple> rows = EvaluationSql.rows(entityManager, """
                SELECT c.scenario_id, c.position, s.family, s.group_name, j.state, r.state AS recommendation_state,
                       r.error_code
                FROM evaluation_case c
                JOIN reference_sheet s ON s.scenario_id = c.scenario_id AND s.version = c.sheet_version
                JOIN recommendation r ON r.id = c.primary_recommendation_id
                JOIN judgment j ON j.campaign_id = c.campaign_id AND j.scenario_id = c.scenario_id
                WHERE c.campaign_id = ?1
                ORDER BY c.position
                """, campaignId);
        List<CaseSummary> cases = new ArrayList<>();
        for (Tuple row : rows) {
            cases.add(new CaseSummary(EvaluationSql.text(row, "scenario_id"), EvaluationSql.integer(row, "position"),
                    EvaluationSql.text(row, "family"), EvaluationSql.text(row, "group_name"), EvaluationSql.text(row, "state"),
                    TechnicalStatus.of(EvaluationSql.text(row, "recommendation_state"), EvaluationSql.text(row, "error_code"))));
        }
        return new CampaignView(campaignId, EvaluationSql.text(head, "protocol_version"),
                EvaluationSql.text(head, "primary_run_label"), EvaluationSql.longValue(head, "order_seed"),
                Boolean.TRUE.equals(head.get("pilot")), EvaluationSql.instant(head, "created_at"),
                progress(cases.stream().map(CaseSummary::state).toList()), cases);
    }

    private JsonArray supplementary(UUID alertId, String primaryRunLabel) {
        JsonArray values = new JsonArray();
        EvaluationSql.rows(entityManager, """
                SELECT id, run_label, seed, state FROM recommendation
                WHERE alert_id = ?1 AND run_label <> ?2 AND run_label LIKE 'suplementar-%'
                ORDER BY run_label
                """, alertId, primaryRunLabel).forEach(row -> values.add(new JsonObject()
                        .put("recommendationId", EvaluationSql.text(row, "id"))
                        .put("runLabel", EvaluationSql.text(row, "run_label"))
                        .put("seed", EvaluationSql.longValue(row, "seed"))
                        .put("state", EvaluationSql.text(row, "state"))));
        return values;
    }

    private static void validateDistribution(List<Tuple> rows) {
        Map<String, Integer> groups = new TreeMap<>();
        Set<String> families = new TreeSet<>();
        rows.forEach(row -> {
            groups.merge(EvaluationSql.text(row, "group_name"), 1, Integer::sum);
            families.add(EvaluationSql.text(row, "family"));
        });
        List<String> differences = new ArrayList<>();
        if (rows.size() != OFFICIAL_TOTAL) {
            differences.add("total " + rows.size() + " (esperado " + OFFICIAL_TOTAL + ")");
        }
        new TreeMap<>(OFFICIAL_GROUPS).forEach((group, expected) -> {
            int actual = groups.getOrDefault(group, 0);
            if (actual != expected) {
                differences.add(group + " " + actual + " (esperado " + expected + ")");
            }
        });
        if (!families.equals(ReferenceSheetImportService.FAMILIES)) {
            differences.add("famílias " + families + " (esperado " + new TreeSet<>(ReferenceSheetImportService.FAMILIES) + ")");
        }
        if (!differences.isEmpty()) {
            throw unprocessable("A campanha oficial exige a distribuição 33/21/6/3/3 e três famílias: "
                    + String.join("; ", differences));
        }
    }

    /**
     * A campanha oficial exige as rodadas suplementares concluídas para todos os casos: sem GERANDO e
     * sem falha de infraestrutura, que deve ser reaberta e gerada de novo antes da campanha.
     */
    private void validateSupplementary(List<Tuple> rows) {
        List<String> problems = new ArrayList<>();
        for (String runLabel : SUPPLEMENTARY_RUNS) {
            List<String> missing = new ArrayList<>();
            List<String> generating = new ArrayList<>();
            List<String> infrastructure = new ArrayList<>();
            for (Tuple row : rows) {
                String scenarioId = EvaluationSql.text(row, "scenario_id");
                List<Tuple> found = EvaluationSql.rows(entityManager,
                        "SELECT state, error_code FROM recommendation WHERE alert_id = ?1 AND run_label = ?2",
                        row.get("alert_id"), runLabel);
                if (found.isEmpty()) {
                    missing.add(scenarioId);
                } else if ("GERANDO".equals(EvaluationSql.text(found.getFirst(), "state"))) {
                    generating.add(scenarioId);
                } else if (GenerationErrorCode.infrastructure(EvaluationSql.text(found.getFirst(), "error_code"))) {
                    infrastructure.add(scenarioId);
                }
            }
            if (!missing.isEmpty()) {
                problems.add(runLabel + " ausente em " + String.join(", ", missing));
            }
            if (!generating.isEmpty()) {
                problems.add(runLabel + " ainda GERANDO em " + String.join(", ", generating));
            }
            if (!infrastructure.isEmpty()) {
                problems.add(runLabel + " com falha de infraestrutura em " + String.join(", ", infrastructure));
            }
        }
        if (!problems.isEmpty()) {
            throw unprocessable("A campanha oficial exige suplementar-43 e suplementar-44 concluídas para todos os casos: "
                    + String.join("; ", problems));
        }
    }

    private static Progress progress(List<String> states) {
        int notStarted = 0;
        int draft = 0;
        int completed = 0;
        for (String state : states) {
            switch (state == null ? "NOT_STARTED" : state) {
                case "DRAFT" -> draft++;
                case "COMPLETED" -> completed++;
                default -> notStarted++;
            }
        }
        return new Progress(states.size(), notStarted, draft, completed);
    }

    private static boolean sameParameters(CampaignView view, CampaignRequest request) {
        return view.protocolVersion().equals(request.protocolVersion())
                && view.primaryRunLabel().equals(request.primaryRunLabel())
                && view.orderSeed() == request.orderSeed()
                && view.pilot() == Boolean.TRUE.equals(request.pilot());
    }

    private static void validate(CampaignRequest request) {
        if (request == null || request.campaignId() == null || !request.campaignId().matches(IDENTIFIER)
                || request.protocolVersion() == null || !request.protocolVersion().matches(IDENTIFIER)
                || request.primaryRunLabel() == null || !request.primaryRunLabel().matches("principal-\\d+")
                || request.orderSeed() == null) {
            throw new BadRequestException(
                    "Informe campaignId, protocolVersion, primaryRunLabel (principal-<semente>) e orderSeed");
        }
    }

    private static ClientErrorException unprocessable(String message) {
        return new ClientErrorException(message, 422);
    }
}
