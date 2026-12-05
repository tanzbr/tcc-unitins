package br.edu.unitins.tcc.alerta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.integrations.wazuh.WazuhAlertDto;
import br.edu.unitins.tcc.integrations.wazuh.WazuhAlertQuery;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

class WazuhAlertSourceAdapterTest {

    @Test
    void overlapsCursorAndSanitizesUntrustedAlertPayload() {
        Instant cursor = Instant.parse("2026-08-07T12:00:00Z");
        CapturingAlertQuery query = new CapturingAlertQuery(List.of(new WazuhAlertDto(
                "wazuh-001",
                Instant.parse("2026-08-07T12:00:01Z"),
                "5763",
                12,
                "Tentativas de autenticação excedidas",
                "001",
                new JsonObject()
                        .put("agent", new JsonObject().put("id", "001"))
                        .put("authorization", "Bearer secret")
                        .put("nested", new JsonArray().add(new JsonObject()
                                .put("password", "secret")
                                .put("sourceIp", "198.51.100.77"))))));
        WazuhAlertSourceAdapter adapter = new WazuhAlertSourceAdapter(query);

        IncomingAlert alert = adapter.fetchAfter(cursor).getFirst();

        assertEquals(cursor.minusSeconds(1), query.cursor);
        assertEquals("wazuh-001", alert.externalId());
        assertEquals("001", alert.agentId());
        assertFalse(alert.payload().containsKey("authorization"));
        JsonObject nested = alert.payload().getJsonArray("nested").getJsonObject(0);
        assertFalse(nested.containsKey("password"));
        assertEquals("198.51.100.77", nested.getString("sourceIp"));
    }

    private static final class CapturingAlertQuery implements WazuhAlertQuery {
        private final List<WazuhAlertDto> result;
        private Instant cursor;

        private CapturingAlertQuery(List<WazuhAlertDto> result) {
            this.result = result;
        }

        @Override
        public List<WazuhAlertDto> alertsAfter(Instant cursor) {
            this.cursor = cursor;
            return result;
        }
    }
}
