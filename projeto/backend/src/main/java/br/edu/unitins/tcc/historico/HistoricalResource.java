package br.edu.unitins.tcc.historico;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/historico")
@Produces(MediaType.APPLICATION_JSON)
public class HistoricalResource {

    @Inject
    HistoricalImportService service;

    /** Recebe o arquivo histórico versionado como corpo JSON; 201 criado, 200 idempotente, 409 conflito. */
    @POST
    @Path("/importacao")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response importFile(byte[] content) {
        HistoricalImportResult result = service.importFile(content);
        return Response.status(result.created() ? Response.Status.CREATED : Response.Status.OK)
                .entity(result)
                .build();
    }
}
