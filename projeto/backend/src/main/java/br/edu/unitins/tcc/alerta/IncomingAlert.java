package br.edu.unitins.tcc.alerta;

import java.time.Instant;

import io.vertx.core.json.JsonObject;

public record IncomingAlert(
        String externalId,
        Instant occurredAt,
        int level,
        String ruleId,
        String description,
        String agentId,
        JsonObject payload) {

    public IncomingAlert(
            String externalId,
            Instant occurredAt,
            int level,
            String ruleId,
            String description,
            JsonObject payload) {
        this(externalId, occurredAt, level, ruleId, description, null, payload);
    }
}
