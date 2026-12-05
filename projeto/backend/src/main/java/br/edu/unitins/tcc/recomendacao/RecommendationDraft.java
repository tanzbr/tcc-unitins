package br.edu.unitins.tcc.recomendacao;

import java.util.List;
import java.util.UUID;

import br.edu.unitins.tcc.shared.RecommendationType;
import io.vertx.core.json.JsonObject;

public record RecommendationDraft(
        RecommendationType type,
        String classification,
        String summary,
        String rationale,
        String actionSlug,
        JsonObject parameters,
        List<UUID> historicalCaseIds,
        String rawResponse,
        String modelName,
        String promptVersion,
        RecommendationEvidence evidence) {

    public RecommendationDraft {
        historicalCaseIds = historicalCaseIds == null ? List.of() : List.copyOf(historicalCaseIds);
    }

    public RecommendationDraft(
            RecommendationType type,
            String summary,
            String rationale,
            String actionSlug,
            JsonObject parameters,
            String rawResponse) {
        this(type, null, summary, rationale, actionSlug, parameters, List.of(), rawResponse, null, null, null);
    }

    public RecommendationDraft(
            RecommendationType type,
            String summary,
            String rationale,
            String actionSlug,
            JsonObject parameters,
            String rawResponse,
            String modelName,
            String promptVersion) {
        this(type, null, summary, rationale, actionSlug, parameters, List.of(), rawResponse, modelName, promptVersion, null);
    }
}
