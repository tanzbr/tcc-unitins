package br.edu.unitins.tcc.recomendacao;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record RecommendationSchema(
        String type,
        String classification,
        String summary,
        String rationale,
        String actionSlug,
        Map<String, Object> parameters,
        List<UUID> historicalCaseIds) {
}
