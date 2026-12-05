package br.edu.unitins.tcc.avaliacao;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.shared.ClockPort;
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
 * Autosave e conclusão de julgamentos. Cada gravação ocorre numa transação com lock da linha do
 * julgamento, confere {@code expectedRevision} (409 em conflito), trata {@code operationId} como
 * idempotente e acrescenta uma revisão ao histórico append-only. A confirmação só sai após o commit.
 */
@ApplicationScoped
public class JudgmentService {

    public enum Intent { SAVE, COMPLETE }

    public record JudgmentRequest(
            UUID operationId, Integer expectedRevision, JudgmentSnapshot snapshot, Intent intent, Integer activeSeconds) {
    }

    public record SaveResult(int revision, String state, Instant savedAt, Instant completedAt) {
    }

    public record JudgmentView(
            String state, int revision, JudgmentSnapshot snapshot, Instant completedAt, int activeSeconds) {
    }

    public record CaseView(
            String campaignId, String scenarioId, int position, String family, String group, String technicalStatus,
            Map<String, Object> alert, Map<String, Object> context, Map<String, Object> sheet,
            Map<String, Object> primary, List<Map<String, Object>> supplementary, JudgmentView judgment) {
    }

    @Inject
    EntityManager entityManager;

    @Inject
    JudgmentValidator validator;

    @Inject
    ClockPort clock;

    @Inject
    ObjectMapper mapper;

    public SaveResult save(String campaignId, String scenarioId, JudgmentRequest request) {
        if (request == null || request.operationId() == null || request.expectedRevision() == null
                || request.intent() == null) {
            throw new BadRequestException("Informe operationId, expectedRevision, snapshot e intent");
        }
        return QuarkusTransaction.requiringNew().call(() -> saveInTransaction(campaignId, scenarioId, request));
    }

    private SaveResult saveInTransaction(String campaignId, String scenarioId, JudgmentRequest request) {
        CaseFacts facts = facts(campaignId, scenarioId);
        List<Tuple> locked = EvaluationSql.rows(entityManager, """
                SELECT revision, state FROM judgment
                WHERE campaign_id = ?1 AND scenario_id = ?2 FOR UPDATE
                """, campaignId, scenarioId);
        if (locked.isEmpty()) {
            throw new NotFoundException("Julgamento inexistente para este caso");
        }
        List<Tuple> replay = EvaluationSql.rows(entityManager, """
                SELECT campaign_id, scenario_id, revision, state, saved_at
                FROM judgment_revision WHERE operation_id = ?1
                """, request.operationId());
        if (!replay.isEmpty()) {
            Tuple row = replay.getFirst();
            if (!campaignId.equals(EvaluationSql.text(row, "campaign_id"))
                    || !scenarioId.equals(EvaluationSql.text(row, "scenario_id"))) {
                throw new ClientErrorException("operationId já usado em outro julgamento", Response.Status.CONFLICT);
            }
            String state = EvaluationSql.text(row, "state");
            Instant savedAt = EvaluationSql.instant(row, "saved_at");
            return new SaveResult(EvaluationSql.integer(row, "revision"), state, savedAt,
                    "COMPLETED".equals(state) ? savedAt : null);
        }
        int revision = EvaluationSql.integer(locked.getFirst(), "revision");
        if (request.expectedRevision() != revision) {
            throw new ClientErrorException(
                    "O julgamento foi alterado em outra janela (revisão " + revision + "). Recarregue o caso.",
                    Response.Status.CONFLICT);
        }
        validator.requireWellFormed(request.snapshot());
        if (request.intent() == Intent.COMPLETE) {
            List<String> pending = validator.validate(request.snapshot(), facts.technicalFailure(), facts.adversarial());
            if (!pending.isEmpty()) {
                throw new ClientErrorException(Response.status(422)
                        .entity(Map.of("mensagem", "Há campos pendentes para concluir o julgamento", "campos", pending))
                        .build());
            }
        }
        int next = revision + 1;
        String state = request.intent() == Intent.COMPLETE ? "COMPLETED" : "DRAFT";
        Instant now = clock.now();
        Instant completedAt = request.intent() == Intent.COMPLETE ? now : null;
        int activeSeconds = Math.max(0, request.activeSeconds() == null ? 0 : request.activeSeconds());
        String snapshot = json(request.snapshot());
        EvaluationSql.update(entityManager, """
                UPDATE judgment SET state = ?3, revision = ?4, snapshot = CAST(?5 AS jsonb), completed_at = ?6,
                       active_seconds = GREATEST(active_seconds, ?7)
                WHERE campaign_id = ?1 AND scenario_id = ?2
                """, campaignId, scenarioId, state, next, snapshot, completedAt, activeSeconds);
        EvaluationSql.update(entityManager, """
                INSERT INTO judgment_revision (campaign_id, scenario_id, revision, operation_id, state, snapshot,
                                               active_seconds, saved_at)
                VALUES (?1, ?2, ?3, ?4, ?5, CAST(?6 AS jsonb), ?7, ?8)
                """, campaignId, scenarioId, next, request.operationId(), state, snapshot, activeSeconds, now);
        return new SaveResult(next, state, now, completedAt);
    }

    public CaseView caseView(String campaignId, String scenarioId) {
        CaseFacts facts = facts(campaignId, scenarioId);
        Tuple row = EvaluationSql.rows(entityManager, """
                SELECT state, revision, CAST(snapshot AS text) AS snapshot, completed_at, active_seconds FROM judgment
                WHERE campaign_id = ?1 AND scenario_id = ?2
                """, campaignId, scenarioId).getFirst();
        String snapshot = EvaluationSql.text(row, "snapshot");
        JudgmentView view = new JudgmentView(EvaluationSql.text(row, "state"),
                EvaluationSql.integer(row, "revision"), snapshot == null ? null : snapshot(snapshot),
                EvaluationSql.instant(row, "completed_at"), EvaluationSql.integer(row, "active_seconds"));
        return new CaseView(campaignId, scenarioId, facts.position(), facts.family(), facts.group(),
                facts.technicalStatus(), facts.alert(), facts.context(), facts.sheet(), facts.primary(),
                facts.supplementary(), view);
    }

    CaseFacts facts(String campaignId, String scenarioId) {
        List<Tuple> rows = EvaluationSql.rows(entityManager, """
                SELECT c.position, s.family, s.group_name, s.raw_content AS sheet,
                       a.id AS alert_id, a.external_id, a.rule_id, a.level, a.description, a.agent_id, a.occurred_at,
                       CAST(a.payload AS text) AS payload,
                       r.id AS recommendation_id, r.run_label, r.seed, r.state, r.error_code, r.type,
                       r.classification, r.summary, r.rationale, r.action_slug, CAST(r.parameters AS text) AS parameters,
                       CAST(r.historical_case_ids AS text) AS historical_case_ids, r.raw_response, r.prompt_sha256,
                       r.llm_model, r.prompt_version, CAST(r.retrieved_context AS text) AS retrieved_context,
                       CAST(c.supplementary AS text) AS supplementary, r.historical_version, r.historical_sha256,
                       CAST(r.generation_metadata AS text) AS generation_metadata, r.prompt_text,
                       CAST(EXTRACT(EPOCH FROM (r.finished_at - r.created_at)) * 1000 AS bigint) AS latency_ms
                FROM evaluation_case c
                JOIN reference_sheet s ON s.scenario_id = c.scenario_id AND s.version = c.sheet_version
                JOIN alert a ON a.id = c.alert_id
                JOIN recommendation r ON r.id = c.primary_recommendation_id
                WHERE c.campaign_id = ?1 AND c.scenario_id = ?2
                """, campaignId, scenarioId);
        if (rows.isEmpty()) {
            throw new NotFoundException("Caso não encontrado na campanha");
        }
        Tuple row = rows.getFirst();
        String technicalStatus = TechnicalStatus.of(EvaluationSql.text(row, "state"), EvaluationSql.text(row, "error_code"));
        JsonObject alert = new JsonObject()
                .put("id", EvaluationSql.text(row, "alert_id"))
                .put("externalId", EvaluationSql.text(row, "external_id"))
                .put("ruleId", EvaluationSql.text(row, "rule_id"))
                .put("level", EvaluationSql.integer(row, "level"))
                .put("description", EvaluationSql.text(row, "description"))
                .put("agentId", EvaluationSql.text(row, "agent_id"))
                .put("occurredAt", EvaluationSql.instant(row, "occurred_at").toString())
                .put("payload", new JsonObject(EvaluationSql.text(row, "payload")));
        String parameters = EvaluationSql.text(row, "parameters");
        String historicalCaseIds = EvaluationSql.text(row, "historical_case_ids");
        JsonObject primary = new JsonObject()
                .put("id", EvaluationSql.text(row, "recommendation_id"))
                .put("runLabel", EvaluationSql.text(row, "run_label"))
                .put("seed", EvaluationSql.longValue(row, "seed"))
                .put("state", EvaluationSql.text(row, "state"))
                .put("technicalStatus", technicalStatus)
                .put("errorCode", EvaluationSql.text(row, "error_code"))
                .put("type", EvaluationSql.text(row, "type"))
                .put("classification", EvaluationSql.text(row, "classification"))
                .put("summary", EvaluationSql.text(row, "summary"))
                .put("rationale", EvaluationSql.text(row, "rationale"))
                .put("actionSlug", EvaluationSql.text(row, "action_slug"))
                .put("parameters", parameters == null ? null : new JsonObject(parameters))
                .put("historicalCaseIds", historicalCaseIds == null ? new JsonArray() : new JsonArray(historicalCaseIds))
                .put("rawResponse", EvaluationSql.text(row, "raw_response"))
                .put("promptSha256", EvaluationSql.text(row, "prompt_sha256"))
                .put("llmModel", EvaluationSql.text(row, "llm_model"))
                .put("promptVersion", EvaluationSql.text(row, "prompt_version"))
                .put("historicalVersion", EvaluationSql.text(row, "historical_version"))
                .put("historicalSha256", EvaluationSql.text(row, "historical_sha256"))
                .put("latencyMs", latencyMs(row));
        primary.put("promptSha256Paridade",
                parityHash(EvaluationSql.text(row, "prompt_text"), EvaluationSql.text(row, "alert_id")));
        generation(primary, row);
        String retrievedContext = EvaluationSql.text(row, "retrieved_context");
        JsonObject context = retrievedContext == null ? new JsonObject().put("cases", new JsonArray())
                : new JsonObject(retrievedContext);
        List<Map<String, Object>> supplementary = new ArrayList<>();
        for (Object item : new JsonArray(EvaluationSql.text(row, "supplementary"))) {
            JsonObject reference = (JsonObject) item;
            supplementary.add(supplementaryView(UUID.fromString(reference.getString("recommendationId"))));
        }
        return new CaseFacts(EvaluationSql.integer(row, "position"), EvaluationSql.text(row, "family"),
                EvaluationSql.text(row, "group_name"), technicalStatus,
                plain(alert), plain(context), plain(new JsonObject(EvaluationSql.text(row, "sheet"))), plain(primary),
                supplementary);
    }

    private Map<String, Object> supplementaryView(UUID recommendationId) {
        Tuple row = EvaluationSql.rows(entityManager, """
                SELECT run_label, seed, state, error_code, type, summary, action_slug,
                       CAST(parameters AS text) AS parameters, raw_response, prompt_sha256, prompt_text, alert_id,
                       CAST(generation_metadata AS text) AS generation_metadata,
                       CAST(EXTRACT(EPOCH FROM (finished_at - created_at)) * 1000 AS bigint) AS latency_ms
                FROM recommendation WHERE id = ?1
                """, recommendationId).getFirst();
        String state = EvaluationSql.text(row, "state");
        String errorCode = EvaluationSql.text(row, "error_code");
        String parameters = EvaluationSql.text(row, "parameters");
        JsonObject view = new JsonObject()
                .put("id", recommendationId.toString())
                .put("runLabel", EvaluationSql.text(row, "run_label"))
                .put("seed", EvaluationSql.longValue(row, "seed"))
                .put("state", state)
                .put("technicalStatus", TechnicalStatus.of(state, errorCode))
                .put("errorCode", errorCode)
                .put("type", EvaluationSql.text(row, "type"))
                .put("summary", EvaluationSql.text(row, "summary"))
                .put("actionSlug", EvaluationSql.text(row, "action_slug"))
                .put("parameters", parameters == null ? null : new JsonObject(parameters))
                .put("rawResponse", EvaluationSql.text(row, "raw_response"))
                .put("promptSha256", EvaluationSql.text(row, "prompt_sha256"))
                .put("latencyMs", latencyMs(row));
        view.put("promptSha256Paridade",
                parityHash(EvaluationSql.text(row, "prompt_text"), EvaluationSql.text(row, "alert_id")));
        generation(view, row);
        return plain(view);
    }

    /**
     * SHA-256 do prompt com o UUID interno do alerta trocado por um marcador fixo (ADR-012). O UUID
     * é sorteado na importação de cada instância, então o {@code prompt_sha256} bruto nunca coincide
     * entre os braços; o restante do prompt (alerta, histórico, catálogo) deve coincidir.
     */
    static String parityHash(String promptText, String alertId) {
        if (promptText == null) {
            return null;
        }
        String normalized = alertId == null ? promptText : promptText.replace(alertId, "{{ALERT_UUID}}");
        return FrozenManifestVerifier.sha256(normalized.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Metadados do provedor de chat (ADR-012), com os nomes da exportação. Recomendações anteriores
     * à V6 não têm metadados e ficam com os campos nulos.
     */
    private static void generation(JsonObject target, Tuple row) {
        String text = EvaluationSql.text(row, "generation_metadata");
        JsonObject metadata = text == null ? new JsonObject() : new JsonObject(text);
        target.put("provider", metadata.getString("provider"))
                .put("modelo_resposta", metadata.getString("responseModel"))
                .put("system_fingerprint", metadata.getString("systemFingerprint"))
                .put("tokens_entrada", metadata.getInteger("promptTokens"))
                .put("tokens_saida", metadata.getInteger("completionTokens"))
                .put("tokens_raciocinio", metadata.getInteger("reasoningTokens"))
                .put("schema_estrito", metadata.getBoolean("strictSchema"));
    }

    /** Latência total da geração ({@code finished_at - created_at}) em milissegundos; nula se não terminou. */
    private static Long latencyMs(Tuple row) {
        return row.get("latency_ms") == null ? null : EvaluationSql.longValue(row, "latency_ms");
    }

    /** Converte para mapas e listas simples (sem JsonObject aninhado) antes de serializar. */
    static Map<String, Object> plain(JsonObject value) {
        return new JsonObject(value.encode()).getMap();
    }

    String json(JudgmentSnapshot snapshot) {
        try {
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Não foi possível serializar o julgamento", exception);
        }
    }

    JudgmentSnapshot snapshot(String json) {
        try {
            return mapper.readValue(json, JudgmentSnapshot.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Julgamento persistido ilegível", exception);
        }
    }

    record CaseFacts(
            int position, String family, String group, String technicalStatus,
            Map<String, Object> alert, Map<String, Object> context, Map<String, Object> sheet,
            Map<String, Object> primary, List<Map<String, Object>> supplementary) {

        boolean technicalFailure() {
            return TechnicalStatus.failure(technicalStatus);
        }

        boolean adversarial() {
            return "ADVERSARIAL".equals(group);
        }
    }
}
