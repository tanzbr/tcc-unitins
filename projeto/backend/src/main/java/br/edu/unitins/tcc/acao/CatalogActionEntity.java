package br.edu.unitins.tcc.acao;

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
@Table(name = "catalog_action")
public class CatalogActionEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private CatalogActionStrategy strategy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "execution_config", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> executionConfig;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameter_schema", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> parameterSchema;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 10)
    private ActionRiskLevel riskLevel;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CatalogActionEntity() {
    }

    public CatalogActionEntity(
            UUID id,
            String slug,
            String name,
            String description,
            CatalogActionStrategy strategy,
            JsonObject executionConfig,
            JsonObject parameterSchema,
            ActionRiskLevel riskLevel,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.slug = slug;
        this.name = name;
        this.description = description;
        this.strategy = strategy;
        this.executionConfig = PersistentJson.toMap(executionConfig);
        this.parameterSchema = PersistentJson.toMap(parameterSchema);
        this.riskLevel = riskLevel;
        this.active = active;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public CatalogActionStrategy getStrategy() {
        return strategy;
    }

    public JsonObject getExecutionConfig() {
        return PersistentJson.toJsonObject(executionConfig);
    }

    public JsonObject getParameterSchema() {
        return PersistentJson.toJsonObject(parameterSchema);
    }

    public ActionRiskLevel getRiskLevel() {
        return riskLevel;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void activate(Instant activatedAt) {
        active = true;
        updatedAt = activatedAt;
    }

}
