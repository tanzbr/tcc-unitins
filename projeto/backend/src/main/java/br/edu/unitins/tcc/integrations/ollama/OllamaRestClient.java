package br.edu.unitins.tcc.integrations.ollama;

import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatApiRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatApiResponse;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.EmbedApiRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.EmbedApiResponse;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface OllamaRestClient {

    @POST
    @Path("/api/chat")
    Uni<ChatApiResponse> chat(ChatApiRequest request);

    @POST
    @Path("/api/embed")
    Uni<EmbedApiResponse> embed(EmbedApiRequest request);
}
