package br.edu.unitins.tcc.integrations.ollama;

/** O chat não terminou dentro do deadline absoluto congelado: é resultado do modelo, não indisponibilidade. */
public class LlmTimeoutException extends RuntimeException {
    public LlmTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
