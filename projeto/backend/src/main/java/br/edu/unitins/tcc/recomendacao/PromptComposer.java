package br.edu.unitins.tcc.recomendacao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import br.edu.unitins.tcc.historico.HistoricalCase;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PromptComposer {

    public ComposedPrompt compose(
            GenerationSettings configuration,
            AlertSnapshot alert,
            List<HistoricalCase> cases,
            CatalogSnapshot catalog) {
        if (configuration == null) {
            throw new IllegalArgumentException("A configuração runtime é obrigatória");
        }
        return compose(configuration.promptVersion(), configuration.promptText(), alert, cases, catalog);
    }

    private ComposedPrompt compose(
            String version,
            String promptTemplate,
            AlertSnapshot alert,
            List<HistoricalCase> cases,
            CatalogSnapshot catalog) {
        if (alert == null || cases == null || catalog == null) {
            throw new IllegalArgumentException("Alerta, histórico e catálogo são obrigatórios");
        }
        String text = promptTemplate
                .replace("{{ALERT}}", encode(alertData(alert)))
                .replace("{{HISTORICAL_CASES}}", encode(historicalData(cases)))
                .replace("{{ALLOWED_CATALOG}}", encode(catalogData(catalog)));
        return new ComposedPrompt(version, text, sha256(text));
    }

    private static Map<String, Object> alertData(AlertSnapshot alert) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("alertId", alert.alertId());
        data.put("ruleId", alert.ruleId());
        data.put("level", alert.level());
        data.put("description", alert.description());
        data.put("agentId", alert.agentId());
        data.put("structuredData", alert.structuredData());
        return data;
    }

    private static List<Map<String, Object>> historicalData(List<HistoricalCase> cases) {
        List<Map<String, Object>> data = new ArrayList<>();
        for (HistoricalCase historicalCase : cases) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("alertId", historicalCase.alertId());
            item.put("score", historicalCase.score());
            item.put("factualSummary", historicalCase.factualSummary());
            item.put("previousAction", historicalCase.previousAction());
            item.put("previousDecision", historicalCase.previousDecision());
            item.put("occurredAt", historicalCase.occurredAt());
            data.add(item);
        }
        return data;
    }

    private static List<Map<String, Object>> catalogData(CatalogSnapshot catalog) {
        return catalog.actions().stream()
                .sorted(Comparator.comparing(CatalogSnapshot.AllowedAction::slug))
                .map(action -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("slug", action.slug());
                    item.put("description", action.description());
                    item.put("parameterSchema", action.parameterSchema());
                    return item;
                })
                .toList();
    }

    private static String encode(Object value) {
        return Json.encode(normalize(value));
    }

    @SuppressWarnings("unchecked")
    private static Object normalize(Object value) {
        if (value instanceof JsonObject jsonObject) {
            return normalize(jsonObject.getMap());
        }
        if (value instanceof JsonArray jsonArray) {
            return normalize(jsonArray.getList());
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, item) -> sorted.put(String.valueOf(key), normalize(item)));
            return sorted;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> normalized = new ArrayList<>();
            iterable.forEach(item -> normalized.add(normalize(item)));
            return normalized;
        }
        if (value instanceof String text) {
            return text.replace("<", "&lt;").replace(">", "&gt;");
        }
        return value;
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
