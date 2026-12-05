package br.edu.unitins.tcc.recomendacao;

import org.jboss.logging.Logger;

import br.edu.unitins.tcc.shared.ClockPort;
import br.edu.unitins.tcc.shared.GenerationErrorCode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

/**
 * No startup, recomendações presas em {@code GERANDO} viram {@code ERRO_GERACAO} com código
 * {@code INTERROMPIDO}. Nada é regerado automaticamente.
 */
@ApplicationScoped
public class InterruptedGenerationRecovery {

    private static final Logger LOG = Logger.getLogger(InterruptedGenerationRecovery.class);

    @Inject
    EntityManager entityManager;

    @Inject
    ClockPort clock;

    void onStart(@Observes StartupEvent event) {
        recover();
    }

    public int recover() {
        int recovered = QuarkusTransaction.requiringNew().call(() -> entityManager.createNativeQuery("""
                UPDATE recommendation
                SET state = 'ERRO_GERACAO', error_code = ?2, finished_at = ?1
                WHERE state = 'GERANDO'
                """).setParameter(1, clock.now()).setParameter(2, GenerationErrorCode.INTERRUPTED).executeUpdate());
        if (recovered > 0) {
            LOG.warnf("%d recomendação(ões) interrompida(s) marcada(s) como ERRO_GERACAO/INTERROMPIDO", recovered);
        }
        return recovered;
    }
}
