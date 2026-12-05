package br.edu.unitins.tcc.alerta;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "corpus_import")
public class CorpusImportEntity {

    @Id
    private UUID id;

    @Column(name = "file_sha256", nullable = false, length = 64, columnDefinition = "bpchar(64)")
    private String fileSha256;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(name = "alert_count", nullable = false)
    private int alertCount;

    protected CorpusImportEntity() {
    }

    public CorpusImportEntity(UUID id, String fileSha256, Instant importedAt, int alertCount) {
        this.id = id;
        this.fileSha256 = fileSha256;
        this.importedAt = importedAt;
        this.alertCount = alertCount;
    }
}
