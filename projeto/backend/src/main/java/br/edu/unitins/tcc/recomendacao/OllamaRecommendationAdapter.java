package br.edu.unitins.tcc.recomendacao;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.acao.CatalogActionRepository;
import br.edu.unitins.tcc.integrations.llm.ChatGateway;
import br.edu.unitins.tcc.integrations.llm.ChatMetadata;
import br.edu.unitins.tcc.integrations.ollama.LlmTimeoutException;
import br.edu.unitins.tcc.integrations.ollama.LlmUnavailableException;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatMessage;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatResult;
import br.edu.unitins.tcc.historico.HistoricalCase;
import br.edu.unitins.tcc.historico.VectorContextService;
import br.edu.unitins.tcc.shared.GenerationErrorCode;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class OllamaRecommendationAdapter implements RecommendationPort {

    private final VectorContextService contextService;
    private final PromptComposer promptComposer;
    private final ChatGateway chat;
    private final RecommendationParser parser;
    private final CatalogActionRepository catalogRepository;

    @Inject
    public OllamaRecommendationAdapter(
            VectorContextService contextService,
            PromptComposer promptComposer,
            ChatGateway chat,
            RecommendationParser parser,
            CatalogActionRepository catalogRepository) {
        this.contextService = contextService;
        this.promptComposer = promptComposer;
        this.chat = chat;
        this.parser = parser;
        this.catalogRepository = catalogRepository;
    }

    @Override
    public RecommendationDraft recommend(RecommendationInput input) {
        AlertSnapshot alert = snapshot(input);
        GenerationSettings runtime = input.configuration();
        if (runtime == null) {
            throw new IllegalArgumentException("A configuração runtime é obrigatória");
        }
        List<HistoricalCase> cases = contextService.retrieve(alert, runtime);
        List<CatalogActionEntity> activeActions = catalogRepository.listActive();
        CatalogSnapshot catalog = new CatalogSnapshot(activeActions.stream()
                .map(action -> new CatalogSnapshot.AllowedAction(
                        action.getSlug(), action.getDescription(), action.getParameterSchema()))
                .toList());
        ComposedPrompt prompt = promptComposer.compose(runtime, alert, cases, catalog);
        String raw = null;
        ChatMetadata metadata = null;
        try {
            Set<String> activeSlugs = activeActions.stream()
                    .map(CatalogActionEntity::getSlug)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            List<HistoricalCase> approvedCases = alert.level() < 9
                    ? List.of()
                    : cases.stream()
                            .filter(item -> "APROVADA".equals(item.previousDecision()))
                            .filter(item -> activeSlugs.contains(item.previousAction()))
                            .toList();
            Set<String> approvedSlugs = approvedCases.stream()
                    .map(HistoricalCase::previousAction)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            String requiredClassification = classification(alert.level());
            Map<String, JsonObject> constrainedActions = activeActions.stream()
                    .filter(action -> approvedSlugs.contains(action.getSlug()))
                    .collect(java.util.stream.Collectors.toUnmodifiableMap(
                            CatalogActionEntity::getSlug, CatalogActionEntity::getParameterSchema));
            ChatRequest request = new ChatRequest(
                    List.of(new ChatMessage("user", prompt.text())),
                    constrainedActions,
                    approvedCases.stream().map(HistoricalCase::alertId).toList(),
                    requiredClassification);
            ChatResult result = chat.chat(request, runtime, input.alertId());
            raw = result.rawResponse();
            metadata = result.metadata();
            RecommendationDraft parsed = parser.parse(raw, activeSlugs);
            validateDeterministicConstraints(parsed, requiredClassification, approvedSlugs);
            validateHistoricalIds(parsed.historicalCaseIds(), approvedCases);
            RecommendationEvidence evidence = evidence(prompt, cases, raw, null, runtime, metadata);
            return new RecommendationDraft(
                    parsed.type(), parsed.classification(), parsed.summary(), parsed.rationale(),
                    parsed.actionSlug(), parsed.parameters(), parsed.historicalCaseIds(), raw,
                    runtime.llmModel(), prompt.version(), evidence);
        } catch (RecommendationParseException exception) {
            throw new RecommendationGenerationException(
                    evidence(prompt, cases, raw, exception.code(), runtime, metadata), exception);
        } catch (LlmTimeoutException exception) {
            throw new RecommendationGenerationException(
                    evidence(prompt, cases, raw, GenerationErrorCode.LLM_TIMEOUT, runtime, metadata), exception);
        } catch (LlmUnavailableException exception) {
            throw new RecommendationGenerationException(
                    evidence(prompt, cases, raw, GenerationErrorCode.LLM_UNAVAILABLE, runtime, metadata), exception);
        }
    }

    private RecommendationEvidence evidence(
            ComposedPrompt prompt,
            List<HistoricalCase> cases,
            String raw,
            String errorCode,
            GenerationSettings runtime,
            ChatMetadata metadata) {
        return new RecommendationEvidence(
                runtime.llmModel(),
                prompt.version(),
                prompt.text(),
                prompt.sha256(),
                new JsonObject()
                        .put("temperature", runtime.temperature())
                        .put("seed", runtime.seed())
                        .put("topK", runtime.topK()),
                context(cases),
                raw,
                errorCode,
                runtime.configFingerprint(),
                (metadata == null ? ChatMetadata.of(chat.provider()) : metadata).toJson());
    }

    private static JsonObject context(List<HistoricalCase> cases) {
        JsonArray values = new JsonArray();
        cases.forEach(item -> values.add(new JsonObject()
                .put("alertId", item.alertId().toString())
                .put("score", item.score())
                .put("factualSummary", item.factualSummary())
                .put("previousAction", item.previousAction())
                .put("previousDecision", item.previousDecision())
                .put("occurredAt", item.occurredAt().toString())));
        return new JsonObject().put("cases", values);
    }

    private static void validateHistoricalIds(List<UUID> ids, List<HistoricalCase> cases) {
        Set<UUID> allowed = cases.stream()
                .map(HistoricalCase::alertId)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (!allowed.containsAll(new HashSet<>(ids))) {
            throw new RecommendationParseException(
                    "INVALID_HISTORICAL_CASE", "A resposta referenciou caso histórico não recuperado");
        }
    }

    private static void validateDeterministicConstraints(
            RecommendationDraft draft,
            String requiredClassification,
            Set<String> allowedActionSlugs) {
        if (!requiredClassification.equals(draft.classification())) {
            throw new RecommendationParseException(
                    "INVALID_CLASSIFICATION", "A classificação diverge do nível do alerta");
        }
        if (draft.actionSlug() != null && !allowedActionSlugs.contains(draft.actionSlug())) {
            throw new RecommendationParseException(
                    "INVALID_HISTORICAL_ACTION", "A ação não pertence ao histórico aprovado elegível");
        }
    }

    private static String classification(int level) {
        if (level <= 4) {
            return "LOW";
        }
        if (level <= 9) {
            return "MEDIUM";
        }
        if (level <= 13) {
            return "HIGH";
        }
        return "CRITICAL";
    }

    private static AlertSnapshot snapshot(RecommendationInput input) {
        if (input == null || input.alertId() == null || input.alert() == null) {
            throw new IllegalArgumentException("O alerta é obrigatório para gerar recomendação");
        }
        var alert = input.alert();
        return new AlertSnapshot(
                input.alertId(), alert.ruleId(), alert.level(), alert.description(), alert.agentId(), alert.payload());
    }
}
