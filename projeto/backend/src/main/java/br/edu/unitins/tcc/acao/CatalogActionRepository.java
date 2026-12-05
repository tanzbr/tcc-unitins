package br.edu.unitins.tcc.acao;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class CatalogActionRepository implements PanacheRepositoryBase<CatalogActionEntity, UUID> {

    public Optional<CatalogActionEntity> findBySlug(String slug) {
        return find("slug", slug).firstResultOptional();
    }

    public Optional<CatalogActionEntity> findActiveBySlug(String slug) {
        return find("slug = ?1 and active = true", slug).firstResultOptional();
    }

    public List<CatalogActionEntity> listActive() {
        return list("active = true order by slug");
    }
}
