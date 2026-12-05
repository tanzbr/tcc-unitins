package br.edu.unitins.tcc.recomendacao;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.jboss.logging.Logger;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Executor de thread única: as gerações acontecem uma por vez, em ordem de envio. */
@ApplicationScoped
public class GenerationExecutor {

    private static final Logger LOG = Logger.getLogger(GenerationExecutor.class);

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tcc-geracao");
        thread.setDaemon(true);
        return thread;
    });

    private final GenerateRecommendationUseCase useCase;

    @Inject
    public GenerationExecutor(GenerateRecommendationUseCase useCase) {
        this.useCase = useCase;
    }

    public Future<UUID> submit(UUID alertId, String runLabel) {
        return executor.submit(() -> {
            try {
                return useCase.generate(alertId, runLabel);
            } catch (RuntimeException | Error exception) {
                LOG.errorf(exception, "Falha ao gerar recomendação do alerta %s na rodada %s", alertId, runLabel);
                throw exception;
            }
        });
    }

    /** Executa um lote na mesma thread única das gerações (por exemplo, uma rodada inteira). */
    public void execute(Runnable batch) {
        executor.submit(() -> {
            try {
                batch.run();
            } catch (RuntimeException | Error exception) {
                LOG.errorf(exception, "Falha no lote de geração");
                throw exception;
            }
        });
    }

    /** Espera até que todas as gerações enviadas antes desta chamada terminem. */
    public void awaitIdle(Duration timeout) {
        try {
            executor.submit(() -> {
            }).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Espera pelas gerações interrompida", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IllegalStateException("As gerações não terminaram no prazo", exception);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
