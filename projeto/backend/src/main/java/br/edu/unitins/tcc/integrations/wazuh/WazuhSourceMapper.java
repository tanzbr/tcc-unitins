package br.edu.unitins.tcc.integrations.wazuh;

import java.time.Instant;
import java.time.OffsetDateTime;

import io.vertx.core.json.JsonObject;
import jakarta.ws.rs.ServiceUnavailableException;

/** Mapeamento do documento {@code _source} do Wazuh Indexer, compartilhado pelo polling e pelo corpus. */
public final class WazuhSourceMapper {

    private WazuhSourceMapper() {
    }

    /** Converte um documento {@code _source} do Indexer; lança 503 se estiver incompleto. */
    public static WazuhAlertDto toAlert(JsonObject source, String fallbackId) {
        JsonObject rule = source == null ? null : source.getJsonObject("rule");
        JsonObject agent = source == null ? null : source.getJsonObject("agent");
        String externalId = source == null ? null : source.getString("id");
        if (externalId == null || externalId.isBlank()) {
            externalId = fallbackId;
        }
        String timestamp = source == null ? null : source.getString("timestamp");
        String ruleId = rule == null ? null : String.valueOf(rule.getValue("id"));
        Integer level = rule == null ? null : rule.getInteger("level");
        String description = rule == null ? null : rule.getString("description");
        String agentId = agent == null ? null : agent.getString("id");
        if (externalId == null || externalId.isBlank()
                || timestamp == null || ruleId == null || ruleId.isBlank()
                || level == null || description == null || description.isBlank()
                || agentId == null || agentId.isBlank()) {
            throw new ServiceUnavailableException("O Wazuh Indexer retornou um alerta incompleto");
        }
        return new WazuhAlertDto(
                externalId,
                parseTimestamp(timestamp),
                ruleId,
                level,
                description,
                agentId,
                source.copy());
    }

    private static Instant parseTimestamp(String timestamp) {
        String normalized = timestamp.matches(".*[+-]\\d{4}$")
                ? timestamp.substring(0, timestamp.length() - 2) + ":" + timestamp.substring(timestamp.length() - 2)
                : timestamp;
        try {
            return OffsetDateTime.parse(normalized).toInstant();
        } catch (RuntimeException exception) {
            throw new ServiceUnavailableException("O Wazuh Indexer retornou um timestamp inválido");
        }
    }
}
