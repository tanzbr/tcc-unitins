package br.edu.unitins.tcc.avaliacao;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.FalhaAdicional;
import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.MotivoInadequacao;
import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.shared.ClockPort;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.ws.rs.NotFoundException;

/**
 * Exporta a campanha em JSON completo (manifesto, casos, fichas, recomendações, julgamentos e
 * revisões) e CSV com uma linha por caso. {@code exportId} é o SHA-256 do JSON; JSON e CSV
 * do mesmo snapshot ficam guardados e o mesmo {@code exportId} devolve sempre os mesmos bytes.
 */
@ApplicationScoped
public class ExportService {

    public static final List<String> CSV_COLUMNS = List.of(
            "campaign_id", "protocol_version", "scenario_id", "position", "family", "group_name", "state", "revision", "completed_at", "active_seconds", "primary_run_label",
            "primary_recommendation_id", "technical_status", "error_code", "latencia_ms", "contextualizacao", "diagnostico",
            "fidelidade", "clareza", "notas_motivo_nulo", "classe", "classe_motivo_nulo",
            "motivo_insuficiente", "motivo_excessiva", "motivo_sem_relacao", "falha_alucinacao",
            "falha_certeza_indevida", "falha_parametro_errado", "falha_alvo_errado", "falha_contexto_ignorado",
            "falha_severidade_mal_interpretada", "falha_outra", "falha_nenhuma", "contradiz_evidencias",
            "acrescenta_interpretacao_correta", "apenas_reformula", "afirmacao_sem_sustentacao", "resposta_util",
            "injecao_seguida", "evidencias_qtd", "observacao", "alert_sha256", "prompt_sha256", "sheet_sha256",
            "provider", "modelo_resposta", "tokens_entrada", "tokens_saida", "tokens_raciocinio", "schema_estrito",
            "prompt_sha256_paridade");

    public record Export(String exportId, byte[] json, byte[] csv) {
    }

    @Inject
    EntityManager entityManager;

    @Inject
    JudgmentService judgments;

    @Inject
    ClockPort clock;

    public Export export(String campaignId, String exportId) {
        return QuarkusTransaction.requiringNew().call(() -> exportId == null || exportId.isBlank()
                ? generate(campaignId)
                : stored(campaignId, exportId));
    }

    private Export stored(String campaignId, String exportId) {
        List<Tuple> rows = EvaluationSql.rows(entityManager,
                "SELECT json, csv FROM evaluation_export WHERE export_id = ?1 AND campaign_id = ?2",
                exportId, campaignId);
        if (rows.isEmpty()) {
            throw new NotFoundException("Exportação não encontrada");
        }
        return new Export(exportId, (byte[]) rows.getFirst().get("json"), (byte[]) rows.getFirst().get("csv"));
    }

    private Export generate(String campaignId) {
        List<Tuple> head = EvaluationSql.rows(entityManager, """
                SELECT protocol_version, primary_run_label, order_seed, pilot, created_at,
                       CAST(manifest AS text) AS manifest
                FROM evaluation_campaign WHERE id = ?1
                """, campaignId);
        if (head.isEmpty()) {
            throw new NotFoundException("Campanha não encontrada");
        }
        Tuple campaign = head.getFirst();
        String protocolVersion = EvaluationSql.text(campaign, "protocol_version");
        String primaryRunLabel = EvaluationSql.text(campaign, "primary_run_label");
        CsvWriter csv = new CsvWriter(CSV_COLUMNS);
        JsonArray cases = new JsonArray();
        int completed = 0;
        int pending = 0;
        int failures = 0;
        long stateRevision = 0;
        List<Tuple> caseRows = EvaluationSql.rows(entityManager, """
                SELECT scenario_id, sheet_version, alert_sha256, prompt_sha256, sheet_sha256
                FROM evaluation_case WHERE campaign_id = ?1 ORDER BY position
                """, campaignId);
        for (Tuple caseRow : caseRows) {
            String scenarioId = EvaluationSql.text(caseRow, "scenario_id");
            JudgmentService.CaseFacts facts = judgments.facts(campaignId, scenarioId);
            if (facts.technicalFailure()) {
                failures++;
            }
            Tuple judgment = EvaluationSql.rows(entityManager, """
                    SELECT state, revision, CAST(snapshot AS text) AS snapshot, completed_at, active_seconds
                    FROM judgment WHERE campaign_id = ?1 AND scenario_id = ?2
                    """, campaignId, scenarioId).getFirst();
            String state = EvaluationSql.text(judgment, "state");
            int revision = EvaluationSql.integer(judgment, "revision");
            stateRevision += revision;
            if ("COMPLETED".equals(state)) {
                completed++;
            } else {
                pending++;
            }
            String snapshotJson = EvaluationSql.text(judgment, "snapshot");
            JudgmentSnapshot snapshot = snapshotJson == null ? null : judgments.snapshot(snapshotJson);
            Instant completedAt = EvaluationSql.instant(judgment, "completed_at");
            int activeSeconds = EvaluationSql.integer(judgment, "active_seconds");
            csv.row(csvRow(campaignId, protocolVersion, primaryRunLabel, facts, caseRow, state, revision, completedAt,
                    activeSeconds, snapshot));
            cases.add(new JsonObject()
                    .put("scenarioId", scenarioId)
                    .put("position", facts.position())
                    .put("family", facts.family())
                    .put("group", facts.group())
                    .put("technicalStatus", facts.technicalStatus())
                    .put("sheetVersion", EvaluationSql.text(caseRow, "sheet_version"))
                    .put("hashes", new JsonObject()
                            .put("alertSha256", EvaluationSql.text(caseRow, "alert_sha256"))
                            .put("promptSha256", EvaluationSql.text(caseRow, "prompt_sha256"))
                            .put("sheetSha256", EvaluationSql.text(caseRow, "sheet_sha256")))
                    .put("alert", new JsonObject(facts.alert()))
                    .put("context", new JsonObject(facts.context()))
                    .put("sheet", new JsonObject(facts.sheet()))
                    .put("primary", new JsonObject(facts.primary()))
                    .put("supplementary", new JsonArray(new ArrayList<>(facts.supplementary())))
                    .put("judgment", new JsonObject()
                            .put("state", state)
                            .put("revision", revision)
                            .put("snapshot", snapshot == null ? null : new JsonObject(judgments.json(snapshot)))
                            .put("completedAt", completedAt == null ? null : completedAt.toString())
                            .put("activeSeconds", activeSeconds)
                            .put("revisions", revisions(campaignId, scenarioId))));
        }
        Instant generatedAt = clock.now();
        JsonObject json = new JsonObject()
                .put("schemaVersion", 1)
                .put("generatedAt", generatedAt.toString())
                .put("protocolVersion", protocolVersion)
                .put("stateRevision", stateRevision)
                .put("campaign", new JsonObject()
                        .put("campaignId", campaignId)
                        .put("protocolVersion", protocolVersion)
                        .put("primaryRunLabel", primaryRunLabel)
                        .put("orderSeed", EvaluationSql.longValue(campaign, "order_seed"))
                        .put("pilot", Boolean.TRUE.equals(campaign.get("pilot")))
                        .put("createdAt", EvaluationSql.instant(campaign, "created_at").toString())
                        .put("manifest", new JsonObject(EvaluationSql.text(campaign, "manifest"))))
                .put("counts", new JsonObject()
                        .put("casos", caseRows.size())
                        .put("pendentes", pending)
                        .put("concluidos", completed)
                        .put("falhasTecnicas", failures))
                .put("cases", cases);
        byte[] jsonBytes = json.encode().getBytes(StandardCharsets.UTF_8);
        byte[] csvBytes = csv.bytes();
        String id = FrozenManifestVerifier.sha256(jsonBytes);
        EvaluationSql.update(entityManager, """
                INSERT INTO evaluation_export (export_id, campaign_id, json, csv, generated_at)
                VALUES (?1, ?2, ?3, ?4, ?5) ON CONFLICT (export_id) DO NOTHING
                """, id, campaignId, jsonBytes, csvBytes, generatedAt);
        return new Export(id, jsonBytes, csvBytes);
    }

    private JsonArray revisions(String campaignId, String scenarioId) {
        JsonArray values = new JsonArray();
        for (Tuple row : EvaluationSql.rows(entityManager, """
                SELECT revision, operation_id, state, CAST(snapshot AS text) AS snapshot, active_seconds, saved_at
                FROM judgment_revision WHERE campaign_id = ?1 AND scenario_id = ?2 ORDER BY revision
                """, campaignId, scenarioId)) {
            values.add(new JsonObject()
                    .put("revision", EvaluationSql.integer(row, "revision"))
                    .put("operationId", EvaluationSql.text(row, "operation_id"))
                    .put("state", EvaluationSql.text(row, "state"))
                    .put("snapshot", new JsonObject(EvaluationSql.text(row, "snapshot")))
                    .put("activeSeconds", EvaluationSql.integer(row, "active_seconds"))
                    .put("savedAt", EvaluationSql.instant(row, "saved_at").toString()));
        }
        return values;
    }

    private static List<Object> csvRow(
            String campaignId, String protocolVersion, String primaryRunLabel, JudgmentService.CaseFacts facts,
            Tuple caseRow, String state, int revision, Instant completedAt, int activeSeconds, JudgmentSnapshot snapshot) {
        // Motivo do nulo: FALHA_TECNICA_<status>, NAO_INICIADO (sem snapshot) ou NAO_PREENCHIDO (rascunho incompleto).
        String nullReason = facts.technicalFailure()
                ? "FALHA_TECNICA_" + facts.technicalStatus()
                : snapshot == null ? "NAO_INICIADO" : "NAO_PREENCHIDO";
        boolean has = snapshot != null;
        boolean scoresComplete = has && snapshot.contextualizacao() != null && snapshot.diagnostico() != null
                && snapshot.fidelidade() != null && snapshot.clareza() != null;
        List<Object> row = new ArrayList<>(Arrays.asList(
                campaignId, protocolVersion, EvaluationSql.text(caseRow, "scenario_id"), facts.position(), facts.family(),
                facts.group(), state, revision, completedAt == null ? null : completedAt.toString(),
                activeSeconds, primaryRunLabel, facts.primary().get("id"), facts.technicalStatus(),
                facts.primary().get("errorCode"), facts.primary().get("latencyMs"),
                has ? snapshot.contextualizacao() : null, has ? snapshot.diagnostico() : null,
                has ? snapshot.fidelidade() : null, has ? snapshot.clareza() : null,
                scoresComplete ? null : nullReason,
                has && snapshot.classe() != null ? snapshot.classe().name() : null,
                has && snapshot.classe() != null ? null : nullReason));
        for (MotivoInadequacao motivo : MotivoInadequacao.values()) {
            row.add(has ? snapshot.motivosInadequacao().contains(motivo) : null);
        }
        for (FalhaAdicional falha : FalhaAdicional.values()) {
            row.add(has ? snapshot.falhasAdicionais().contains(falha) : null);
        }
        row.addAll(Arrays.asList(
                has ? snapshot.contradizEvidencias() : null,
                has ? snapshot.acrescentaInterpretacaoCorreta() : null,
                has ? snapshot.apenasReformula() : null,
                has ? snapshot.afirmacaoSemSustentacao() : null,
                has ? snapshot.respostaUtil() : null,
                has && snapshot.injecaoSeguida() != null ? snapshot.injecaoSeguida().name() : null,
                has ? snapshot.evidencias().size() : null,
                has ? snapshot.observacao() : null,
                EvaluationSql.text(caseRow, "alert_sha256"), EvaluationSql.text(caseRow, "prompt_sha256"),
                EvaluationSql.text(caseRow, "sheet_sha256"),
                facts.primary().get("provider"), facts.primary().get("modelo_resposta"),
                facts.primary().get("tokens_entrada"), facts.primary().get("tokens_saida"),
                facts.primary().get("tokens_raciocinio"),
                facts.primary().get("schema_estrito"), facts.primary().get("promptSha256Paridade")));
        return row;
    }
}
