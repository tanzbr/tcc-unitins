package br.edu.unitins.tcc.recomendacao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Compara a configuração efetiva com o manifesto congelado. Qualquer fator divergente,
 * exceto a semente, impede o startup.
 */
public final class FrozenManifestVerifier {

    private FrozenManifestVerifier() {
    }

    public static void verify(GenerationSettings effective, Properties manifest, byte[] template) {
        List<String> divergent = new ArrayList<>();
        compare(divergent, manifest, "prompt.version", effective.promptVersion());
        compare(divergent, manifest, "prompt.resource", effective.promptResource());
        compare(divergent, manifest, "prompt.sha256", template == null ? null : sha256(template));
        compare(divergent, manifest, "llm.model", effective.llmModel());
        compare(divergent, manifest, "embedding.model", effective.embeddingModel());
        compareNumber(divergent, manifest, "top-k", effective.topK());
        compareNumber(divergent, manifest, "temperature", effective.temperature());
        compareNumber(divergent, manifest, "timeout-ms",
                effective.timeout() == null ? Double.NaN : effective.timeout().toMillis());
        fail(divergent);
    }

    /** Fatores exclusivos do braço hospedado ({@code frozen-runtime-hosted.properties}). */
    public static void verifyHosted(
            String provider, String reasoningEffort, int maxCompletionTokens, boolean sendSeed,
            Properties manifest) {
        List<String> divergent = new ArrayList<>();
        compare(divergent, manifest, "llm.provider", provider);
        compare(divergent, manifest, "llm.reasoning-effort", reasoningEffort);
        compareNumber(divergent, manifest, "llm.max-completion-tokens", maxCompletionTokens);
        compare(divergent, manifest, "llm.send-seed", Boolean.toString(sendSeed));
        fail(divergent);
    }

    public static void verifyPollInterval(Duration effective, Properties manifest) {
        List<String> divergent = new ArrayList<>();
        compareNumber(divergent, manifest, "poll-interval-ms",
                effective == null ? Double.NaN : effective.toMillis());
        fail(divergent);
    }

    /** SHA-256 das linhas {@code chave=valor} ordenadas do manifesto, com a semente efetiva. */
    public static String fingerprint(Properties manifest, long effectiveSeed) {
        TreeMap<String, String> lines = new TreeMap<>();
        manifest.stringPropertyNames().forEach(name -> lines.put(name, manifest.getProperty(name).trim()));
        lines.put("seed", Long.toString(effectiveSeed));
        StringBuilder text = new StringBuilder();
        lines.forEach((key, value) -> text.append(key).append('=').append(value).append('\n'));
        return sha256(text.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 não está disponível", exception);
        }
    }

    private static void compare(List<String> divergent, Properties manifest, String key, String actual) {
        String expected = manifest.getProperty(key);
        if (expected == null || !Objects.equals(expected.trim(), actual)) {
            divergent.add(key);
        }
    }

    private static void compareNumber(List<String> divergent, Properties manifest, String key, double actual) {
        String expected = manifest.getProperty(key);
        try {
            if (expected == null || Double.compare(Double.parseDouble(expected.trim()), actual) != 0) {
                divergent.add(key);
            }
        } catch (NumberFormatException exception) {
            divergent.add(key);
        }
    }

    private static void fail(List<String> divergent) {
        if (!divergent.isEmpty()) {
            throw new IllegalStateException(
                    "A configuração efetiva diverge do manifesto congelado nos fatores: "
                            + String.join(", ", divergent));
        }
    }
}
