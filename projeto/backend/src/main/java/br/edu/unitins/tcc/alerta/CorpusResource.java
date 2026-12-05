package br.edu.unitins.tcc.alerta;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/corpus")
@Produces(MediaType.APPLICATION_JSON)
public class CorpusResource {

    @Inject
    CorpusImportService service;

    /** Recebe o lote como corpo JSON; 201 com alertas novos, 200 idempotente, 409 conflito, 400 inválido. */
    @POST
    @Path("/importacao")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response importBatch(byte[] content) {
        CorpusImportResult result = service.importBatch(content);
        return Response.status(result.created() > 0 ? Response.Status.CREATED : Response.Status.OK)
                .entity(result)
                .build();
    }
}
