package br.edu.unitins.tcc.alerta;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

@ApplicationScoped
public class AlertPollCursorRepository implements PanacheRepositoryBase<AlertPollCursorEntity, Short> {

    public AlertPollCursorEntity findForUpdate() {
        return getEntityManager().find(AlertPollCursorEntity.class, (short) 1, LockModeType.PESSIMISTIC_WRITE);
    }
}
