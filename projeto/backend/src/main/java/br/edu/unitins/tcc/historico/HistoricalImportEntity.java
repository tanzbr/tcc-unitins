package br.edu.unitins.tcc.historico;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "historical_import")
public class HistoricalImportEntity {

    @Id
    @Column(length = 64)
    private String version;

    @Column(name = "file_sha256", nullable = false, length = 64, columnDefinition = "bpchar(64)")
    private String fileSha256;

    @Column(name = "embedding_model", nullable = false, length = 120)
    private String embeddingModel;

    @Column(name = "input_version", nullable = false)
    private int inputVersion;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(nullable = false)
    private boolean active;

    protected HistoricalImportEntity() {
    }

    public HistoricalImportEntity(
            String version, String fileSha256, String embeddingModel, int inputVersion, Instant importedAt) {
        this.version = version;
        this.fileSha256 = fileSha256;
        this.embeddingModel = embeddingModel;
        this.inputVersion = inputVersion;
        this.importedAt = importedAt;
        this.active = true;
    }

    public String getVersion() {
        return version;
    }

    public String getFileSha256() {
        return fileSha256;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public int getInputVersion() {
        return inputVersion;
    }

    public Instant getImportedAt() {
        return importedAt;
    }

    public boolean isActive() {
        return active;
    }

    public void deactivate() {
        active = false;
    }
}
