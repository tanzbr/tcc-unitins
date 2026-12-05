package br.edu.unitins.tcc.integrations.openai;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

/**
 * Tradução do schema do Ollama para o modo estrito do Structured Outputs. O modo estrito exige,
 * em todo objeto, {@code properties}, {@code additionalProperties: false} e todas as propriedades
 * em {@code required}. Se o schema atende, a única mudança é retirar {@code minLength} (palavra não
 * aceita no modo estrito; o parser continua recusando texto vazio). Se não atende (objeto livre
 * {@code {"type":"object"}}), não há tradução estrita e o schema segue intacto com {@code strict=false}.
 */
final class StrictSchema {

    static final Set<String> REMOVED_KEYWORDS = Set.of("minLength");

    private StrictSchema() {
    }

    static Optional<JsonObject> translate(JsonObject schema) {
        if (!compatible(schema)) {
            return Optional.empty();
        }
        JsonObject copy = schema.copy();
        strip(copy);
        return Optional.of(copy);
    }

    private static boolean compatible(JsonObject node) {
        if ("object".equals(node.getValue("type"))) {
            if (!(node.getValue("properties") instanceof JsonObject properties)
                    || !Boolean.FALSE.equals(node.getValue("additionalProperties"))) {
                return false;
            }
            Set<Object> requiredNames = node.getValue("required") instanceof JsonArray array
                    ? new HashSet<>(array.getList())
                    : Set.of();
            if (!requiredNames.equals(properties.fieldNames())) {
                return false;
            }
            for (String name : properties.fieldNames()) {
                if (!(properties.getValue(name) instanceof JsonObject child) || !compatible(child)) {
                    return false;
                }
            }
        }
        if (node.getValue("items") instanceof JsonObject items) {
            return compatible(items);
        }
        return true;
    }

    private static void strip(JsonObject node) {
        REMOVED_KEYWORDS.forEach(node::remove);
        if (node.getValue("properties") instanceof JsonObject properties) {
            for (String name : properties.fieldNames()) {
                strip(properties.getJsonObject(name));
            }
        }
        if (node.getValue("items") instanceof JsonObject items) {
            strip(items);
        }
    }
}
