package br.edu.unitins.tcc.decisao;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/recomendacoes/{id}/decisao")
@Produces(MediaType.APPLICATION_JSON)
public class DecisionResource {

    @Inject
    DecideRecommendationUseCase useCase;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response decide(@PathParam("id") UUID recommendationId, DecisionRequest request) {
        return Response.status(Response.Status.CREATED)
                .entity(DecisionView.of(useCase.decide(recommendationId, request)))
                .build();
    }
}
