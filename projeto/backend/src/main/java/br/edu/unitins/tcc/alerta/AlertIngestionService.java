package br.edu.unitins.tcc.alerta;

import java.util.Objects;
import java.util.UUID;

import br.edu.unitins.tcc.shared.ClockPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

/**
 * Grava um alerta de entrada. O mesmo {@code external_id} com o mesmo hash é idempotente; com
 * conteúdo diferente, a ingestão é recusada.
 */
@ApplicationScoped
public class AlertIngestionService {

    private final AlertRepository alerts;
    private final ClockPort clock;

    @Inject
    public AlertIngestionService(AlertRepository alerts, ClockPort clock) {
        this.alerts = alerts;
        this.clock = clock;
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public Ingested ingest(
            IncomingAlert incoming, AlertOrigin origin, String scenarioId, String contentSha256, String payloadRaw) {
        alerts.lockExternalId(incoming.externalId());
        var existing = alerts.findByExternalIdForUpdate(incoming.externalId());
        if (existing.isPresent()) {
            AlertEntity alert = existing.get();
            if (alert.getOrigin() != origin) {
                throw new ClientErrorException("O alerta " + incoming.externalId() + " já existe com origem "
                        + alert.getOrigin() + " (recebido agora como " + origin + ")", Response.Status.CONFLICT);
            }
            if (!Objects.equals(alert.getScenarioId(), scenarioId)) {
                throw new ClientErrorException("O alerta " + incoming.externalId() + " já pertence ao cenário "
                        + alert.getScenarioId(), Response.Status.CONFLICT);
            }
            if (!alert.getContentSha256().equals(contentSha256)) {
                throw new ClientErrorException(
                        "O alerta " + incoming.externalId() + " já existe com conteúdo diferente",
                        Response.Status.CONFLICT);
            }
            return new Ingested(alert, false);
        }
        if (scenarioId != null && alerts.find("scenarioId", scenarioId).firstResultOptional().isPresent()) {
            throw new ClientErrorException(
                    "O cenário " + scenarioId + " já pertence a outro alerta", Response.Status.CONFLICT);
        }
        AlertEntity alert = new AlertEntity(
                UUID.randomUUID(), incoming.externalId(), origin, scenarioId, contentSha256,
                incoming.occurredAt(), clock.now(), incoming.ruleId(), incoming.agentId(),
                incoming.level(), incoming.description(), incoming.payload(), payloadRaw);
        alerts.persist(alert);
        alerts.flush();
        return new Ingested(alert, true);
    }

    public record Ingested(AlertEntity alert, boolean created) {
    }
}
