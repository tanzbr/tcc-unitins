package br.edu.unitins.tcc.historico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertOrigin;
import io.vertx.core.json.JsonObject;

class AlertCanonicalTextTest {

    @Test
    void canonicalizesAllowedFieldsIndependentlyOfJsonOrderAndRemovesSecrets() {
        JsonObject firstPayload = new JsonObject()
                .put("data", new JsonObject()
                        .put("srcip", "198.51.100.23")
                        .put("dstuser", "alice")
                        .put("password", "segredo"))
                .put("token", "não pode aparecer");
        JsonObject secondPayload = new JsonObject()
                .put("token", "outro segredo")
                .put("data", new JsonObject()
                        .put("password", "diferente")
                        .put("dstuser", "alice")
                        .put("srcip", "198.51.100.23"));

        CanonicalAlertText first = AlertCanonicalText.from(alert(firstPayload));
        CanonicalAlertText second = AlertCanonicalText.from(alert(secondPayload));

        assertEquals(first.text(), second.text());
        assertEquals(first.sha256(), second.sha256());
        assertTrue(first.text().contains("198.51.100.23"));
        assertTrue(first.text().contains("alice"));
        assertFalse(first.text().contains("segredo"));
        assertFalse(first.text().contains("token"));
        assertFalse(first.text().contains("prompt"));
    }

    private static AlertEntity alert(JsonObject payload) {
        Instant now = Instant.parse("2026-08-08T12:00:00Z");
        return new AlertEntity(
                UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
                "canonical-1", AlertOrigin.WAZUH, null, "a".repeat(64), now, now,
                "5763", "001", 12, "Falhas SSH", payload, payload.encode());
    }
}
