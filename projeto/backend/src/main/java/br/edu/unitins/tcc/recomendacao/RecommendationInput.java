package br.edu.unitins.tcc.recomendacao;

import java.util.List;
import java.util.UUID;

import br.edu.unitins.tcc.alerta.IncomingAlert;
import br.edu.unitins.tcc.historico.HistoricalCase;

public record RecommendationInput(
        UUID alertId,
        IncomingAlert alert,
        List<HistoricalCase> context,
        GenerationSettings configuration) {
}
