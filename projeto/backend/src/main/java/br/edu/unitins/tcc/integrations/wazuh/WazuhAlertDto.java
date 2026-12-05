package br.edu.unitins.tcc.integrations.wazuh;

import java.time.Instant;

import io.vertx.core.json.JsonObject;

public record WazuhAlertDto(
        String externalId,
        Instant occurredAt,
        String ruleId,
        int level,
        String description,
        String agentId,
        JsonObject payload) {
}
