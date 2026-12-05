package br.edu.unitins.tcc.acao;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

@QuarkusTest
class CatalogActionTypePersistenceTest {

    @Inject
    CatalogActionRepository catalogActionRepository;

    @Inject
    EntityManager entityManager;

    @Test
    void catalogEnumsExposeCanonicalDatabaseValues() {
        assertEquals(
                List.of("WAZUH_ACTIVE_RESPONSE", "WAZUH_API", "NOTIFICACAO"),
                Arrays.stream(CatalogActionStrategy.values()).map(Enum::name).toList());
        assertEquals(
                List.of("BAIXO", "MEDIO", "ALTO"),
                Arrays.stream(ActionRiskLevel.values()).map(Enum::name).toList());
    }

    @Test
    @TestTransaction
    void catalogActionPersistsTypedStrategyAndRiskLevel() {
        UUID id = UUID.randomUUID();
        Instant timestamp = Instant.parse("2026-07-17T10:00:00Z");
        catalogActionRepository.persist(new CatalogActionEntity(
                id,
                "acao-teste-" + id,
                "Bloquear IP no firewall",
                "Bloqueia temporariamente um endereço IP.",
                CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE,
                new JsonObject().put("command", "firewall-drop"),
                new JsonObject().put("type", "object"),
                ActionRiskLevel.ALTO,
                true,
                timestamp,
                timestamp));
        catalogActionRepository.flush();
        entityManager.clear();

        CatalogActionEntity persisted = catalogActionRepository.findById(id);

        assertEquals(CatalogActionStrategy.WAZUH_ACTIVE_RESPONSE, persisted.getStrategy());
        assertEquals(ActionRiskLevel.ALTO, persisted.getRiskLevel());
    }
}
