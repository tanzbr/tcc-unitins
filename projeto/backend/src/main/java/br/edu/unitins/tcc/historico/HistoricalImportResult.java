package br.edu.unitins.tcc.historico;

public record HistoricalImportResult(String version, String sha256, int count, boolean created) {
}
