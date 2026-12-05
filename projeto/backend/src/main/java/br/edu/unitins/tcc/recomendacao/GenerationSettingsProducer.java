package br.edu.unitins.tcc.recomendacao;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Properties;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import br.edu.unitins.tcc.integrations.llm.LlmProvider;
import br.edu.unitins.tcc.integrations.openai.OpenAiConfig;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * Lê {@code tcc.llm.*}, verifica o manifesto congelado no startup e publica a configuração
 * efetiva. Divergência em qualquer fator exceto a semente impede o boot. O manifesto depende do
 * provedor de chat: {@code frozen-runtime.properties} (Ollama) ou
 * {@code frozen-runtime-hosted.properties} (OpenAI, ADR-012). O boot não chama a OpenAI. O prompt
 * {@code recommendation-v6} (ADR-013) tem manifestos próprios com o sufixo {@code -v6}.
 */
@ApplicationScoped
public class GenerationSettingsProducer {

    private static final Logger LOG = Logger.getLogger(GenerationSettingsProducer.class);
    static final String MANIFEST = "/frozen-runtime.properties";
    static final String HOSTED_MANIFEST = "/frozen-runtime-hosted.properties";
    static final String PROMPT_V6 = "recommendation-v6";

    @ConfigProperty(name = "tcc.llm.provider")
    String provider;
    @Inject
    OpenAiConfig hosted;

    @ConfigProperty(name = "tcc.llm.model")
    String llmModel;
    @ConfigProperty(name = "tcc.llm.embedding-model")
    String embeddingModel;
    @ConfigProperty(name = "tcc.llm.prompt-version")
    String promptVersion;
    @ConfigProperty(name = "tcc.llm.top-k")
    int topK;
    @ConfigProperty(name = "tcc.llm.temperature")
    double temperature;
    @ConfigProperty(name = "tcc.llm.seed")
    long seed;
    @ConfigProperty(name = "tcc.llm.timeout")
    Duration timeout;
    @ConfigProperty(name = "tcc.wazuh.poll-interval")
    Duration pollInterval;

    void onStart(@Observes StartupEvent event, GenerationSettings settings) {
        if (!settings.primarySeed()) {
            LOG.infof("Semente efetiva %d, diferente da principal %d; fingerprint %s",
                    settings.seed(), GenerationSettings.PRIMARY_SEED, settings.configFingerprint());
        }
    }

    @Produces
    @Singleton
    GenerationSettings settings() {
        LlmProvider chatProvider = LlmProvider.of(provider);
        Properties manifest = loadManifest(manifestFor(chatProvider, promptVersion));
        String promptResource = "/prompts/" + promptVersion + ".txt";
        byte[] template = resource(promptResource);
        GenerationSettings settings = new GenerationSettings(
                llmModel, embeddingModel, promptVersion, promptResource,
                template == null ? null : new String(template, StandardCharsets.UTF_8),
                topK, temperature, seed, timeout,
                FrozenManifestVerifier.fingerprint(manifest, seed));
        FrozenManifestVerifier.verify(settings, manifest, template);
        if (chatProvider == LlmProvider.OPENAI) {
            FrozenManifestVerifier.verifyHosted(
                    chatProvider.id(), hosted.reasoningEffort(), hosted.maxCompletionTokens(), hosted.sendSeed(),
                    manifest);
        }
        FrozenManifestVerifier.verifyPollInterval(pollInterval, manifest);
        return settings;
    }

    /** Outra versão do prompt cai no manifesto do v5 e o boot falha em {@code prompt.version}. */
    static String manifestFor(LlmProvider chatProvider, String promptVersion) {
        String manifest = chatProvider == LlmProvider.OPENAI ? HOSTED_MANIFEST : MANIFEST;
        return PROMPT_V6.equals(promptVersion) ? manifest.replace(".properties", "-v6.properties") : manifest;
    }

    static Properties loadManifest() {
        return loadManifest(MANIFEST);
    }

    static Properties loadManifest(String path) {
        try (InputStream stream = GenerationSettingsProducer.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Manifesto congelado não encontrado: " + path);
            }
            Properties properties = new Properties();
            properties.load(stream);
            return properties;
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível ler o manifesto congelado", exception);
        }
    }

    private static byte[] resource(String path) {
        try (InputStream stream = GenerationSettingsProducer.class.getResourceAsStream(path)) {
            return stream == null ? null : stream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível ler o recurso " + path, exception);
        }
    }
}
