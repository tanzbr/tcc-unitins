package br.edu.unitins.tcc.alerta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.recomendacao.GenerationFlowTest;
import br.edu.unitins.tcc.support.OllamaStub;
import br.edu.unitins.tcc.support.TestDatabase;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@QuarkusTest
class WazuhPollingServiceTest {

    @ApplicationScoped
    public static class FakeAlertSource implements AlertSourcePort {
        private final List<IncomingAlert> alerts = new ArrayList<>();
        private final List<Instant> cursors = new ArrayList<>();

        @Override
        public synchronized List<IncomingAlert> fetchAfter(Instant cursor) {
            cursors.add(cursor);
            return List.copyOf(alerts);
        }

        public synchronized void add(IncomingAlert alert) {
            alerts.add(alert);
        }

        public synchronized List<Instant> cursors() {
            return List.copyOf(cursors);
        }

        public synchronized void clear() {
            alerts.clear();
            cursors.clear();
        }
    }

    @Inject
    WazuhPollingService polling;

    @Inject
    FakeAlertSource source;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void setUp() {
        TestDatabase.cleanOperational(dataSource);
        OllamaStub.reset(GenerationFlowTest.INFORMATIVE);
        source.clear();
    }

    @Test
    void pollingIngereAlertasWazuhGeraAoVivoEAvancaOCursorSemDuplicar() {
        source.add(alert("wazuh-poll-2", "2026-09-21T10:00:02Z"));
        source.add(alert("wazuh-poll-1", "2026-09-21T10:00:01Z"));

        polling.pollOnce();
        polling.pollOnce();

        assertEquals(List.of("wazuh-poll-1|WAZUH|ao-vivo|INFORMATIVO", "wazuh-poll-2|WAZUH|ao-vivo|INFORMATIVO"),
                TestDatabase.strings(dataSource, """
                        SELECT a.external_id || '|' || a.origin || '|' || r.run_label || '|' || r.state
                        FROM alert a JOIN recommendation r ON r.alert_id = a.id ORDER BY a.external_id
                        """));
        assertEquals(2, OllamaStub.requests().size());
        assertEquals(Instant.EPOCH, source.cursors().getFirst());
        assertEquals(Instant.parse("2026-09-21T10:00:02Z"), source.cursors().getLast());
    }

    private static IncomingAlert alert(String externalId, String occurredAt) {
        return new IncomingAlert(externalId, Instant.parse(occurredAt), 5, "5710", "sshd: invalid user", "001",
                new JsonObject().put("data", new JsonObject().put("srcip", "198.51.100.77")));
    }
}
