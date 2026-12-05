package br.edu.unitins.tcc.decisao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.golden.GoldenInputs;
import io.vertx.core.json.JsonObject;

class SimulatedCallBuilderTest {

    private final SimulatedCallBuilder builder = new SimulatedCallBuilder();

    @Test
    void bloquearIpReproduzOActiveResponseFirewallDrop() {
        JsonObject call = builder.build(action("bloquear-ip-firewall"),
                new JsonObject().put("ip", "203.0.113.45").put("agentId", "001").put("timeoutSeconds", 60));

        assertEquals(new JsonObject("""
                {"executada":false,"estrategia":"WAZUH_ACTIVE_RESPONSE","metodo":"PUT",
                 "endpoint":"/active-response?agents_list=001",
                 "corpo":{"command":"firewall-drop60","arguments":[],"alert":{"data":{"srcip":"203.0.113.45"}}}}
                """), call);
    }

    @Test
    void desabilitarContaReproduzOActiveResponseDisableAccount() {
        JsonObject call = builder.build(action("desabilitar-conta"),
                new JsonObject().put("username", "tcc-action-test").put("agentId", "002"));

        assertEquals(new JsonObject("""
                {"executada":false,"estrategia":"WAZUH_ACTIVE_RESPONSE","metodo":"PUT",
                 "endpoint":"/active-response?agents_list=002",
                 "corpo":{"command":"disable-account0","arguments":[],"alert":{"data":{"dstuser":"tcc-action-test"}}}}
                """), call);
    }

    @Test
    void scanDeIntegridadeReproduzOSyscheck() {
        JsonObject call = builder.build(action("forcar-scan-integridade"), new JsonObject().put("agentId", "001"));

        assertEquals(new JsonObject("""
                {"executada":false,"estrategia":"WAZUH_API","metodo":"PUT",
                 "endpoint":"/syscheck?agents_list=001","corpo":null}
                """), call);
    }

    @Test
    void quarentenaReproduzAConsultaDeGruposEAMudancaDeGrupo() {
        JsonObject call = builder.build(action("isolar-agente-quarentena"),
                new JsonObject().put("agentId", "002").put("targetGroup", "quarentena"));

        assertEquals(new JsonObject("""
                {"executada":false,"estrategia":"WAZUH_API","metodo":"PUT",
                 "endpoint":"/agents/group?agents_list=002&group_id=quarentena&force_single_group=true",
                 "corpo":null,
                 "chamadasPrevias":[{"metodo":"GET","endpoint":"/agents?agents_list=002&select=group"}]}
                """), call);
    }

    @Test
    void notificacaoViraEmailParaOsAnalistasConfigurados() {
        JsonObject call = builder.build(action("notificar-analistas"),
                new JsonObject().put("subject", "Ransomware em web-02").put("summary", "Arquivos cifrados."));

        assertEquals(new JsonObject("""
                {"executada":false,"estrategia":"NOTIFICACAO","metodo":"EMAIL",
                 "destinatarios":"analistas configurados","assunto":"[TCC-SOC] Ransomware em web-02",
                 "corpo":{"resumo":"Arquivos cifrados."}}
                """), call);
        assertFalse(call.getBoolean("executada"));
    }

    private static CatalogActionEntity action(String slug) {
        return GoldenInputs.catalog().stream().filter(item -> item.getSlug().equals(slug)).findFirst().orElseThrow();
    }
}
