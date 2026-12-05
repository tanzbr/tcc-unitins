package br.edu.unitins.tcc.recomendacao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

@ApplicationScoped
public class RecommendationRepository implements PanacheRepositoryBase<RecommendationEntity, UUID> {

    public Optional<RecommendationEntity> findByAlertAndRun(UUID alertId, String runLabel) {
        return find("alertId = ?1 and runLabel = ?2", alertId, runLabel).firstResultOptional();
    }

    public List<RecommendationEntity> listByAlert(UUID alertId) {
        return list("alertId = ?1 order by createdAt, id", alertId);
    }

    public RecommendationEntity findByIdForUpdate(UUID id) {
        return getEntityManager().find(RecommendationEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
    }
}
