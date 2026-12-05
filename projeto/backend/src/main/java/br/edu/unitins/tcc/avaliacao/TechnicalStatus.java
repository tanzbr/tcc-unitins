package br.edu.unitins.tcc.avaliacao;

import java.util.Set;

import br.edu.unitins.tcc.shared.GenerationErrorCode;

/** Status técnico da resposta principal, derivado do estado e do código de erro da recomendação. */
final class TechnicalStatus {

    static final String VALID = "VALIDA";
    private static final Set<String> FORMAT_CODES = Set.of(
            "MALFORMED_JSON", "UNKNOWN_FIELD", "MISSING_FIELD", "UNKNOWN_CLASSIFICATION", "UNKNOWN_TYPE",
            "INVALID_TYPE_CONTRACT", "INACTIVE_ACTION", "INVALID_ACTION_PARAMETERS", "INVALID_CLASSIFICATION",
            "INVALID_HISTORICAL_ACTION", "INVALID_HISTORICAL_CASE");

    private TechnicalStatus() {
    }

    static String of(String recommendationState, String errorCode) {
        if (!"ERRO_GERACAO".equals(recommendationState)) {
            return VALID;
        }
        if (GenerationErrorCode.LLM_TIMEOUT.equals(errorCode)) {
            return "TIMEOUT";
        }
        if (errorCode != null && FORMAT_CODES.contains(errorCode)) {
            return "FORMATO_INVALIDO";
        }
        return "AUSENTE";
    }

    static boolean failure(String status) {
        return !VALID.equals(status);
    }
}
