package br.edu.unitins.tcc.alerta;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

@ApplicationScoped
public class AlertRepository implements PanacheRepositoryBase<AlertEntity, UUID> {

    public Optional<AlertEntity> findByExternalId(String externalId) {
        return find("externalId", externalId).firstResultOptional();
    }

    public Optional<AlertEntity> findByExternalIdForUpdate(String externalId) {
        return getEntityManager()
                .createQuery("FROM AlertEntity WHERE externalId = :externalId", AlertEntity.class)
                .setParameter("externalId", externalId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst();
    }

    public void lockExternalId(String externalId) {
        getEntityManager().createNativeQuery("""
                SELECT pg_advisory_xact_lock(
                    hashtextextended(CAST(?1 AS text), CAST(0 AS bigint))
                )
                """)
                .setParameter(1, externalId)
                .getSingleResult();
    }

    public List<AlertEntity> listByNewestReceived() {
        return list("order by receivedAt desc, id");
    }

    public AlertEntity findByIdForUpdate(UUID id) {
        return getEntityManager().find(AlertEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
    }
}
