package br.edu.unitins.tcc.acao;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Set;
import java.util.regex.Pattern;

import br.edu.unitins.tcc.acao.ActionParameters.BlockIpParameters;
import br.edu.unitins.tcc.acao.ActionParameters.DisableAccountParameters;
import br.edu.unitins.tcc.acao.ActionParameters.IntegrityScanParameters;
import br.edu.unitins.tcc.acao.ActionParameters.NotifyAnalystsParameters;
import br.edu.unitins.tcc.acao.ActionParameters.QuarantineParameters;
import br.edu.unitins.tcc.integrations.wazuh.WazuhAgentDirectory;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ActionParameterValidator {

    private static final Pattern AGENT_ID = Pattern.compile("\\d{3,8}");
    private static final Pattern IP_LITERAL = Pattern.compile("[0-9a-fA-F:.]+");
    private static final int FIREWALL_TIMEOUT_SECONDS = 60;
    private static final String DISPOSABLE_ACCOUNT = "tcc-action-test";
    private static final String QUARANTINE_GROUP = "quarentena";

    private final WazuhAgentDirectory agents;

    @Inject
    public ActionParameterValidator(WazuhAgentDirectory agents) {
        this.agents = agents;
    }

    public ActionParameters validate(String slug, JsonObject parameters) {
        if (slug == null || parameters == null) {
            throw invalid();
        }
        return switch (slug) {
            case "bloquear-ip-firewall" -> validateBlockIp(parameters);
            case "desabilitar-conta" -> validateDisableAccount(parameters);
            case "forcar-scan-integridade" -> validateIntegrityScan(parameters);
            case "isolar-agente-quarentena" -> validateQuarantine(parameters);
            case "notificar-analistas" -> validateNotification(parameters);
            default -> throw new UnknownCatalogActionException(slug);
        };
    }

    public ActionParameters validate(CatalogActionEntity action, JsonObject parameters) {
        if (action == null || action.getStrategy() == null || action.getExecutionConfig() == null) {
            throw invalid();
        }
        ActionParameters typed = validate(action.getSlug(), parameters);
        validateExecutionContract(action.getStrategy(), action.getExecutionConfig(), typed);
        return typed;
    }

    private static void validateExecutionContract(
            CatalogActionStrategy strategy,
            JsonObject config,
            ActionParameters parameters) {
        switch (parameters) {
            case BlockIpParameters block -> {
                requireStrategy(strategy, CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE);
                requireOnly(config, "command", "timeoutSeconds");
                if (!"firewall-drop60".equals(config.getString("command"))
                        || !Integer.valueOf(block.timeoutSeconds()).equals(config.getInteger("timeoutSeconds"))) {
                    throw invalid();
                }
            }
            case DisableAccountParameters ignored -> {
                requireStrategy(strategy, CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE);
                requireOnly(config, "command");
                if (!"disable-account0".equals(config.getString("command"))) {
                    throw invalid();
                }
            }
            case IntegrityScanParameters ignored -> {
                requireStrategy(strategy, CatalogActionStrategy.WAZUH_API);
                requireOnly(config, "operation");
                if (!"syscheck".equals(config.getString("operation"))) {
                    throw invalid();
                }
            }
            case QuarantineParameters quarantine -> {
                requireStrategy(strategy, CatalogActionStrategy.WAZUH_API);
                requireOnly(config, "operation", "targetGroup");
                if (!"move-agent".equals(config.getString("operation"))
                        || !quarantine.targetGroup().equals(config.getString("targetGroup"))) {
                    throw invalid();
                }
            }
            case NotifyAnalystsParameters ignored -> {
                requireStrategy(strategy, CatalogActionStrategy.NOTIFICACAO);
                requireOnly(config, "priority");
                if (!"high".equals(config.getString("priority"))) {
                    throw invalid();
                }
            }
        }
    }

    private static void requireStrategy(CatalogActionStrategy actual, CatalogActionStrategy expected) {
        if (actual != expected) {
            throw invalid();
        }
    }

    private BlockIpParameters validateBlockIp(JsonObject parameters) {
        requireOnly(parameters, "ip", "agentId", "timeoutSeconds");
        String ip = requiredText(parameters, "ip");
        String agentId = validAgent(parameters);
        Integer timeout = parameters.getInteger("timeoutSeconds");
        if (timeout == null || timeout != FIREWALL_TIMEOUT_SECONDS || protectedAddress(ip)) {
            throw invalid();
        }
        return new BlockIpParameters(ip, agentId, timeout);
    }

    private DisableAccountParameters validateDisableAccount(JsonObject parameters) {
        requireOnly(parameters, "username", "agentId");
        String username = requiredText(parameters, "username");
        String agentId = validAgent(parameters);
        if (!DISPOSABLE_ACCOUNT.equals(username)) {
            throw invalid();
        }
        return new DisableAccountParameters(username, agentId);
    }

    private IntegrityScanParameters validateIntegrityScan(JsonObject parameters) {
        requireOnly(parameters, "agentId");
        return new IntegrityScanParameters(validAgent(parameters));
    }

    private QuarantineParameters validateQuarantine(JsonObject parameters) {
        requireOnly(parameters, "agentId", "targetGroup");
        String agentId = validAgent(parameters);
        String targetGroup = requiredText(parameters, "targetGroup");
        if (!QUARANTINE_GROUP.equals(targetGroup)) {
            throw invalid();
        }
        return new QuarantineParameters(agentId, targetGroup);
    }

    private NotifyAnalystsParameters validateNotification(JsonObject parameters) {
        requireOnly(parameters, "subject", "summary");
        String subject = requiredText(parameters, "subject");
        String summary = requiredText(parameters, "summary");
        if (subject.length() > 160 || summary.length() > 4000) {
            throw invalid();
        }
        return new NotifyAnalystsParameters(subject, summary);
    }

    private String validAgent(JsonObject parameters) {
        String agentId = requiredText(parameters, "agentId");
        if (!AGENT_ID.matcher(agentId).matches() || !agents.agentExists(agentId)) {
            throw invalid();
        }
        return agentId;
    }

    private static boolean protectedAddress(String value) {
        if (!IP_LITERAL.matcher(value).matches()) {
            return true;
        }
        try {
            InetAddress address = InetAddress.getByName(value);
            return address.isAnyLocalAddress()
                    || address.isLoopbackAddress()
                    || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress()
                    || address.isMulticastAddress()
                    || isIpv6UniqueLocalAddress(address);
        } catch (UnknownHostException exception) {
            return true;
        }
    }

    private static boolean isIpv6UniqueLocalAddress(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }

    private static String requiredText(JsonObject parameters, String key) {
        String value = parameters.getString(key);
        if (value == null || value.isBlank()) {
            throw invalid();
        }
        return value.trim();
    }

    private static void requireOnly(JsonObject parameters, String... required) {
        Set<String> expected = Set.of(required);
        if (!parameters.fieldNames().equals(expected)) {
            throw invalid();
        }
    }

    private static InvalidActionParametersException invalid() {
        return new InvalidActionParametersException("Os parâmetros não atendem às restrições da ação catalogada");
    }
}
