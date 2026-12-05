package br.edu.unitins.tcc.recomendacao;

import java.util.List;

import io.vertx.core.json.JsonObject;

public record CatalogSnapshot(List<AllowedAction> actions) {

    public CatalogSnapshot {
        actions = actions == null ? List.of() : List.copyOf(actions);
    }

    public record AllowedAction(String slug, String description, JsonObject parameterSchema) {
    }
}
