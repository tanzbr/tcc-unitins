package br.edu.unitins.tcc.decisao;

import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

@ApplicationScoped
public class DecisionRepository {

    @PersistenceContext
    EntityManager entityManager;

    public void persist(DecisionEntity decision) {
        entityManager.persist(decision);
    }

    public DecisionEntity findById(UUID id) {
        return entityManager.find(DecisionEntity.class, id);
    }

    public DecisionEntity findByIdForUpdate(UUID id) {
        return entityManager.find(DecisionEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    public Optional<DecisionEntity> findByRecommendationId(UUID recommendationId) {
        return entityManager.createQuery("""
                from DecisionEntity decision
                where decision.recommendationId = :recommendationId
                order by decision.createdAt, decision.id
                """, DecisionEntity.class)
                .setParameter("recommendationId", recommendationId)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }
}
