package br.edu.unitins.tcc.historico;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Formato versionado do conjunto histórico fixo ({@code projeto/evaluation/historico}). */
public record HistoricalFileDto(String version, List<Case> cases) {

    public record Case(
            UUID id,
            String ruleId,
            Integer level,
            String description,
            String agentId,
            Map<String, Object> payload,
            String factualSummary,
            String previousAction,
            String previousDecision,
            String occurredAt) {
    }
}
