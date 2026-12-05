package br.edu.unitins.tcc.decisao;

import java.util.UUID;

import br.edu.unitins.tcc.acao.ActionParameterValidator;
import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.acao.CatalogActionRepository;
import br.edu.unitins.tcc.acao.CatalogParameterValidator;
import br.edu.unitins.tcc.alerta.WazuhPollingService;
import br.edu.unitins.tcc.recomendacao.RecommendationEntity;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.ClockPort;
import br.edu.unitins.tcc.shared.DecisionOutcome;
import br.edu.unitins.tcc.shared.RecommendationState;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

/**
 * Decisão humana binária sobre uma recomendação acionável da rodada {@code ao-vivo}. A aprovação
 * valida os parâmetros contra o catálogo e grava a prévia simulada; nada é enviado ao Wazuh.
 * Decisões não alimentam o histórico.
 */
@ApplicationScoped
public class DecideRecommendationUseCase {

    public static final String OPERATOR = "pesquisador";

    @Inject
    RecommendationRepository recommendations;

    @Inject
    DecisionRepository decisions;

    @Inject
    CatalogActionRepository catalog;

    @Inject
    ActionParameterValidator actionValidator;

    @Inject
    CatalogParameterValidator schemaValidator;

    @Inject
    SimulatedCallBuilder simulatedCalls;

    @Inject
    ClockPort clock;

    @Transactional
    public DecisionEntity decide(UUID recommendationId, DecisionRequest request) {
        RecommendationEntity recommendation = recommendations.findByIdForUpdate(recommendationId);
        if (recommendation == null) {
            throw new NotFoundException("Recomendação não encontrada");
        }
        if (!WazuhPollingService.LIVE_RUN.equals(recommendation.getRunLabel())) {
            throw unprocessable("Recomendações da campanha são julgadas na área de avaliação, não decididas");
        }
        if (recommendation.getState() != RecommendationState.AGUARDANDO) {
            throw unprocessable("Somente recomendações acionáveis aguardando decisão podem ser decididas");
        }
        if (decisions.findByRecommendationId(recommendationId).isPresent()) {
            throw new ClientErrorException("A recomendação já foi decidida", Response.Status.CONFLICT);
        }
        DecisionOutcome outcome = outcome(request);
        String justification = request.justificativa() == null || request.justificativa().isBlank()
                ? null
                : request.justificativa().trim();
        JsonObject simulatedCall = null;
        if (outcome == DecisionOutcome.REJEITADA) {
            if (justification == null) {
                throw unprocessable("A rejeição exige justificativa");
            }
        } else {
            simulatedCall = simulate(recommendation);
        }
        DecisionEntity decision = new DecisionEntity(
                UUID.randomUUID(), recommendationId, outcome, justification, simulatedCall, OPERATOR, clock.now());
        decisions.persist(decision);
        return decision;
    }

    private JsonObject simulate(RecommendationEntity recommendation) {
        CatalogActionEntity action = catalog.findActiveBySlug(recommendation.getActionSlug())
                .orElseThrow(() -> unprocessable("A ação recomendada não está ativa no catálogo"));
        JsonObject parameters = recommendation.getParameters();
        try {
            schemaValidator.validate(action.getParameterSchema(), parameters);
            actionValidator.validate(action, parameters);
        } catch (RuntimeException exception) {
            throw unprocessable("Os parâmetros recomendados não atendem ao catálogo");
        }
        return simulatedCalls.build(action, parameters);
    }

    private static DecisionOutcome outcome(DecisionRequest request) {
        if (request == null || request.resultado() == null) {
            throw unprocessable("O resultado deve ser APROVADA ou REJEITADA");
        }
        try {
            return DecisionOutcome.valueOf(request.resultado());
        } catch (IllegalArgumentException exception) {
            throw unprocessable("O resultado deve ser APROVADA ou REJEITADA");
        }
    }

    private static ClientErrorException unprocessable(String message) {
        return new ClientErrorException(message, 422);
    }
}
