package br.edu.unitins.tcc.recomendacao;

import java.util.List;
import java.util.UUID;

import org.jboss.logging.Logger;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.alerta.IncomingAlert;
import br.edu.unitins.tcc.alerta.WazuhAlertSourceAdapter;
import br.edu.unitins.tcc.historico.HistoricalCaseRepository;
import br.edu.unitins.tcc.integrations.ollama.LlmUnavailableException;
import br.edu.unitins.tcc.shared.ClockPort;
import br.edu.unitins.tcc.shared.GenerationErrorCode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.control.ActivateRequestContext;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

/**
 * Gera uma recomendação para um alerta numa rodada. Grava {@code GERANDO} numa transação curta,
 * faz o I/O fora de transação e finaliza noutra transação curta, com sucesso ou
 * {@code ERRO_GERACAO} e o código do erro. Não há retry automático.
 */
@ApplicationScoped
public class GenerateRecommendationUseCase {

    private static final Logger LOG = Logger.getLogger(GenerateRecommendationUseCase.class);

    private final AlertRepository alerts;
    private final RecommendationRepository recommendations;
    private final RecommendationPort generator;
    private final GenerationSettings settings;
    private final ClockPort clock;

    @Inject
    HistoricalCaseRepository historicalCases;

    @Inject
    public GenerateRecommendationUseCase(
            AlertRepository alerts,
            RecommendationRepository recommendations,
            RecommendationPort generator,
            GenerationSettings settings,
            ClockPort clock) {
        this.alerts = alerts;
        this.recommendations = recommendations;
        this.generator = generator;
        this.settings = settings;
        this.clock = clock;
    }

    @ActivateRequestContext
    public UUID generate(UUID alertId, String runLabel) {
        Start start = QuarkusTransaction.requiringNew().call(() -> begin(alertId, runLabel));
        if (!start.created()) {
            return start.recommendationId();
        }
        Outcome outcome = invoke(alertId, start.incoming());
        QuarkusTransaction.requiringNew().run(() -> finish(start.recommendationId(), outcome));
        return start.recommendationId();
    }

    private Start begin(UUID alertId, String runLabel) {
        AlertEntity alert = alerts.findByIdForUpdate(alertId);
        if (alert == null) {
            throw new NotFoundException("Alerta não encontrado");
        }
        var existing = recommendations.findByAlertAndRun(alertId, runLabel);
        if (existing.isPresent()) {
            return new Start(existing.get().getId(), null, false);
        }
        RecommendationEntity recommendation = RecommendationEntity.generating(
                UUID.randomUUID(), alertId, runLabel, settings.seed(), settings.configFingerprint(), clock.now());
        historicalCases.activeImport().ifPresent(active ->
                recommendation.recordHistorical(active.getVersion(), active.getFileSha256()));
        recommendations.persist(recommendation);
        return new Start(recommendation.getId(), incoming(alert), true);
    }

    private Outcome invoke(UUID alertId, IncomingAlert incoming) {
        try {
            return new Outcome(generator.recommend(new RecommendationInput(alertId, incoming, List.of(), settings)),
                    null, null);
        } catch (RecommendationGenerationException exception) {
            return new Outcome(null, exception.evidence(), "GENERATION_FAILED");
        } catch (LlmUnavailableException exception) {
            return new Outcome(null, baseEvidence(GenerationErrorCode.LLM_UNAVAILABLE),
                    GenerationErrorCode.LLM_UNAVAILABLE);
        } catch (RuntimeException exception) {
            LOG.warnf(exception, "Falha inesperada ao gerar recomendação do alerta %s", alertId);
            return new Outcome(null, baseEvidence("GENERATION_FAILED"), "GENERATION_FAILED");
        }
    }

    private void finish(UUID recommendationId, Outcome outcome) {
        RecommendationEntity recommendation = recommendations.findByIdForUpdate(recommendationId);
        if (outcome.draft() != null) {
            recommendation.complete(outcome.draft(), clock.now());
        } else {
            recommendation.fail(outcome.evidence(), outcome.fallbackCode(), clock.now());
        }
    }

    private RecommendationEvidence baseEvidence(String errorCode) {
        return new RecommendationEvidence(
                settings.llmModel(),
                settings.promptVersion(),
                null,
                null,
                new JsonObject()
                        .put("temperature", settings.temperature())
                        .put("seed", settings.seed())
                        .put("topK", settings.topK()),
                null,
                null,
                errorCode,
                settings.configFingerprint());
    }

    /**
     * Reconstrói a entrada do gerador a partir do texto original ({@code payload_raw}), decodificado e
     * sanitizado como no polling. O jsonb normaliza números (1e2, 1.50, -0.0) e mudaria o prompt.
     */
    private static IncomingAlert incoming(AlertEntity alert) {
        return new IncomingAlert(
                alert.getExternalId(), alert.getOccurredAt(), alert.getLevel(), alert.getRuleId(),
                alert.getDescription(), alert.getAgentId(),
                WazuhAlertSourceAdapter.sanitized(new JsonObject(alert.getPayloadRaw())));
    }

    private record Start(UUID recommendationId, IncomingAlert incoming, boolean created) {
    }

    private record Outcome(RecommendationDraft draft, RecommendationEvidence evidence, String fallbackCode) {
    }
}
