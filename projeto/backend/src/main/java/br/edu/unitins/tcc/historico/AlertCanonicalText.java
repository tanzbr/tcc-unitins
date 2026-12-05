package br.edu.unitins.tcc.historico;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.recomendacao.AlertSnapshot;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonObject;

public final class AlertCanonicalText {

    private static final int MAX_FIELD_LENGTH = 1024;
    private static final Set<String> ALLOWED_STRUCTURED_FIELDS = Set.of(
            "srcip", "dstip", "srcport", "dstport", "srcuser", "dstuser",
            "protocol", "command", "process", "filename", "path", "hash", "location");

    private AlertCanonicalText() {
    }

    public static CanonicalAlertText from(AlertEntity alert) {
        if (alert == null) {
            throw new IllegalArgumentException("O alerta é obrigatório para canonização");
        }
        return create(alert.getRuleId(), alert.getLevel(), alert.getDescription(), alert.getAgentId(), alert.getPayload());
    }

    public static CanonicalAlertText from(AlertSnapshot alert) {
        if (alert == null) {
            throw new IllegalArgumentException("O alerta é obrigatório para canonização");
        }
        return create(alert.ruleId(), alert.level(), alert.description(), alert.agentId(), alert.structuredData());
    }

    public static CanonicalAlertText from(
            String ruleId, int level, String description, String agentId, JsonObject payload) {
        return create(ruleId, level, description, agentId, payload);
    }

    private static CanonicalAlertText create(
            String ruleId,
            int level,
            String description,
            String agentId,
            JsonObject payload) {
        Map<String, Object> root = new TreeMap<>();
        root.put("agentId", limited(agentId));
        root.put("description", limited(description));
        root.put("level", level);
        root.put("ruleId", limited(ruleId));
        root.put("structured", allowed(payload));
        String text = Json.encode(root);
        return new CanonicalAlertText(text, sha256(text));
    }

    private static Map<String, Object> allowed(JsonObject payload) {
        Map<String, Object> result = new TreeMap<>();
        collect(payload == null ? Map.of() : payload.getMap(), result);
        return result;
    }

    private static void collect(Object value, Map<String, Object> result) {
        if (value instanceof JsonObject object) {
            collect(object.getMap(), result);
            return;
        }
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, item) -> {
                String name = String.valueOf(key);
                if (ALLOWED_STRUCTURED_FIELDS.contains(name) && scalar(item)) {
                    result.put(name, normalize(item));
                } else if (item instanceof Map<?, ?> || item instanceof JsonObject) {
                    collect(item, result);
                }
            });
        }
    }

    private static boolean scalar(Object value) {
        return value == null || value instanceof String || value instanceof Number || value instanceof Boolean;
    }

    private static Object normalize(Object value) {
        return value instanceof String text ? limited(text) : value;
    }

    private static String limited(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_FIELD_LENGTH ? value : value.substring(0, MAX_FIELD_LENGTH);
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 não está disponível", exception);
        }
    }
}
