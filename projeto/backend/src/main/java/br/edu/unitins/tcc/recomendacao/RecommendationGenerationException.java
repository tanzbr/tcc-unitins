package br.edu.unitins.tcc.recomendacao;

public class RecommendationGenerationException extends RuntimeException {

    private final RecommendationEvidence evidence;

    public RecommendationGenerationException(RecommendationEvidence evidence) {
        super("A recomendação gerada não atende ao contrato");
        this.evidence = evidence;
    }

    public RecommendationGenerationException(RecommendationEvidence evidence, Throwable cause) {
        super("A recomendação gerada não atende ao contrato", cause);
        this.evidence = evidence;
    }

    public RecommendationEvidence evidence() {
        return evidence;
    }
}
