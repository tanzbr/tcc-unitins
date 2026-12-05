package br.edu.unitins.tcc.integrations.ollama;

import java.util.Map;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/** Ollama fora do ar numa operação síncrona (por exemplo, importação do histórico) responde 503. */
@Provider
public class LlmUnavailableExceptionMapper implements ExceptionMapper<LlmUnavailableException> {

    @Override
    public Response toResponse(LlmUnavailableException exception) {
        return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                .entity(Map.of("mensagem", "O Ollama não está disponível; nada foi gravado. Verifique o serviço e repita."))
                .type("application/json")
                .build();
    }
}
