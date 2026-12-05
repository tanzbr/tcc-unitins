package br.edu.unitins.tcc.shared;

import java.util.LinkedHashMap;
import java.util.Map;

import io.vertx.core.json.JsonObject;

public final class PersistentJson {

    private PersistentJson() {
    }

    public static Map<String, Object> toMap(JsonObject value) {
        return value == null
                ? null
                : new LinkedHashMap<>(new JsonObject(value.encode()).getMap());
    }

    public static JsonObject toJsonObject(Map<String, Object> value) {
        return value == null
                ? null
                : new JsonObject(new JsonObject(value).encode());
    }
}
