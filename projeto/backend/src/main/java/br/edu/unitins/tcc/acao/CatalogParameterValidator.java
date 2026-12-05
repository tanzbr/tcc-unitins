package br.edu.unitins.tcc.acao;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

@ApplicationScoped
public class CatalogParameterValidator {

    private static final Set<String> OBJECT_KEYWORDS = Set.of(
            "type",
            "properties",
            "required",
            "additionalProperties");
    private static final Set<String> ARRAY_KEYWORDS = Set.of("type", "items");
    private static final Set<String> SCALAR_KEYWORDS = Set.of("type");

    public void validate(JsonObject schema, JsonObject parameters) {
        if (schema == null || parameters == null) {
            throw invalidContract();
        }

        Map<String, Object> normalizedSchema = new JsonObject(schema.encode()).getMap();
        Map<String, Object> normalizedParameters = new JsonObject(parameters.encode()).getMap();
        validateDefinition(normalizedSchema);
        if (!"object".equals(normalizedSchema.get("type"))) {
            throw invalidContract();
        }
        validateValue(normalizedSchema, normalizedParameters);
    }

    private static void validateDefinition(Map<String, Object> schema) {
        Object typeValue = schema.get("type");
        if (!(typeValue instanceof String type)) {
            throw invalidContract();
        }

        switch (type) {
            case "object" -> {
                allowOnly(schema, OBJECT_KEYWORDS);
                validateObjectDefinition(schema);
            }
            case "array" -> {
                allowOnly(schema, ARRAY_KEYWORDS);
                Map<String, Object> items = object(schema.get("items"));
                validateDefinition(items);
            }
            case "string", "integer", "number", "boolean" -> {
                allowOnly(schema, SCALAR_KEYWORDS);
            }
            default -> throw invalidContract();
        }
    }

    private static void allowOnly(Map<String, Object> schema, Set<String> supportedKeywords) {
        if (!supportedKeywords.containsAll(schema.keySet())) {
            throw invalidContract();
        }
    }

    private static void validateObjectDefinition(Map<String, Object> schema) {
        Map<String, Object> properties = object(schema.get("properties"));
        for (Object propertySchema : properties.values()) {
            validateDefinition(object(propertySchema));
        }

        if (schema.containsKey("required")) {
            List<Object> required = array(schema.get("required"));
            for (Object field : required) {
                if (!(field instanceof String name) || name.isBlank() || !properties.containsKey(name)) {
                    throw invalidContract();
                }
            }
        }

        if (schema.containsKey("additionalProperties")
                && !(schema.get("additionalProperties") instanceof Boolean)) {
            throw invalidContract();
        }
    }

    private static void validateValue(Map<String, Object> schema, Object value) {
        if (value == null) {
            throw invalidContract();
        }

        switch ((String) schema.get("type")) {
            case "object" -> validateObjectValue(schema, object(value));
            case "array" -> {
                Map<String, Object> itemSchema = object(schema.get("items"));
                for (Object item : array(value)) {
                    validateValue(itemSchema, item);
                }
            }
            case "string" -> require(value instanceof String);
            case "integer" -> require(value instanceof Byte
                    || value instanceof Short
                    || value instanceof Integer
                    || value instanceof Long
                    || value instanceof BigInteger);
            case "number" -> require(value instanceof Number);
            case "boolean" -> require(value instanceof Boolean);
            default -> throw invalidContract();
        }
    }

    private static void validateObjectValue(Map<String, Object> schema, Map<String, Object> value) {
        Map<String, Object> properties = object(schema.get("properties"));
        if (schema.containsKey("required")) {
            for (Object field : array(schema.get("required"))) {
                Object requiredValue = value.get((String) field);
                if (requiredValue == null || requiredValue instanceof String text && text.isBlank()) {
                    throw invalidContract();
                }
            }
        }

        boolean additionalProperties = Boolean.TRUE.equals(schema.get("additionalProperties"));
        for (Map.Entry<String, Object> entry : value.entrySet()) {
            Object propertySchema = properties.get(entry.getKey());
            if (propertySchema == null) {
                if (!additionalProperties || entry.getValue() == null) {
                    throw invalidContract();
                }
                continue;
            }
            validateValue(object(propertySchema), entry.getValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map<?, ?>)) {
            throw invalidContract();
        }
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> array(Object value) {
        if (!(value instanceof List<?>)) {
            throw invalidContract();
        }
        return (List<Object>) value;
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw invalidContract();
        }
    }

    private static ClientErrorException invalidContract() {
        return new ClientErrorException(
                "Os parâmetros aprovados não atendem ao catálogo",
                Response.Status.CONFLICT);
    }
}
