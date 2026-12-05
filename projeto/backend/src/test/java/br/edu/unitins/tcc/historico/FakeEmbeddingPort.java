package br.edu.unitins.tcc.historico;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Embedding determinístico para testes: o vetor de 768 dimensões deriva do SHA-256 do texto
 * já prefixado, de modo que textos iguais geram vetores iguais.
 */
@ApplicationScoped
public class FakeEmbeddingPort implements EmbeddingPort {

    private final List<String> inputs = new ArrayList<>();
    private volatile boolean unavailable;

    @Override
    public synchronized float[] embed(
            String text, EmbeddingPurpose purpose, UUID alertId, GenerationSettings configuration) {
        String input = purpose.apply(text);
        inputs.add(input);
        if (unavailable) {
            throw new br.edu.unitins.tcc.integrations.ollama.LlmUnavailableException(
                    "Ollama indisponível no teste", null);
        }
        return vector(input);
    }

    public static float[] vector(String input) {
        float[] vector = new float[768];
        byte[] seed = sha256(input.getBytes(StandardCharsets.UTF_8));
        for (int index = 0; index < vector.length; index++) {
            if (index % 32 == 0 && index > 0) {
                seed = sha256(seed);
            }
            vector[index] = ((seed[index % 32] & 0xff) - 127.5f) / 127.5f;
        }
        return vector;
    }

    public synchronized List<String> inputs() {
        return List.copyOf(inputs);
    }

    public synchronized void reset() {
        inputs.clear();
        unavailable = false;
    }

    public void unavailable(boolean value) {
        unavailable = value;
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
