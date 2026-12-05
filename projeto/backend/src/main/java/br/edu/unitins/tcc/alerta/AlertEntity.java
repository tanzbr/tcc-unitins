package br.edu.unitins.tcc.alerta;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import br.edu.unitins.tcc.shared.PersistentJson;
import io.vertx.core.json.JsonObject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "alert")
public class AlertEntity {

    @Id
    private UUID id;

    @Column(name = "external_id", nullable = false, unique = true, length = 255)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AlertOrigin origin;

    @Column(name = "scenario_id", length = 64)
    private String scenarioId;

    @Column(name = "content_sha256", nullable = false, length = 64, columnDefinition = "bpchar(64)")
    private String contentSha256;

    @Column(name = "rule_id", nullable = false, length = 128)
    private String ruleId;

    @Column(nullable = false)
    private int level;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "agent_id", length = 32)
    private String agentId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "payload_raw", nullable = false, columnDefinition = "text")
    private String payloadRaw;

    protected AlertEntity() {
    }

    public AlertEntity(
            UUID id,
            String externalId,
            AlertOrigin origin,
            String scenarioId,
            String contentSha256,
            Instant occurredAt,
            Instant receivedAt,
            String ruleId,
            String agentId,
            int level,
            String description,
            JsonObject payload,
            String payloadRaw) {
        this.id = id;
        this.externalId = externalId;
        this.origin = origin;
        this.scenarioId = scenarioId;
        this.contentSha256 = contentSha256;
        this.occurredAt = occurredAt;
        this.receivedAt = receivedAt;
        this.ruleId = ruleId;
        this.agentId = agentId;
        this.level = level;
        this.description = description;
        this.payload = PersistentJson.toMap(payload);
        this.payloadRaw = payloadRaw;
    }

    public UUID getId() {
        return id;
    }

    public String getExternalId() {
        return externalId;
    }

    public AlertOrigin getOrigin() {
        return origin;
    }

    public String getScenarioId() {
        return scenarioId;
    }

    public String getContentSha256() {
        return contentSha256;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public String getRuleId() {
        return ruleId;
    }

    public String getAgentId() {
        return agentId;
    }

    public int getLevel() {
        return level;
    }

    public String getDescription() {
        return description;
    }

    public JsonObject getPayload() {
        return PersistentJson.toJsonObject(payload);
    }

    public String getPayloadRaw() {
        return payloadRaw;
    }
}
