package br.edu.unitins.tcc.shared;

import java.util.List;

/**
 * Códigos de falha de geração sem resposta do modelo e a classificação infraestrutura × resultado.
 * Falhas de infraestrutura ({@code INTERROMPIDO}, {@code LLM_UNAVAILABLE}) param a rodada, podem ser
 * reabertas antes da campanha e são recusadas pela campanha oficial. {@code LLM_TIMEOUT} é resultado do
 * modelo: o limite faz parte da configuração congelada e a falha entra no denominador.
 */
public final class GenerationErrorCode {

    public static final String LLM_UNAVAILABLE = "LLM_UNAVAILABLE";
    public static final String LLM_TIMEOUT = "LLM_TIMEOUT";
    public static final String INTERRUPTED = "INTERROMPIDO";
    public static final List<String> INFRASTRUCTURE = List.of(INTERRUPTED, LLM_UNAVAILABLE);

    private GenerationErrorCode() {
    }

    public static boolean infrastructure(String errorCode) {
        return errorCode != null && INFRASTRUCTURE.contains(errorCode);
    }
}
