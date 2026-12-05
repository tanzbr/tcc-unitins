package br.edu.unitins.tcc.acao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.acao.ActionParameters.BlockIpParameters;
import br.edu.unitins.tcc.acao.ActionParameters.NotifyAnalystsParameters;
import br.edu.unitins.tcc.integrations.wazuh.WazuhAgentDirectory;
import io.vertx.core.json.JsonObject;

class ActionParameterValidatorTest {

    private final ActionParameterValidator validator = new ActionParameterValidator(
            agentId -> "001".equals(agentId) || "002".equals(agentId));

    @Test
    void convertsValidFirewallParametersToTypedValues() {
        ActionParameters parameters = validator.validate(
                "bloquear-ip-firewall",
                new JsonObject()
                        .put("ip", "198.51.100.77")
                        .put("agentId", "001")
                        .put("timeoutSeconds", 60));

        BlockIpParameters block = assertInstanceOf(BlockIpParameters.class, parameters);
        assertEquals("198.51.100.77", block.ip());
        assertEquals(60, block.timeoutSeconds());
    }

    @Test
    void rejectsProtectedPrivateIpAddress() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "bloquear-ip-firewall",
                new JsonObject()
                        .put("ip", "10.10.10.1")
                        .put("agentId", "001")
                        .put("timeoutSeconds", 60)));
    }

    @Test
    void rejectsFirewallTimeoutDifferentFromFixedCommandDuration() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "bloquear-ip-firewall",
                new JsonObject()
                        .put("ip", "198.51.100.77")
                        .put("agentId", "001")
                        .put("timeoutSeconds", 120)));
    }

    @Test
    void rejectsIpv6UniqueLocalAddress() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "bloquear-ip-firewall",
                new JsonObject()
                        .put("ip", "fc00::1")
                        .put("agentId", "001")
                        .put("timeoutSeconds", 60)));
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "bloquear-ip-firewall",
                new JsonObject()
                        .put("ip", "fdff:ffff::1")
                        .put("agentId", "001")
                        .put("timeoutSeconds", 60)));
    }

    @Test
    void rejectsAccountOutsideDisposableAllowlist() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "desabilitar-conta",
                new JsonObject().put("username", "ubuntu").put("agentId", "001")));
    }

    @Test
    void rejectsQuarantineGroupOutsideAllowlist() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "isolar-agente-quarentena",
                new JsonObject().put("agentId", "002").put("targetGroup", "default")));
    }

    @Test
    void rejectsUnknownAgentBeforeApproval() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "forcar-scan-integridade",
                new JsonObject().put("agentId", "999")));
    }

    @Test
    void rejectsEmptyNotificationSubject() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "notificar-analistas",
                new JsonObject().put("subject", " ").put("summary", "Alerta crítico")));
    }

    @Test
    void notificationDoesNotAcceptRecipientFromRecommendation() {
        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                "notificar-analistas",
                new JsonObject()
                        .put("subject", "Alerta crítico")
                        .put("summary", "Revisão necessária")
                        .put("recipient", "externo@example.com")));

        NotifyAnalystsParameters notification = assertInstanceOf(
                NotifyAnalystsParameters.class,
                validator.validate(
                        "notificar-analistas",
                        new JsonObject().put("subject", "Alerta crítico").put("summary", "Revisão necessária")));
        assertEquals("Alerta crítico", notification.subject());
    }

    @Test
    void rejectsCatalogConfigurationThatDoesNotMatchAllowlistedAction() {
        CatalogActionEntity action = new CatalogActionEntity(
                UUID.randomUUID(),
                "bloquear-ip-firewall",
                "Bloquear IP",
                "Fixture",
                CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE,
                new JsonObject().put("command", "comando-nao-permitido").put("timeoutSeconds", 60),
                new JsonObject(),
                ActionRiskLevel.ALTO,
                true,
                Instant.EPOCH,
                Instant.EPOCH);

        assertThrows(InvalidActionParametersException.class, () -> validator.validate(
                action,
                new JsonObject()
                        .put("ip", "198.51.100.77")
                        .put("agentId", "001")
                        .put("timeoutSeconds", 60)));
    }

    private interface AgentDirectoryFixture extends WazuhAgentDirectory {
    }
}
