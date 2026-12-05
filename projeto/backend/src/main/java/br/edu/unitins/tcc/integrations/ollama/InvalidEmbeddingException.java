package br.edu.unitins.tcc.integrations.ollama;

public class InvalidEmbeddingException extends RuntimeException {
    public InvalidEmbeddingException(String message) {
        super(message);
    }
}
