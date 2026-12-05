package br.edu.unitins.tcc.integrations.ollama;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import br.edu.unitins.tcc.integrations.llm.ChatMetadata;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

public final class OllamaDtos {

    private OllamaDtos() {
    }

    public record ChatMessage(String role, String content) {
    }

    public record ChatRequest(
            List<ChatMessage> messages,
            Map<String, JsonObject> allowedActions,
            List<UUID> allowedHistoricalCaseIds,
            String requiredClassification) {
        public ChatRequest {
            messages = messages == null ? List.of() : List.copyOf(messages);
            allowedActions = allowedActions == null ? Map.of() : allowedActions.entrySet().stream()
                    .collect(java.util.stream.Collectors.toUnmodifiableMap(
                            Map.Entry::getKey,
                            entry -> entry.getValue() == null ? new JsonObject() : entry.getValue().copy()));
            allowedHistoricalCaseIds = allowedHistoricalCaseIds == null
                    ? List.of()
                    : List.copyOf(allowedHistoricalCaseIds);
        }

        public ChatRequest(List<ChatMessage> messages) {
            this(messages, Map.of(), List.of(), null);
        }

        public ChatRequest(
                List<ChatMessage> messages,
                Map<String, JsonObject> allowedActions,
                List<UUID> allowedHistoricalCaseIds) {
            this(messages, allowedActions, allowedHistoricalCaseIds, null);
        }

        public Set<String> allowedActionSlugs() {
            return allowedActions.keySet();
        }
    }

    public record ChatOptions(double temperature, long seed) {
    }

    public record ChatApiRequest(
            String model,
            List<ChatMessage> messages,
            Object format,
            ChatOptions options,
            boolean stream) {
    }

    public static JsonObject recommendationFormat(
            Map<String, JsonObject> allowedActions,
            List<UUID> allowedHistoricalCaseIds,
            String requiredClassification) {
        Set<String> allowedActionSlugs = allowedActions == null ? Set.of() : allowedActions.keySet();
        List<String> slugs = new java.util.ArrayList<>();
        slugs.add("");
        if (allowedActionSlugs != null) {
            slugs.addAll(allowedActionSlugs.stream().sorted().toList());
        }
        List<String> historicalIds = allowedHistoricalCaseIds == null
                ? List.of()
                : allowedHistoricalCaseIds.stream().map(UUID::toString).sorted().toList();
        JsonObject actionSlug = new JsonObject().put("type", "string");
        actionSlug.put("enum", new JsonArray(slugs));
        JsonObject historicalCaseIds = new JsonObject()
                .put("type", "array")
                .put("items", new JsonObject().put("type", "string"));
        if (historicalIds.isEmpty()) {
            historicalCaseIds.put("maxItems", 0);
        } else {
            historicalCaseIds.getJsonObject("items").put("enum", new JsonArray(historicalIds));
        }
        List<String> types = new java.util.ArrayList<>();
        types.add("INFORMATIVE");
        if (allowedActionSlugs != null
                && allowedActionSlugs.stream().anyMatch(slug -> !"notificar-analistas".equals(slug))) {
            types.add("WITH_ACTION");
        }
        if (allowedActionSlugs != null && allowedActionSlugs.contains("notificar-analistas")) {
            types.add("WITH_NOTIFICATION");
        }
        JsonObject parameters = new JsonObject().put("type", "object");
        if (allowedActionSlugs.isEmpty()) {
            parameters
                    .put("properties", new JsonObject())
                    .put("additionalProperties", false);
        } else if (allowedActionSlugs.size() == 1) {
            JsonObject catalogSchema = allowedActions.get(allowedActionSlugs.iterator().next());
            if (catalogSchema != null && !catalogSchema.isEmpty()) {
                parameters = catalogSchema.copy();
            }
        }
        List<String> classifications = requiredClassification == null || requiredClassification.isBlank()
                ? List.of("LOW", "MEDIUM", "HIGH", "CRITICAL")
                : List.of(requiredClassification);
        return new JsonObject()
                .put("type", "object")
                .put("additionalProperties", false)
                .put("required", new JsonArray(List.of(
                        "type", "classification", "summary", "rationale",
                        "actionSlug", "parameters", "historicalCaseIds")))
                .put("properties", new JsonObject()
                        .put("type", new JsonObject()
                                .put("type", "string")
                                .put("enum", new JsonArray(types)))
                        .put("classification", new JsonObject()
                                .put("type", "string")
                                .put("enum", new JsonArray(classifications)))
                        .put("summary", new JsonObject().put("type", "string").put("minLength", 1))
                        .put("rationale", new JsonObject().put("type", "string").put("minLength", 1))
                        .put("actionSlug", actionSlug)
                        .put("parameters", parameters)
                        .put("historicalCaseIds", historicalCaseIds));
    }

    public static JsonObject recommendationFormat(
            Map<String, JsonObject> allowedActions,
            List<UUID> allowedHistoricalCaseIds) {
        return recommendationFormat(allowedActions, allowedHistoricalCaseIds, null);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatApiResponse(
            String model,
            ChatMessage message,
            @JsonProperty("prompt_eval_count") Integer promptEvalCount,
            @JsonProperty("eval_count") Integer evalCount,
            @JsonProperty("done_reason") String doneReason) {

        public ChatApiResponse(String model, ChatMessage message) {
            this(model, message, null, null, null);
        }
    }

    public record ChatResult(String rawResponse, ChatMetadata metadata) {

        public ChatResult(String rawResponse) {
            this(rawResponse, null);
        }
    }

    public record EmbedApiRequest(String model, String input) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EmbedApiResponse(List<float[]> embeddings) {
    }
}
