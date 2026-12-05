package br.edu.unitins.tcc.recomendacao;

import java.util.UUID;

import io.vertx.core.json.JsonObject;

public record AlertSnapshot(
        UUID alertId,
        String ruleId,
        int level,
        String description,
        String agentId,
        JsonObject structuredData) {
}
