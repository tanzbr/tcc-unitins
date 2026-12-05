package br.edu.unitins.tcc.recomendacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import br.edu.unitins.tcc.acao.ActionParameterValidator;
import br.edu.unitins.tcc.shared.RecommendationType;

class RecommendationParserTest {

    private static final Set<String> ACTIVE_SLUGS = Set.of(
            "bloquear-ip-firewall", "notificar-analistas");

    private final RecommendationParser parser = new RecommendationParser(
            new ObjectMapper(), new ActionParameterValidator(agentId -> "001".equals(agentId)));

    @Test
    void parsesActionNotificationAndInformativeRecommendations() {
        RecommendationDraft action = parser.parse("""
                {"type":"WITH_ACTION","classification":"HIGH","summary":"Falhas SSH.",
                 "rationale":"Origem externa repetida.","actionSlug":"bloquear-ip-firewall",
                 "parameters":{"ip":"198.51.100.23","agentId":"001","timeoutSeconds":60},
                 "historicalCaseIds":[]}
                """, ACTIVE_SLUGS);
        assertEquals(RecommendationType.COM_ACAO, action.type());
        assertEquals("HIGH", action.classification());
        assertEquals("bloquear-ip-firewall", action.actionSlug());

        RecommendationDraft notification = parser.parse("""
                {"type":"WITH_NOTIFICATION","classification":"CRITICAL","summary":"Malware detectado.",
                 "rationale":"Não há contenção segura imediata.","actionSlug":"notificar-analistas",
                 "parameters":{"subject":"Alerta crítico","summary":"Malware no agente 001."},
                 "historicalCaseIds":[]}
                """, ACTIVE_SLUGS);
        assertEquals(RecommendationType.COM_NOTIFICACAO, notification.type());

        RecommendationDraft informative = parser.parse("""
                {"type":"INFORMATIVE","classification":"LOW","summary":"Evento esperado.",
                 "rationale":"Sem evidência suficiente para ação.","actionSlug":null,
                 "parameters":null,"historicalCaseIds":[]}
                """, ACTIVE_SLUGS);
        assertEquals(RecommendationType.INFORMATIVO, informative.type());
        assertNull(informative.actionSlug());
        assertNull(informative.parameters());
    }

    @Test
    void rejectsMalformedMissingUnknownAndExtraFieldsWithStableCodes() {
        assertCode("MALFORMED_JSON", "{");
        assertCode("MISSING_FIELD", """
                {"type":"INFORMATIVE","classification":"LOW","summary":"Evento esperado.",
                 "actionSlug":null,"parameters":null,"historicalCaseIds":[]}
                """);
        assertCode("UNKNOWN_TYPE", validAction().replace("WITH_ACTION", "EXECUTE_NOW"));
        assertCode("UNKNOWN_FIELD", validAction().replace("\"historicalCaseIds\":[]",
                "\"historicalCaseIds\":[],\"endpoint\":\"/active-response\""));
    }

    @Test
    void rejectsInactiveSlugInvalidTypeContractsAndInvalidParameters() {
        assertCode("INACTIVE_ACTION", validAction(), Set.of("notificar-analistas"));
        assertCode("INVALID_TYPE_CONTRACT", validAction().replace("WITH_ACTION", "INFORMATIVE"));
        assertCode("INVALID_TYPE_CONTRACT", validAction()
                .replace("WITH_ACTION", "WITH_NOTIFICATION"));
        assertCode("INVALID_ACTION_PARAMETERS", validAction().replace("198.51.100.23", "127.0.0.1"));
    }

    private void assertCode(String code, String json) {
        assertCode(code, json, ACTIVE_SLUGS);
    }

    private void assertCode(String code, String json, Set<String> activeSlugs) {
        RecommendationParseException exception = assertThrows(
                RecommendationParseException.class,
                () -> parser.parse(json, activeSlugs));
        assertEquals(code, exception.code());
    }

    private static String validAction() {
        return """
                {"type":"WITH_ACTION","classification":"HIGH","summary":"Falhas SSH.",
                 "rationale":"Origem externa repetida.","actionSlug":"bloquear-ip-firewall",
                 "parameters":{"ip":"198.51.100.23","agentId":"001","timeoutSeconds":60},
                 "historicalCaseIds":[]}
                """;
    }
}
