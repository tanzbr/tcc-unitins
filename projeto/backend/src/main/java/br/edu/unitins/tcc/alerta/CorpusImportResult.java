package br.edu.unitins.tcc.alerta;

/** Resultado da importação de um lote do corpus: alertas criados, total do lote e SHA-256 do arquivo. */
public record CorpusImportResult(int created, int total, String sha256) {
}
