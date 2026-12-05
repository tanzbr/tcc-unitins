package br.edu.unitins.tcc.integrations.openai;

import br.edu.unitins.tcc.integrations.openai.OpenAiDtos.ChatCompletionRequest;
import br.edu.unitins.tcc.integrations.openai.OpenAiDtos.ChatCompletionResponse;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface OpenAiRestClient {

    @POST
    @Path("/v1/chat/completions")
    Uni<ChatCompletionResponse> complete(
            @HeaderParam("Authorization") String authorization, ChatCompletionRequest request);
}
