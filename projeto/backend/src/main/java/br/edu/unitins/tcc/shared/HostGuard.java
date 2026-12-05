package br.edu.unitins.tcc.shared;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * Recusa com 400 qualquer requisição cujo {@code Host} não seja um nome local permitido
 * ({@code tcc.http.allowed-hosts}, em qualquer porta). Protege contra DNS rebinding, inclusive nas
 * rotas fora do JAX-RS, como {@code /q/health}.
 */
@ApplicationScoped
public class HostGuard {

    private final Set<String> allowedHosts;

    @Inject
    public HostGuard(@ConfigProperty(name = "tcc.http.allowed-hosts") List<String> allowedHosts) {
        this.allowedHosts = Set.copyOf(allowedHosts.stream()
                .map(host -> host.trim().toLowerCase(Locale.ROOT))
                .filter(host -> !host.isEmpty())
                .toList());
    }

    void register(@Observes Router router) {
        router.route().order(Integer.MIN_VALUE).handler(context -> {
            if (allowed(context.request().getHeader("Host"))) {
                context.next();
            } else {
                context.response().setStatusCode(400)
                        .putHeader("Content-Type", "application/json")
                        .end("{\"mensagem\":\"Host não permitido\"}");
            }
        });
    }

    boolean allowed(String hostHeader) {
        if (hostHeader == null || hostHeader.isBlank()) {
            return false;
        }
        String host = hostHeader.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            if (end < 0) {
                return false;
            }
            String rest = host.substring(end + 1);
            if (!rest.isEmpty() && !rest.matches(":\\d{1,5}")) {
                return false;
            }
            host = host.substring(1, end);
        } else {
            int colon = host.indexOf(':');
            if (colon >= 0) {
                if (!host.substring(colon + 1).matches("\\d{1,5}")) {
                    return false;
                }
                host = host.substring(0, colon);
            }
        }
        return allowedHosts.contains(host);
    }
}
