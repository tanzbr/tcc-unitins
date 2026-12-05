package br.edu.unitins.tcc.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

class PersistentJsonTest {

    @Test
    void conversionIsNullPreserving() {
        assertNull(PersistentJson.toMap(null));
        assertNull(PersistentJson.toJsonObject(null));
    }

    @Test
    void conversionDeeplyIsolatesBothBoundaries() {
        JsonObject input = nestedSnapshot();
        Map<String, Object> stored = PersistentJson.toMap(input);

        nestedValue(input).put("state", "alterado-na-entrada");
        assertEquals("original", nestedValue(PersistentJson.toJsonObject(stored)).getString("state"));

        JsonObject output = PersistentJson.toJsonObject(stored);
        nestedValue(output).put("state", "alterado-na-saida");
        assertEquals("original", nestedValue(PersistentJson.toJsonObject(stored)).getString("state"));
    }

    private static JsonObject nestedSnapshot() {
        return new JsonObject().put("events", new JsonArray()
                .add(new JsonObject().put("state", "original")));
    }

    private static JsonObject nestedValue(JsonObject snapshot) {
        return snapshot.getJsonArray("events").getJsonObject(0);
    }
}
