package br.edu.unitins.tcc.decisao;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import br.edu.unitins.tcc.shared.DecisionOutcome;
import br.edu.unitins.tcc.shared.PersistentJson;
import io.vertx.core.json.JsonObject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Decisão humana binária; a aprovação guarda a prévia simulada, nunca executada. */
@Entity
@Immutable
@Table(name = "decision")
public class DecisionEntity {

    @Id
    private UUID id;

    @Column(name = "recommendation_id", nullable = false, unique = true)
    private UUID recommendationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DecisionOutcome outcome;

    @Column(columnDefinition = "text")
    private String justification;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "simulated_call", columnDefinition = "jsonb")
    private Map<String, Object> simulatedCall;

    @Column(nullable = false, length = 64)
    private String operator;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DecisionEntity() {
    }

    public DecisionEntity(
            UUID id,
            UUID recommendationId,
            DecisionOutcome outcome,
            String justification,
            JsonObject simulatedCall,
            String operator,
            Instant createdAt) {
        this.id = id;
        this.recommendationId = recommendationId;
        this.outcome = outcome;
        this.justification = justification;
        this.simulatedCall = PersistentJson.toMap(simulatedCall);
        this.operator = operator;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRecommendationId() {
        return recommendationId;
    }

    public DecisionOutcome getOutcome() {
        return outcome;
    }

    public String getJustification() {
        return justification;
    }

    public JsonObject getSimulatedCall() {
        return PersistentJson.toJsonObject(simulatedCall);
    }

    public String getOperator() {
        return operator;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
