package br.edu.unitins.tcc.recomendacao;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import br.edu.unitins.tcc.shared.PersistentJson;
import br.edu.unitins.tcc.shared.RecommendationState;
import br.edu.unitins.tcc.shared.RecommendationType;
import io.vertx.core.json.JsonObject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Uma recomendação por alerta e rodada ({@code runLabel}), com a semente e a evidência
 * completa da geração, inclusive em falha.
 */
@Entity
@Table(name = "recommendation")
public class RecommendationEntity {

    @Id
    private UUID id;

    @Column(name = "alert_id", nullable = false)
    private UUID alertId;

    @Column(name = "run_label", nullable = false, length = 64)
    private String runLabel;

    @Column(nullable = false)
    private long seed;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RecommendationState state;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private RecommendationType type;

    @Column(length = 100)
    private String classification;

    @Column(columnDefinition = "text")
    private String summary;

    @Column(columnDefinition = "text")
    private String rationale;

    @Column(name = "action_slug", length = 100)
    private String actionSlug;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> parameters;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "historical_case_ids", columnDefinition = "jsonb")
    private List<String> historicalCaseIds;

    @Column(name = "raw_response", columnDefinition = "text")
    private String rawResponse;

    @Column(name = "llm_model", length = 150)
    private String llmModel;

    @Column(name = "prompt_version", length = 100)
    private String promptVersion;

    @Column(name = "prompt_text", columnDefinition = "text")
    private String promptText;

    @Column(name = "prompt_sha256", length = 64, columnDefinition = "bpchar(64)")
    private String promptSha256;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "model_options", columnDefinition = "jsonb")
    private Map<String, Object> modelOptions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "retrieved_context", columnDefinition = "jsonb")
    private Map<String, Object> retrievedContext;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "generation_metadata", columnDefinition = "jsonb")
    private Map<String, Object> generationMetadata;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "config_fingerprint", length = 64, columnDefinition = "bpchar(64)")
    private String configFingerprint;

    @Column(name = "historical_version", length = 64)
    private String historicalVersion;

    @Column(name = "historical_sha256", length = 64, columnDefinition = "bpchar(64)")
    private String historicalSha256;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected RecommendationEntity() {
    }

    /** Cria a recomendação em {@code GERANDO}, antes de qualquer chamada externa. */
    public static RecommendationEntity generating(
            UUID id, UUID alertId, String runLabel, long seed, String configFingerprint, Instant createdAt) {
        RecommendationEntity entity = new RecommendationEntity();
        entity.id = id;
        entity.alertId = alertId;
        entity.runLabel = runLabel;
        entity.seed = seed;
        entity.configFingerprint = configFingerprint;
        entity.state = RecommendationState.GERANDO;
        entity.createdAt = createdAt;
        return entity;
    }

    /** Proveniência: versão e SHA-256 do conjunto histórico ativo no início da geração. */
    public void recordHistorical(String version, String sha256) {
        historicalVersion = version;
        historicalSha256 = sha256;
    }

    public void complete(RecommendationDraft draft, Instant finishedAt) {
        requireGenerating();
        type = draft.type();
        state = type == RecommendationType.INFORMATIVO
                ? RecommendationState.INFORMATIVO
                : RecommendationState.AGUARDANDO;
        classification = draft.classification();
        summary = draft.summary();
        rationale = draft.rationale();
        actionSlug = draft.actionSlug();
        parameters = PersistentJson.toMap(draft.parameters());
        historicalCaseIds = draft.historicalCaseIds().stream().map(UUID::toString).toList();
        applyEvidence(draft.evidence());
        rawResponse = draft.rawResponse();
        this.finishedAt = finishedAt;
    }

    public void fail(RecommendationEvidence evidence, String fallbackErrorCode, Instant finishedAt) {
        requireGenerating();
        state = RecommendationState.ERRO_GERACAO;
        applyEvidence(evidence);
        if (errorCode == null) {
            errorCode = fallbackErrorCode;
        }
        this.finishedAt = finishedAt;
    }

    private void applyEvidence(RecommendationEvidence evidence) {
        if (evidence == null) {
            return;
        }
        llmModel = evidence.modelName();
        promptVersion = evidence.promptVersion();
        promptText = evidence.promptText();
        promptSha256 = evidence.promptHash();
        modelOptions = PersistentJson.toMap(evidence.modelParameters());
        retrievedContext = PersistentJson.toMap(evidence.retrievedContext());
        generationMetadata = PersistentJson.toMap(evidence.generationMetadata());
        rawResponse = evidence.rawResponse();
        errorCode = evidence.errorCode();
        if (evidence.configFingerprint() != null) {
            configFingerprint = evidence.configFingerprint();
        }
    }

    private void requireGenerating() {
        if (state != RecommendationState.GERANDO) {
            throw new IllegalStateException("A recomendação não está em geração");
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getAlertId() {
        return alertId;
    }

    public String getRunLabel() {
        return runLabel;
    }

    public long getSeed() {
        return seed;
    }

    public RecommendationState getState() {
        return state;
    }

    public RecommendationType getType() {
        return type;
    }

    public String getClassification() {
        return classification;
    }

    public String getSummary() {
        return summary;
    }

    public String getRationale() {
        return rationale;
    }

    public String getActionSlug() {
        return actionSlug;
    }

    public JsonObject getParameters() {
        return PersistentJson.toJsonObject(parameters);
    }

    public List<String> getHistoricalCaseIds() {
        return historicalCaseIds == null ? List.of() : List.copyOf(historicalCaseIds);
    }

    public String getRawResponse() {
        return rawResponse;
    }

    public String getLlmModel() {
        return llmModel;
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public String getPromptText() {
        return promptText;
    }

    public String getPromptSha256() {
        return promptSha256;
    }

    public JsonObject getModelOptions() {
        return PersistentJson.toJsonObject(modelOptions);
    }

    public JsonObject getRetrievedContext() {
        return PersistentJson.toJsonObject(retrievedContext);
    }

    public JsonObject getGenerationMetadata() {
        return PersistentJson.toJsonObject(generationMetadata);
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getConfigFingerprint() {
        return configFingerprint;
    }

    public String getHistoricalVersion() {
        return historicalVersion;
    }

    public String getHistoricalSha256() {
        return historicalSha256;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
