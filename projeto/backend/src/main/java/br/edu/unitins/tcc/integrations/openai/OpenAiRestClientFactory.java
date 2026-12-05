package br.edu.unitins.tcc.integrations.openai;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;

@FunctionalInterface
public interface OpenAiRestClientFactory {
    OpenAiRestClient create(GenerationSettings configuration);
}
