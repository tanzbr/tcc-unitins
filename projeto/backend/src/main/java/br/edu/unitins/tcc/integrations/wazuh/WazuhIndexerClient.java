package br.edu.unitins.tcc.integrations.wazuh;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import br.edu.unitins.tcc.integrations.wazuh.WazuhIndexerDtos.SearchHit;
import br.edu.unitins.tcc.integrations.wazuh.WazuhIndexerDtos.SearchResponse;
import io.quarkus.arc.profile.IfBuildProfile;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ServiceUnavailableException;

@ApplicationScoped
@IfBuildProfile("prod")
public class WazuhIndexerClient implements WazuhAlertQuery {

    private final WazuhIndexerRestClient client;
    private final WazuhIndexerConfig config;

    @Inject
    public WazuhIndexerClient(WazuhIndexerRestClient client, WazuhIndexerConfig config) {
        this.client = client;
        this.config = config;
    }

    @Override
    public List<WazuhAlertDto> alertsAfter(Instant cursor) {
        List<WazuhAlertDto> alerts = new ArrayList<>();
        JsonArray searchAfter = null;
        while (true) {
            JsonObject request = request(cursor, searchAfter);
            SearchResponse response = client.search(basicAuthorization(), request);
            List<SearchHit> hits = response == null || response.hits() == null || response.hits().hits() == null
                    ? null
                    : response.hits().hits();
            if (hits == null) {
                throw new ServiceUnavailableException("O Wazuh Indexer retornou uma resposta inválida");
            }
            List<WazuhAlertDto> page = hits.stream().map(WazuhIndexerClient::toAlert).toList();
            JsonArray nextCursor = null;
            if (hits.size() >= config.pageSize()) {
                SearchHit last = hits.getLast();
                if (last.sort() == null || last.sort().isEmpty()) {
                    throw new ServiceUnavailableException("O Wazuh Indexer não informou o cursor da página");
                }
                nextCursor = new JsonArray(last.sort());
            }
            alerts.addAll(page);
            if (nextCursor == null) {
                return List.copyOf(alerts);
            }
            searchAfter = nextCursor;
        }
    }

    private JsonObject request(Instant cursor, JsonArray searchAfter) {
        JsonObject request = new JsonObject()
                .put("size", config.pageSize())
                .put("query", new JsonObject()
                        .put("range", new JsonObject()
                                .put("timestamp", new JsonObject().put("gte", cursor.toString()))))
                .put("sort", new JsonArray()
                        .add(new JsonObject().put("timestamp", "asc"))
                        .add(new JsonObject().put("_id", "asc")));
        if (searchAfter != null) {
            request.put("search_after", searchAfter);
        }
        return request;
    }

    private static WazuhAlertDto toAlert(SearchHit hit) {
        return WazuhSourceMapper.toAlert(hit == null ? null : hit.source(), hit == null ? null : hit.indexId());
    }

    private String basicAuthorization() {
        String credentials = config.username().orElse("") + ":" + config.password().orElse("");
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }
}
