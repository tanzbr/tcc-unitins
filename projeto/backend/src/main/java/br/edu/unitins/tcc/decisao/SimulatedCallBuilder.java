package br.edu.unitins.tcc.decisao;

import br.edu.unitins.tcc.acao.CatalogActionEntity;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Monta a prévia da chamada que a estratégia do catálogo enviaria ao Wazuh (ou por e-mail), sem
 * enviar nada. Reproduz as estratégias do instrumento anterior (tag {@code v5-pre-simplificacao}).
 * O campo {@code executada} é sempre {@code false}.
 */
@ApplicationScoped
public class SimulatedCallBuilder {

    public JsonObject build(CatalogActionEntity action, JsonObject parameters) {
        JsonObject config = action.getExecutionConfig();
        String agentId = parameters.getString("agentId");
        return switch (action.getSlug()) {
            case "bloquear-ip-firewall" -> activeResponse(agentId, config.getString("command"),
                    new JsonObject().put("srcip", parameters.getString("ip")));
            case "desabilitar-conta" -> activeResponse(agentId, config.getString("command"),
                    new JsonObject().put("dstuser", parameters.getString("username")));
            case "forcar-scan-integridade" -> base("WAZUH_API", "PUT", "/syscheck?agents_list=" + agentId)
                    .putNull("corpo");
            case "isolar-agente-quarentena" -> base("WAZUH_API", "PUT", "/agents/group?agents_list=" + agentId
                    + "&group_id=" + config.getString("targetGroup") + "&force_single_group=true")
                    .putNull("corpo")
                    .put("chamadasPrevias", new JsonArray().add(new JsonObject()
                            .put("metodo", "GET")
                            .put("endpoint", "/agents?agents_list=" + agentId + "&select=group")));
            case "notificar-analistas" -> new JsonObject()
                    .put("executada", false)
                    .put("estrategia", "NOTIFICACAO")
                    .put("metodo", "EMAIL")
                    .put("destinatarios", "analistas configurados")
                    .put("assunto", "[TCC-SOC] " + parameters.getString("subject"))
                    .put("corpo", new JsonObject().put("resumo", parameters.getString("summary")));
            default -> throw new IllegalArgumentException("Ação sem prévia simulada: " + action.getSlug());
        };
    }

    private static JsonObject activeResponse(String agentId, String command, JsonObject data) {
        return base("WAZUH_ACTIVE_RESPONSE", "PUT", "/active-response?agents_list=" + agentId)
                .put("corpo", new JsonObject()
                        .put("command", command)
                        .put("arguments", new JsonArray())
                        .put("alert", new JsonObject().put("data", data)));
    }

    private static JsonObject base(String strategy, String method, String endpoint) {
        return new JsonObject()
                .put("executada", false)
                .put("estrategia", strategy)
                .put("metodo", method)
                .put("endpoint", endpoint);
    }
}
