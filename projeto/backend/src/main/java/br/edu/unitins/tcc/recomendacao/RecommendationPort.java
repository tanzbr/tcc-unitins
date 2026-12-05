package br.edu.unitins.tcc.recomendacao;

public interface RecommendationPort {
    RecommendationDraft recommend(RecommendationInput input);
}
