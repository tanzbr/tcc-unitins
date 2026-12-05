package br.edu.unitins.tcc.integrations.wazuh;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

import io.vertx.core.json.JsonObject;

public final class WazuhIndexerDtos {

    private WazuhIndexerDtos() {
    }

    public record SearchResponse(SearchHits hits) {
    }

    public record SearchHits(List<SearchHit> hits) {
    }

    public record SearchHit(
            @JsonProperty("_id") String indexId,
            @JsonProperty("_source") JsonObject source,
            List<Object> sort) {
    }
}
