package br.edu.unitins.tcc.recomendacao;

public class RecommendationParseException extends RuntimeException {

    private final String code;

    public RecommendationParseException(String code, String message) {
        super(message);
        this.code = code;
    }

    public RecommendationParseException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
