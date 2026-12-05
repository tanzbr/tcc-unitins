package br.edu.unitins.tcc.historico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.recomendacao.GenerationSettingsFixtures;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.integrations.ollama.OllamaClient;

class OllamaEmbeddingAdapterTest {

    @Test
    void sendsExactNomicPayloadForDocumentAndQueryPurposes() {
        RecordingOllamaClient client = new RecordingOllamaClient();
        OllamaEmbeddingAdapter adapter = new OllamaEmbeddingAdapter(client);
        var configuration = GenerationSettingsFixtures.snapshot();
        UUID alertId = UUID.randomUUID();

        adapter.embed("{\"ruleId\":\"5763\"}", EmbeddingPurpose.DOCUMENT, alertId, configuration);
        assertEquals("search_document: {\"ruleId\":\"5763\"}", client.text);

        adapter.embed("{\"ruleId\":\"5763\"}", EmbeddingPurpose.QUERY, alertId, configuration);
        assertEquals("search_query: {\"ruleId\":\"5763\"}", client.text);
        assertEquals("nomic-embed-text:v1.5", client.model);
    }

    @Test
    void rejectsAlreadyPrefixedInputInsteadOfDoublePrefixingIt() {
        OllamaEmbeddingAdapter adapter = new OllamaEmbeddingAdapter(new RecordingOllamaClient());
        var configuration = GenerationSettingsFixtures.snapshot();
        UUID alertId = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class,
                () -> adapter.embed("search_document: alerta", EmbeddingPurpose.DOCUMENT, alertId, configuration));
        assertThrows(IllegalArgumentException.class,
                () -> adapter.embed("search_query: alerta", EmbeddingPurpose.QUERY, alertId, configuration));
        assertThrows(IllegalArgumentException.class,
                () -> adapter.embed("search_document:alerta", EmbeddingPurpose.QUERY, alertId, configuration));
        assertThrows(IllegalArgumentException.class,
                () -> adapter.embed("search_query:alerta", EmbeddingPurpose.DOCUMENT, alertId, configuration));
    }

    private static final class RecordingOllamaClient extends OllamaClient {
        private String model;
        private String text;

        private RecordingOllamaClient() {
            super(null, null);
        }

        @Override
        public float[] embed(
                String model, String text, GenerationSettings configuration, UUID alertId) {
            this.model = model;
            this.text = text;
            return new float[768];
        }
    }
}
