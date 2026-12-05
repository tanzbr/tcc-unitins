package br.edu.unitins.tcc.alerta;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import br.edu.unitins.tcc.integrations.wazuh.WazuhAlertDto;
import br.edu.unitins.tcc.integrations.wazuh.WazuhAlertQuery;
import io.quarkus.arc.profile.IfBuildProfile;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
@IfBuildProfile("prod")
public class WazuhAlertSourceAdapter implements AlertSourcePort {

    private static final Set<String> SENSITIVE_KEY_FRAGMENTS = Set.of(
            "authorization",
            "credential",
            "password",
            "secret",
            "token");

    private final WazuhAlertQuery query;

    @Inject
    public WazuhAlertSourceAdapter(WazuhAlertQuery query) {
        this.query = query;
    }

    @Override
    public List<IncomingAlert> fetchAfter(Instant cursor) {
        Instant safeCursor = cursor == null ? Instant.EPOCH : cursor.minusSeconds(1);
        return query.alertsAfter(safeCursor).stream()
                .map(WazuhAlertSourceAdapter::normalize)
                .toList();
    }

    /** Normaliza e remove chaves sensíveis do payload, como no polling. */
    public static IncomingAlert normalize(WazuhAlertDto alert) {
        return new IncomingAlert(
                alert.externalId(),
                alert.occurredAt(),
                alert.level(),
                alert.ruleId(),
                alert.description(),
                alert.agentId(),
                sanitized(alert.payload()));
    }

    /** Remove chaves sensíveis do payload, como no polling. */
    public static JsonObject sanitized(JsonObject payload) {
        @SuppressWarnings("unchecked")
        Map<String, Object> sanitized = (Map<String, Object>) sanitizeValue(payload.getMap());
        return new JsonObject(sanitized);
    }

    private static Object sanitizeValue(Object value) {
        if (value instanceof JsonObject object) {
            return sanitizeValue(object.getMap());
        }
        if (value instanceof JsonArray array) {
            return sanitizeValue(array.getList());
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                if (!sensitive(key)) {
                    sanitized.put(key, sanitizeValue(entry.getValue()));
                }
            }
            return sanitized;
        }
        if (value instanceof List<?> list) {
            List<Object> sanitized = new ArrayList<>(list.size());
            for (Object item : list) {
                sanitized.add(sanitizeValue(item));
            }
            return sanitized;
        }
        return value;
    }

    private static boolean sensitive(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return SENSITIVE_KEY_FRAGMENTS.stream().anyMatch(normalized::contains);
    }
}
