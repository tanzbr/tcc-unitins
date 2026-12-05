package br.edu.unitins.tcc.historico;

import java.time.Instant;
import java.util.UUID;

public record HistoricalCase(
        UUID alertId,
        double score,
        String factualSummary,
        String previousAction,
        String previousDecision,
        Instant occurredAt) {
}
