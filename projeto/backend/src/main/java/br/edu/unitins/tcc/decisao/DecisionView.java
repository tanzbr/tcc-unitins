package br.edu.unitins.tcc.decisao;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import br.edu.unitins.tcc.shared.PersistentJson;

public record DecisionView(
        UUID id,
        UUID recomendacaoId,
        String resultado,
        String justificativa,
        Map<String, Object> previaSimulada,
        String operador,
        Instant criadaEm) {

    public static DecisionView of(DecisionEntity entity) {
        return new DecisionView(
                entity.getId(),
                entity.getRecommendationId(),
                entity.getOutcome().name(),
                entity.getJustification(),
                PersistentJson.toMap(entity.getSimulatedCall()),
                entity.getOperator(),
                entity.getCreatedAt());
    }
}
