package br.edu.unitins.tcc.recomendacao;

import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.CorpusImportService;
import br.edu.unitins.tcc.support.OllamaStub;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

@QuarkusTest
@TestProfile(RunResourceSeed43Test.Seed43.class)
class RunResourceSeed43Test {

    public static class Seed43 implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("tcc.llm.seed", "43", "tcc.ollama.base-url", "http://127.0.0.1:18435");
        }
    }

    @Inject
    CorpusImportService corpus;

    @Inject
    GenerationExecutor executor;

    @Inject
    GenerationSettings settings;

    @Inject
    DataSource dataSource;

    @Inject
    br.edu.unitins.tcc.historico.HistoricalImportService historical;

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
        RunResourceTest.importHistory(dataSource, historical);
    }

    @Test
    void sementeSobrescritaAlteraSoASementeEGravaSeed43() {
        RunResourceTest.importCorpus(corpus, "SYN-50");

        RunResourceTest.post("principal-42").then().statusCode(422);
        RunResourceTest.post("principal-43").then().statusCode(422);
        RunResourceTest.post("suplementar-43").then().statusCode(202).body("seed", equalTo(43));
        executor.awaitIdle(Duration.ofSeconds(30));

        assertEquals(List.of("43|43"), TestDatabase.strings(dataSource,
                "SELECT seed || '|' || (model_options->>'seed') FROM recommendation WHERE run_label = 'suplementar-43'"));
        assertEquals(43, new JsonObject(OllamaStub.requests().getFirst()).getJsonObject("options").getInteger("seed"));
        assertEquals(10, settings.topK());
        assertEquals("mistral:7b-instruct-v0.3-q4_K_M", settings.llmModel());
        assertNotEquals(FrozenManifestVerifier.fingerprint(GenerationSettingsProducer.loadManifest(), 42L),
                settings.configFingerprint());
        assertEquals(List.of(settings.configFingerprint()), TestDatabase.strings(dataSource,
                "SELECT config_fingerprint FROM recommendation WHERE run_label = 'suplementar-43'"));
    }
}
