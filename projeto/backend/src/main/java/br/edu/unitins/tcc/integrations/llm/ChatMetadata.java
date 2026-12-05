package br.edu.unitins.tcc.integrations.llm;

import io.vertx.core.json.JsonObject;

/**
 * Metadados da resposta do provedor, gravados na evidência sem passar pelo parser. Campos nulos
 * são omitidos. {@code strictSchema} indica se o schema foi imposto na decodificação.
 */
public record ChatMetadata(
        String provider,
        String responseModel,
        String systemFingerprint,
        Integer promptTokens,
        Integer completionTokens,
        Integer reasoningTokens,
        Boolean strictSchema,
        Boolean seedSent,
        String reasoningEffort,
        String finishReason) {

    public static ChatMetadata of(LlmProvider provider) {
        return new ChatMetadata(provider.id(), null, null, null, null, null, null, null, null, null);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        put(json, "provider", provider);
        put(json, "responseModel", responseModel);
        put(json, "systemFingerprint", systemFingerprint);
        put(json, "promptTokens", promptTokens);
        put(json, "completionTokens", completionTokens);
        put(json, "reasoningTokens", reasoningTokens);
        put(json, "strictSchema", strictSchema);
        put(json, "seedSent", seedSent);
        put(json, "reasoningEffort", reasoningEffort);
        put(json, "finishReason", finishReason);
        return json;
    }

    private static void put(JsonObject json, String key, Object value) {
        if (value != null) {
            json.put(key, value);
        }
    }
}
