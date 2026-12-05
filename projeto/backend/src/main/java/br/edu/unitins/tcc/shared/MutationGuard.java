package br.edu.unitins.tcc.shared;

import java.util.List;
import java.util.Set;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;

/**
 * Mutações exigem {@code X-TCC-Client: web} e um {@code Origin} da lista configurada; não há CORS
 * aberto. Isso impede que outra página do navegador dispare ações contra o app local.
 */
public class MutationGuard {

    private static final Set<String> MUTATIONS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final Set<String> allowedOrigins;

    @Inject
    public MutationGuard(@ConfigProperty(name = "tcc.http.allowed-origins") List<String> allowedOrigins) {
        this.allowedOrigins = Set.copyOf(allowedOrigins.stream().map(String::trim).toList());
    }

    @ServerRequestFilter(preMatching = true)
    public Response filter(ContainerRequestContext request) {
        if (!MUTATIONS.contains(request.getMethod())) {
            return null;
        }
        String client = request.getHeaderString("X-TCC-Client");
        String origin = request.getHeaderString("Origin");
        if (!"web".equals(client) || origin == null || !allowedOrigins.contains(origin)) {
            return Response.status(Response.Status.FORBIDDEN)
                    .entity("{\"mensagem\":\"Mutação recusada: origem ou cliente não permitido\"}")
                    .type("application/json")
                    .build();
        }
        return null;
    }
}
