package br.edu.unitins.tcc.historico;

import java.util.List;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.recomendacao.AlertSnapshot;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class VectorContextService {

    private final EmbeddingPort embeddingPort;
    private final HistoricalCaseRepository historicalCases;

    @Inject
    public VectorContextService(EmbeddingPort embeddingPort, HistoricalCaseRepository historicalCases) {
        this.embeddingPort = embeddingPort;
        this.historicalCases = historicalCases;
    }

    public List<HistoricalCase> retrieve(AlertSnapshot current, GenerationSettings configuration) {
        if (configuration == null || configuration.topK() <= 0) {
            throw new IllegalArgumentException("A configuração runtime é obrigatória");
        }
        CanonicalAlertText canonical = AlertCanonicalText.from(current);
        float[] query = embeddingPort.embed(
                canonical.text(), EmbeddingPurpose.QUERY, current.alertId(), configuration);
        return historicalCases.nearest(
                query, configuration.topK(), configuration.embeddingModel(), HistoricalImportService.INPUT_VERSION);
    }
}
