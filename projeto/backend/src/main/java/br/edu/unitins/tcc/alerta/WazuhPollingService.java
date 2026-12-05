package br.edu.unitins.tcc.alerta;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.recomendacao.GenerationExecutor;
import br.edu.unitins.tcc.shared.ClockPort;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * Polling opcional do Wazuh Indexer ({@code tcc.wazuh.polling.enabled}). Cada alerta novo vira
 * {@code Alert(origin=WAZUH)} e gera uma recomendação na rodada {@code ao-vivo}, em série.
 */
@ApplicationScoped
public class WazuhPollingService {

    public static final String LIVE_RUN = "ao-vivo";
    private static final Logger LOG = Logger.getLogger(WazuhPollingService.class);

    @Inject
    Instance<AlertSourcePort> sources;

    @Inject
    AlertIngestionService ingestion;

    @Inject
    AlertPollCursorRepository cursors;

    @Inject
    AlertRepository alerts;

    @Inject
    GenerationExecutor executor;

    @Inject
    ClockPort clock;

    @ConfigProperty(name = "tcc.wazuh.polling.enabled")
    boolean enabled;

    @ConfigProperty(name = "tcc.wazuh.poll-interval")
    Duration interval;

    private ScheduledExecutorService scheduler;

    void onStart(@Observes StartupEvent event) {
        if (!enabled) {
            return;
        }
        if (!sources.isResolvable()) {
            throw new IllegalStateException("O polling do Wazuh está habilitado, mas não há fonte de alertas configurada");
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "tcc-polling-wazuh");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(this::safePoll, 0, interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void safePoll() {
        try {
            pollOnce();
        } catch (RuntimeException exception) {
            LOG.warnf("Falha no polling do Wazuh: %s", exception.getClass().getSimpleName());
        }
    }

    public void pollOnce() {
        Instant cursor = QuarkusTransaction.requiringNew().call(() -> cursors.findById((short) 1).getCursorAt());
        List<IncomingAlert> fetched = sources.get().fetchAfter(cursor).stream()
                .sorted(Comparator.comparing(IncomingAlert::occurredAt).thenComparing(IncomingAlert::externalId))
                .toList();
        for (IncomingAlert alert : fetched) {
            String raw = alert.payload().encode();
            String sha256 = FrozenManifestVerifier.sha256(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var ingested = QuarkusTransaction.requiringNew().call(() -> {
                if (alerts.findByExternalId(alert.externalId()).isPresent()) {
                    return null;
                }
                return ingestion.ingest(alert, AlertOrigin.WAZUH, null, sha256, raw).alert().getId();
            });
            if (ingested != null) {
                await(executor.submit(ingested, LIVE_RUN));
            }
            QuarkusTransaction.requiringNew().run(() -> {
                AlertPollCursorEntity entity = cursors.findForUpdate();
                if (alert.occurredAt().isAfter(entity.getCursorAt())) {
                    entity.advanceTo(alert.occurredAt(), clock.now());
                }
            });
        }
    }

    private static void await(java.util.concurrent.Future<?> future) {
        try {
            future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Polling interrompido", exception);
        } catch (ExecutionException exception) {
            LOG.warnf("Falha ao gerar recomendação ao vivo: %s", exception.getCause().getClass().getSimpleName());
        }
    }

    @PreDestroy
    void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }
}
