package br.edu.unitins.tcc.integrations.wazuh;

import br.edu.unitins.tcc.integrations.wazuh.WazuhIndexerDtos.SearchResponse;
import io.vertx.core.json.JsonObject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface WazuhIndexerRestClient {

    @POST
    @Path("/wazuh-alerts*/_search")
    SearchResponse search(@HeaderParam("Authorization") String authorization, JsonObject request);
}
