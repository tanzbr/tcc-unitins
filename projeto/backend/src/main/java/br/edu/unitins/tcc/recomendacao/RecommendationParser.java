package br.edu.unitins.tcc.recomendacao;

import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import br.edu.unitins.tcc.acao.ActionParameterValidator;
import br.edu.unitins.tcc.shared.RecommendationType;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class RecommendationParser {

    private static final Set<String> CLASSIFICATIONS = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final String NOTIFICATION_SLUG = "notificar-analistas";

    private final ObjectMapper objectMapper;
    private final ActionParameterValidator parameterValidator;

    @Inject
    public RecommendationParser(ObjectMapper objectMapper, ActionParameterValidator parameterValidator) {
        this.objectMapper = objectMapper;
        this.parameterValidator = parameterValidator;
    }

    public RecommendationDraft parse(String rawJson, Set<String> activeSlugs) {
        RecommendationSchema schema = deserialize(rawJson);
        requireFields(schema);
        RecommendationType type = type(schema.type());
        JsonObject parameters = schema.parameters() == null ? null : new JsonObject(schema.parameters());
        validateContract(type, schema.actionSlug(), parameters, activeSlugs == null ? Set.of() : activeSlugs);
        String normalizedSlug = type == RecommendationType.INFORMATIVO ? null : schema.actionSlug();
        JsonObject normalizedParameters = type == RecommendationType.INFORMATIVO ? null : parameters;
        return new RecommendationDraft(
                type,
                schema.classification(),
                schema.summary().trim(),
                schema.rationale().trim(),
                normalizedSlug,
                normalizedParameters,
                schema.historicalCaseIds(),
                rawJson,
                null,
                null,
                null);
    }

    private RecommendationSchema deserialize(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw error("MALFORMED_JSON", "A resposta do modelo não contém JSON");
        }
        try {
            return objectMapper.readValue(rawJson, RecommendationSchema.class);
        } catch (UnrecognizedPropertyException exception) {
            throw new RecommendationParseException(
                    "UNKNOWN_FIELD", "A resposta contém um campo não permitido", exception);
        } catch (JsonProcessingException exception) {
            throw new RecommendationParseException(
                    "MALFORMED_JSON", "A resposta do modelo não é um JSON válido", exception);
        }
    }

    private static void requireFields(RecommendationSchema schema) {
        if (schema == null
                || blank(schema.type())
                || blank(schema.classification())
                || blank(schema.summary())
                || blank(schema.rationale())
                || schema.historicalCaseIds() == null) {
            throw error("MISSING_FIELD", "A resposta não contém todos os campos obrigatórios");
        }
        if (!CLASSIFICATIONS.contains(schema.classification())) {
            throw error("UNKNOWN_CLASSIFICATION", "A classificação não pertence ao contrato");
        }
    }

    private static RecommendationType type(String wireType) {
        return switch (wireType) {
            case "WITH_ACTION" -> RecommendationType.COM_ACAO;
            case "WITH_NOTIFICATION" -> RecommendationType.COM_NOTIFICACAO;
            case "INFORMATIVE" -> RecommendationType.INFORMATIVO;
            default -> throw error("UNKNOWN_TYPE", "O tipo de recomendação não pertence ao contrato");
        };
    }

    private void validateContract(
            RecommendationType type,
            String actionSlug,
            JsonObject parameters,
            Set<String> activeSlugs) {
        if (type == RecommendationType.INFORMATIVO) {
            boolean noSlug = actionSlug == null || actionSlug.isBlank();
            boolean noParameters = parameters == null || parameters.isEmpty();
            if (!noSlug || !noParameters) {
                throw error("INVALID_TYPE_CONTRACT", "Recomendação informativa não pode conter ação");
            }
            return;
        }
        if (blank(actionSlug) || parameters == null) {
            throw error("MISSING_FIELD", "A recomendação acionável não contém slug e parâmetros");
        }
        if ((type == RecommendationType.COM_NOTIFICACAO) != NOTIFICATION_SLUG.equals(actionSlug)) {
            throw error("INVALID_TYPE_CONTRACT", "O slug não corresponde ao tipo de recomendação");
        }
        if (!activeSlugs.contains(actionSlug)) {
            throw error("INACTIVE_ACTION", "A ação sugerida não está ativa no catálogo");
        }
        try {
            parameterValidator.validate(actionSlug, parameters);
        } catch (RuntimeException exception) {
            throw new RecommendationParseException(
                    "INVALID_ACTION_PARAMETERS", "Os parâmetros sugeridos não atendem ao catálogo", exception);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static RecommendationParseException error(String code, String message) {
        return new RecommendationParseException(code, message);
    }
}
