package br.edu.unitins.tcc.integrations.ollama;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;

@FunctionalInterface
public interface OllamaRestClientFactory {
    OllamaRestClient create(GenerationSettings configuration);
}
