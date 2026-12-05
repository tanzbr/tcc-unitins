package br.edu.unitins.tcc.integrations.openai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.integrations.ollama.OllamaDtos;
import io.vertx.core.json.JsonObject;

class StrictSchemaTest {

    @Test
    void semAcoesEhCompativelESoPerdeMinLength() {
        JsonObject schema = OllamaDtos.recommendationFormat(Map.of(), List.of(), "MEDIUM");

        JsonObject strict = StrictSchema.translate(schema).orElseThrow();

        JsonObject expected = schema.copy();
        expected.getJsonObject("properties").getJsonObject("summary").remove("minLength");
        expected.getJsonObject("properties").getJsonObject("rationale").remove("minLength");
        assertEquals(expected, strict);
        assertTrue(schema.encode().contains("minLength"), "o schema original não pode ser alterado");
    }

    @Test
    void objetoLivreNaoTemTraducaoEstrita() {
        assertTrue(StrictSchema.translate(new JsonObject().put("type", "object")
                .put("additionalProperties", false).put("required", new io.vertx.core.json.JsonArray().add("p"))
                .put("properties", new JsonObject().put("p", new JsonObject().put("type", "object"))))
                .isEmpty());
    }

    @Test
    void propriedadeOpcionalNaoTemTraducaoEstrita() {
        assertTrue(StrictSchema.translate(new JsonObject().put("type", "object")
                .put("additionalProperties", false).put("required", new io.vertx.core.json.JsonArray())
                .put("properties", new JsonObject().put("p", new JsonObject().put("type", "string"))))
                .isEmpty());
    }
}
