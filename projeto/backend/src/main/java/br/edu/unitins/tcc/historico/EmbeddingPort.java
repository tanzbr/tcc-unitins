package br.edu.unitins.tcc.historico;

import java.util.UUID;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;

public interface EmbeddingPort {
    float[] embed(
            String text, EmbeddingPurpose purpose, UUID alertId,
            GenerationSettings configuration);
}
