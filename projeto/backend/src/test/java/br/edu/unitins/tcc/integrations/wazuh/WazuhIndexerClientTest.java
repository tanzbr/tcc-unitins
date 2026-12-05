package br.edu.unitins.tcc.integrations.wazuh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.integrations.wazuh.WazuhIndexerDtos.SearchHit;
import br.edu.unitins.tcc.integrations.wazuh.WazuhIndexerDtos.SearchHits;
import br.edu.unitins.tcc.integrations.wazuh.WazuhIndexerDtos.SearchResponse;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

class WazuhIndexerClientTest {

    @Test
    void queriesAllPagesAfterCursorWithStableSort() {
        Instant cursor = Instant.parse("2026-08-07T12:00:00Z");
        SearchHit first = hit("index-id-1", "wazuh-001", "2026-08-07T12:00:01.000Z");
        SearchHit second = hit("index-id-2", "wazuh-002", "2026-08-07T12:00:02.000Z");
        FakeIndexerRestClient rest = new FakeIndexerRestClient(
                response(first, second),
                response());
        WazuhIndexerClient client = new WazuhIndexerClient(rest, config());

        List<WazuhAlertDto> alerts = client.alertsAfter(cursor);

        assertEquals(List.of("wazuh-001", "wazuh-002"),
                alerts.stream().map(WazuhAlertDto::externalId).toList());
        JsonObject firstRequest = rest.requests.get(0);
        assertEquals("2026-08-07T12:00:00Z",
                firstRequest.getJsonObject("query")
                        .getJsonObject("range")
                        .getJsonObject("timestamp")
                        .getString("gte"));
        assertEquals(new JsonArray()
                .add(new JsonObject().put("timestamp", "asc"))
                .add(new JsonObject().put("_id", "asc")), firstRequest.getJsonArray("sort"));
        assertEquals(new JsonArray().add("2026-08-07T12:00:02.000Z").add("index-id-2"),
                rest.requests.get(1).getJsonArray("search_after"));
    }

    @Test
    void failsWhenTheIndexerResponseIsStructurallyInvalid() {
        WazuhIndexerClient client = new WazuhIndexerClient(
                new FakeIndexerRestClient(new SearchResponse(null)), config());

        assertThrows(jakarta.ws.rs.ServiceUnavailableException.class,
                () -> client.alertsAfter(Instant.parse("2026-08-07T12:00:00Z")));
    }

    private static SearchHit hit(String indexId, String externalId, String timestamp) {
        return new SearchHit(
                indexId,
                new JsonObject()
                        .put("id", externalId)
                        .put("timestamp", timestamp)
                        .put("rule", new JsonObject()
                                .put("id", "5763")
                                .put("level", 12)
                                .put("description", "Tentativas de autenticação excedidas"))
                        .put("agent", new JsonObject().put("id", "001")),
                List.of(timestamp, indexId));
    }

    private static SearchResponse response(SearchHit... hits) {
        return new SearchResponse(new SearchHits(List.of(hits)));
    }

    private static WazuhIndexerConfig config() {
        return new WazuhIndexerConfig() {
            @Override
            public java.util.Optional<URI> baseUrl() {
                return java.util.Optional.of(URI.create("https://indexer.example:9200"));
            }

            @Override
            public java.util.Optional<String> username() {
                return java.util.Optional.of("reader");
            }

            @Override
            public java.util.Optional<String> password() {
                return java.util.Optional.of("reader-password");
            }

            @Override
            public Duration connectTimeout() {
                return Duration.ofSeconds(2);
            }

            @Override
            public Duration readTimeout() {
                return Duration.ofSeconds(5);
            }

            @Override
            public int pageSize() {
                return 2;
            }

            @Override
            public boolean verifyTls() {
                return true;
            }
        };
    }

    private static final class FakeIndexerRestClient implements WazuhIndexerRestClient {
        private final Deque<SearchResponse> responses = new ArrayDeque<>();
        private final List<JsonObject> requests = new ArrayList<>();

        private FakeIndexerRestClient(SearchResponse... responses) {
            this.responses.addAll(List.of(responses));
        }

        @Override
        public SearchResponse search(String authorization, JsonObject request) {
            requests.add(request.copy());
            return responses.removeFirst();
        }
    }
}
