package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Properties;

import org.junit.jupiter.api.Test;

class FrozenManifestVerifierTest {

    @Test
    void valoresCongeladosPassam() {
        assertDoesNotThrow(() -> FrozenManifestVerifier.verify(settings(42L, 10), manifest(), template()));
    }

    @Test
    void sementeDiferentePassaEAlteraOFingerprint() {
        Properties manifest = manifest();
        String fingerprint42 = FrozenManifestVerifier.fingerprint(manifest, 42L);
        String fingerprint43 = FrozenManifestVerifier.fingerprint(manifest, 43L);

        assertDoesNotThrow(() -> FrozenManifestVerifier.verify(settings(43L, 10), manifest, template()));
        assertEquals(64, fingerprint42.length());
        assertNotEquals(fingerprint42, fingerprint43);
    }

    @Test
    void topKDivergenteImpedeOStartup() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> FrozenManifestVerifier.verify(settings(42L, 5), manifest(), template()));

        assertTrue(error.getMessage().contains("top-k"), error.getMessage());
    }

    @Test
    void templateComUmByteDiferenteImpedeOStartup() {
        byte[] template = template();
        template[template.length - 1] = (byte) (template[template.length - 1] ^ 1);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> FrozenManifestVerifier.verify(settings(42L, 10), manifest(), template));

        assertTrue(error.getMessage().contains("prompt.sha256"), error.getMessage());
    }

    @Test
    void manifestoHospedadoPassaComGptLunaEEsforcoNone() {
        Properties hosted = manifest("/frozen-runtime-hosted.properties");

        assertDoesNotThrow(() -> FrozenManifestVerifier.verify(settings("gpt-6-luna", 42L, 10), hosted, template()));
        assertDoesNotThrow(() -> FrozenManifestVerifier.verifyHosted("openai", "none", 2048, true, hosted));
        assertNotEquals(FrozenManifestVerifier.fingerprint(manifest(), 42L),
                FrozenManifestVerifier.fingerprint(hosted, 42L));
    }

    @Test
    void manifestoHospedadoRecusaMistralEsforcoEProvedorDivergentes() {
        Properties hosted = manifest("/frozen-runtime-hosted.properties");

        IllegalStateException model = assertThrows(IllegalStateException.class,
                () -> FrozenManifestVerifier.verify(settings(42L, 10), hosted, template()));
        IllegalStateException hostedFactors = assertThrows(IllegalStateException.class,
                () -> FrozenManifestVerifier.verifyHosted("ollama", "low", 4096, false, hosted));

        assertTrue(model.getMessage().contains("llm.model"), model.getMessage());
        assertTrue(hostedFactors.getMessage().contains("llm.provider, llm.reasoning-effort, llm.max-completion-tokens, llm.send-seed"),
                hostedFactors.getMessage());
    }

    @Test
    void manifestoHospedadoSoDivergeDoLocalNoModeloENosFatoresDoProvedor() {
        Properties local = manifest();
        Properties hosted = manifest("/frozen-runtime-hosted.properties");

        java.util.Set<String> divergent = new java.util.TreeSet<>();
        for (String key : hosted.stringPropertyNames()) {
            if (!hosted.getProperty(key).equals(local.getProperty(key))) {
                divergent.add(key);
            }
        }
        assertEquals(local.stringPropertyNames().size() + 4, hosted.stringPropertyNames().size());
        assertEquals(java.util.Set.of("llm.model", "llm.provider", "llm.reasoning-effort", "llm.max-completion-tokens",
                "llm.send-seed"), divergent);
    }

    @Test
    void manifestoEscolhidoPeloProvedorEPelaVersaoDoPrompt() {
        br.edu.unitins.tcc.integrations.llm.LlmProvider ollama = br.edu.unitins.tcc.integrations.llm.LlmProvider.OLLAMA;
        br.edu.unitins.tcc.integrations.llm.LlmProvider openai = br.edu.unitins.tcc.integrations.llm.LlmProvider.OPENAI;
        assertEquals("/frozen-runtime.properties", GenerationSettingsProducer.manifestFor(ollama, V5));
        assertEquals("/frozen-runtime-hosted.properties", GenerationSettingsProducer.manifestFor(openai, V5));
        assertEquals("/frozen-runtime-v6.properties", GenerationSettingsProducer.manifestFor(ollama, V6));
        assertEquals("/frozen-runtime-hosted-v6.properties", GenerationSettingsProducer.manifestFor(openai, V6));
        assertEquals("/frozen-runtime.properties", GenerationSettingsProducer.manifestFor(ollama, "recommendation-v4"));
        assertThrows(IllegalStateException.class,
                () -> br.edu.unitins.tcc.integrations.llm.LlmProvider.of("gemini"));
    }

    @Test
    void manifestosV6PassamComOTemplateV6() {
        Properties local = manifest("/frozen-runtime-v6.properties");
        Properties hosted = manifest("/frozen-runtime-hosted-v6.properties");

        assertDoesNotThrow(() -> FrozenManifestVerifier.verify(
                settings("mistral:7b-instruct-v0.3-q4_K_M", V6, 42L, 10), local, template(V6)));
        assertDoesNotThrow(() -> FrozenManifestVerifier.verify(settings("gpt-6-luna", V6, 42L, 10), hosted, template(V6)));
        assertDoesNotThrow(() -> FrozenManifestVerifier.verifyHosted("openai", "none", 2048, true, hosted));
    }

    @Test
    void versaoDoPromptTrocadaImpedeOStartup() {
        IllegalStateException v5NoManifestoV6 = assertThrows(IllegalStateException.class,
                () -> FrozenManifestVerifier.verify(settings(42L, 10), manifest("/frozen-runtime-v6.properties"), template()));
        IllegalStateException v6NoManifestoV5 = assertThrows(IllegalStateException.class,
                () -> FrozenManifestVerifier.verify(
                        settings("mistral:7b-instruct-v0.3-q4_K_M", V6, 42L, 10), manifest(), template(V6)));

        assertTrue(v5NoManifestoV6.getMessage().contains("prompt.version, prompt.resource, prompt.sha256"),
                v5NoManifestoV6.getMessage());
        assertTrue(v6NoManifestoV5.getMessage().contains("prompt.version, prompt.resource, prompt.sha256"),
                v6NoManifestoV5.getMessage());
    }

    @Test
    void manifestosV6SoDivergemDosV5NoPromptEMudamOFingerprint() {
        for (String base : java.util.List.of("/frozen-runtime", "/frozen-runtime-hosted")) {
            Properties v5 = manifest(base + ".properties");
            Properties v6 = manifest(base + "-v6.properties");

            java.util.Set<String> divergent = new java.util.TreeSet<>();
            for (String key : v6.stringPropertyNames()) {
                if (!v6.getProperty(key).equals(v5.getProperty(key))) {
                    divergent.add(key);
                }
            }
            assertEquals(v5.stringPropertyNames(), v6.stringPropertyNames());
            assertEquals(java.util.Set.of("prompt.version", "prompt.resource", "prompt.sha256"), divergent);
            assertNotEquals(FrozenManifestVerifier.fingerprint(v5, 42L), FrozenManifestVerifier.fingerprint(v6, 42L));
        }
    }

    private static final String V5 = "recommendation-v5";
    private static final String V6 = "recommendation-v6";

    private static GenerationSettings settings(long seed, int topK) {
        return settings("mistral:7b-instruct-v0.3-q4_K_M", seed, topK);
    }

    private static GenerationSettings settings(String model, long seed, int topK) {
        return settings(model, V5, seed, topK);
    }

    private static GenerationSettings settings(String model, String promptVersion, long seed, int topK) {
        return new GenerationSettings(
                model,
                "nomic-embed-text:v1.5",
                promptVersion,
                "/prompts/" + promptVersion + ".txt",
                new String(template(promptVersion), java.nio.charset.StandardCharsets.UTF_8),
                topK,
                0.0,
                seed,
                Duration.ofSeconds(120),
                "fingerprint");
    }

    private static Properties manifest() {
        return manifest("/frozen-runtime.properties");
    }

    private static Properties manifest(String path) {
        try (InputStream stream = FrozenManifestVerifierTest.class.getResourceAsStream(path)) {
            Properties properties = new Properties();
            properties.load(stream);
            return properties;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static byte[] template() {
        return template(V5);
    }

    private static byte[] template(String promptVersion) {
        try (InputStream stream = FrozenManifestVerifierTest.class.getResourceAsStream("/prompts/" + promptVersion + ".txt")) {
            return stream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
