package br.edu.unitins.tcc.recomendacao;

import io.vertx.core.json.JsonObject;

public record RecommendationEvidence(
        String modelName,
        String promptVersion,
        String promptText,
        String promptHash,
        JsonObject modelParameters,
        JsonObject retrievedContext,
        String rawResponse,
        String errorCode,
        String configFingerprint,
        JsonObject generationMetadata) {

    public RecommendationEvidence(
            String modelName, String promptVersion, String promptText, String promptHash,
            JsonObject modelParameters, JsonObject retrievedContext, String rawResponse, String errorCode) {
        this(modelName, promptVersion, promptText, promptHash, modelParameters,
                retrievedContext, rawResponse, errorCode, null);
    }

    public RecommendationEvidence(
            String modelName, String promptVersion, String promptText, String promptHash,
            JsonObject modelParameters, JsonObject retrievedContext, String rawResponse, String errorCode,
            String configFingerprint) {
        this(modelName, promptVersion, promptText, promptHash, modelParameters,
                retrievedContext, rawResponse, errorCode, configFingerprint, null);
    }

    public RecommendationEvidence {
        modelParameters = modelParameters == null ? null : modelParameters.copy();
        retrievedContext = retrievedContext == null ? null : retrievedContext.copy();
        generationMetadata = generationMetadata == null ? null : generationMetadata.copy();
    }

    @Override
    public JsonObject modelParameters() {
        return modelParameters == null ? null : modelParameters.copy();
    }

    @Override
    public JsonObject retrievedContext() {
        return retrievedContext == null ? null : retrievedContext.copy();
    }

    /** Provedor, modelo devolvido, tokens e modo do schema; fora do parser e dos goldens. */
    @Override
    public JsonObject generationMetadata() {
        return generationMetadata == null ? null : generationMetadata.copy();
    }
}
