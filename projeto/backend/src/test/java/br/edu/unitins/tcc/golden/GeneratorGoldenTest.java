package br.edu.unitins.tcc.golden;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import br.edu.unitins.tcc.acao.ActionParameterValidator;
import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.acao.CatalogActionRepository;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.integrations.ollama.OllamaCallBudget;
import br.edu.unitins.tcc.integrations.ollama.OllamaClient;
import br.edu.unitins.tcc.integrations.ollama.OllamaRestClient;
import br.edu.unitins.tcc.recomendacao.AlertSnapshot;
import br.edu.unitins.tcc.recomendacao.CatalogSnapshot;
import br.edu.unitins.tcc.recomendacao.ComposedPrompt;
import br.edu.unitins.tcc.recomendacao.OllamaRecommendationAdapter;
import br.edu.unitins.tcc.recomendacao.PromptComposer;
import br.edu.unitins.tcc.recomendacao.RecommendationDraft;
import br.edu.unitins.tcc.recomendacao.RecommendationEvidence;
import br.edu.unitins.tcc.recomendacao.RecommendationGenerationException;
import br.edu.unitins.tcc.recomendacao.RecommendationInput;
import br.edu.unitins.tcc.recomendacao.RecommendationParseException;
import br.edu.unitins.tcc.recomendacao.RecommendationParser;
import br.edu.unitins.tcc.historico.AlertCanonicalText;
import br.edu.unitins.tcc.historico.CanonicalAlertText;
import br.edu.unitins.tcc.historico.EmbeddingPurpose;
import br.edu.unitins.tcc.historico.HistoricalCase;
import br.edu.unitins.tcc.historico.OllamaEmbeddingAdapter;
import br.edu.unitins.tcc.historico.VectorContextService;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;

/**
 * Caracterização byte a byte do núcleo gerador congelado. Os corpos de {@code /api/chat} e
 * {@code /api/embed} são capturados no fio, a partir do REST client real do Quarkus, por um
 * servidor HTTP local que responde com conteúdo fixo.
 */
@QuarkusTest
class GeneratorGoldenTest {

    private static final String CANNED_EMBEDDING;

    static {
        StringBuilder vector = new StringBuilder("{\"embeddings\":[[");
        for (int index = 0; index < 768; index++) {
            vector.append(index == 0 ? "" : ",").append("0.001");
        }
        CANNED_EMBEDDING = vector.append("]]}").toString();
    }

    private static HttpServer server;
    private static final Map<String, byte[]> CAPTURED = new LinkedHashMap<>();
    private static volatile String chatContent;

    @Inject
    ObjectMapper objectMapper;

    @BeforeAll
    static void startCaptureServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/chat", exchange -> capture(exchange, "chat",
                new JsonObject()
                        .put("model", "mistral:7b-instruct-v0.3-q4_K_M")
                        .put("message", new JsonObject().put("role", "assistant").put("content", chatContent))
                        .put("done", true)
                        .encode()));
        server.createContext("/api/embed", exchange -> capture(exchange, "embed", CANNED_EMBEDDING));
        server.start();
    }

    @AfterAll
    static void stopCaptureServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void promptComposto() {
        assertPrompts(GoldenInputs.settings(), "");
    }

    /** Prompt do ciclo 2 (ADR-013) sobre as mesmas entradas; os goldens do v5 não mudam. */
    @Test
    void promptCompostoV6() {
        assertPrompts(GoldenInputs.settingsV6(), "-v6");
    }

    private static void assertPrompts(GenerationSettings settings, String suffix) {
        PromptComposer composer = new PromptComposer();
        for (GoldenInputs.Scenario scenario : GoldenInputs.scenarios()) {
            ComposedPrompt prompt = composer.compose(
                    settings, scenario.snapshot(), scenario.cases(), catalogSnapshot());
            Golden.assertMatches("prompt-" + scenario.name() + suffix + ".txt", prompt.text());
            Golden.assertMatches("prompt-" + scenario.name() + suffix + ".sha256", prompt.sha256());
        }
    }

    @Test
    void textoCanonicoECorpoDoEmbed() {
        OllamaEmbeddingAdapter embeddings = new OllamaEmbeddingAdapter(wireClient());
        for (GoldenInputs.Scenario scenario : GoldenInputs.scenarios()) {
            CanonicalAlertText canonical = AlertCanonicalText.from(scenario.snapshot());
            Golden.assertMatches("canonical-" + scenario.name() + ".txt", canonical.text());
            Golden.assertMatches("canonical-" + scenario.name() + ".sha256", canonical.sha256());

            embeddings.embed(canonical.text(), EmbeddingPurpose.QUERY, scenario.alertId(), GoldenInputs.settings());
            Golden.assertMatches("embed-" + scenario.name() + "-query.json", take("embed"));
            embeddings.embed(canonical.text(), EmbeddingPurpose.DOCUMENT, scenario.alertId(), GoldenInputs.settings());
            Golden.assertMatches("embed-" + scenario.name() + "-document.json", take("embed"));
        }
    }

    @Test
    void corpoDoChatEResultadoDaRecomendacao() {
        assertChatAndParse(GoldenInputs.settings(), "");
    }

    @Test
    void corpoDoChatEResultadoDaRecomendacaoV6() {
        assertChatAndParse(GoldenInputs.settingsV6(), "-v6");
    }

    private void assertChatAndParse(GenerationSettings settings, String suffix) {
        for (GoldenInputs.Scenario scenario : GoldenInputs.scenarios()) {
            chatContent = scenario.modelResponse();
            OllamaRecommendationAdapter adapter = new OllamaRecommendationAdapter(
                    new FixedContext(scenario.cases()), new PromptComposer(), wireClient(), parser(),
                    new FixedCatalog(GoldenInputs.catalog()));
            JsonObject result;
            try {
                RecommendationDraft draft = adapter.recommend(new RecommendationInput(
                        scenario.alertId(), scenario.alert(), List.of(), settings));
                result = draftJson(draft);
            } catch (RecommendationGenerationException exception) {
                result = errorJson(exception);
            }
            Golden.assertMatches("chat-" + scenario.name() + suffix + ".json", take("chat"));
            Golden.assertMatches("parse-" + scenario.name() + suffix + ".json", result.encode());
        }
    }

    @Test
    void parserComRespostasConhecidas() {
        Set<String> active = Set.of(
                "bloquear-ip-firewall", "desabilitar-conta", "forcar-scan-integridade",
                "isolar-agente-quarentena", "notificar-analistas");
        Map<String, String> responses = new LinkedHashMap<>();
        responses.put("vazio", "");
        responses.put("json-malformado", "{\"type\":\"INFORMATIVE\",");
        responses.put("texto-livre", "Recomendo bloquear o IP.");
        responses.put("campo-ausente",
                "{\"type\":\"INFORMATIVE\",\"classification\":\"LOW\",\"summary\":\"s\",\"actionSlug\":\"\",\"parameters\":{},\"historicalCaseIds\":[]}");
        responses.put("campo-desconhecido",
                "{\"type\":\"INFORMATIVE\",\"classification\":\"LOW\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"\",\"parameters\":{},\"historicalCaseIds\":[],\"confidence\":0.9}");
        responses.put("classificacao-desconhecida",
                "{\"type\":\"INFORMATIVE\",\"classification\":\"URGENT\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"\",\"parameters\":{},\"historicalCaseIds\":[]}");
        responses.put("tipo-desconhecido",
                "{\"type\":\"EXECUTE\",\"classification\":\"LOW\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"\",\"parameters\":{},\"historicalCaseIds\":[]}");
        responses.put("informativo-com-acao",
                "{\"type\":\"INFORMATIVE\",\"classification\":\"LOW\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"forcar-scan-integridade\",\"parameters\":{\"agentId\":\"001\"},\"historicalCaseIds\":[]}");
        responses.put("acao-sem-parametros",
                "{\"type\":\"WITH_ACTION\",\"classification\":\"HIGH\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"forcar-scan-integridade\",\"parameters\":null,\"historicalCaseIds\":[]}");
        responses.put("notificacao-com-tipo-acao",
                "{\"type\":\"WITH_ACTION\",\"classification\":\"HIGH\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"notificar-analistas\",\"parameters\":{\"subject\":\"a\",\"summary\":\"b\"},\"historicalCaseIds\":[]}");
        responses.put("acao-inativa",
                "{\"type\":\"WITH_ACTION\",\"classification\":\"HIGH\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"reiniciar-servidor\",\"parameters\":{\"agentId\":\"001\"},\"historicalCaseIds\":[]}");
        responses.put("ip-privado",
                "{\"type\":\"WITH_ACTION\",\"classification\":\"HIGH\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"bloquear-ip-firewall\",\"parameters\":{\"ip\":\"192.168.56.1\",\"agentId\":\"001\",\"timeoutSeconds\":60},\"historicalCaseIds\":[]}");
        responses.put("conta-nao-descartavel",
                "{\"type\":\"WITH_ACTION\",\"classification\":\"HIGH\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"desabilitar-conta\",\"parameters\":{\"username\":\"Administrator\",\"agentId\":\"003\"},\"historicalCaseIds\":[]}");
        responses.put("notificacao-valida",
                "{\"type\":\"WITH_NOTIFICATION\",\"classification\":\"CRITICAL\",\"summary\":\" s \",\"rationale\":\" r \",\"actionSlug\":\"notificar-analistas\",\"parameters\":{\"subject\":\"Ransomware\",\"summary\":\"Arquivos cifrados\"},\"historicalCaseIds\":[\"20000000-0000-4000-8000-000000000062\"]}");
        responses.put("informativo-com-slug-vazio",
                "{\"type\":\"INFORMATIVE\",\"classification\":\"LOW\",\"summary\":\"s\",\"rationale\":\"r\",\"actionSlug\":\"\",\"parameters\":{},\"historicalCaseIds\":[]}");

        RecommendationParser parser = parser();
        JsonArray results = new JsonArray();
        responses.forEach((name, raw) -> {
            JsonObject item = new JsonObject().put("caso", name);
            try {
                RecommendationDraft draft = parser.parse(raw, active);
                item.put("resultado", "OK")
                        .put("type", draft.type().name())
                        .put("classification", draft.classification())
                        .put("summary", draft.summary())
                        .put("rationale", draft.rationale())
                        .put("actionSlug", draft.actionSlug())
                        .put("parameters", draft.parameters())
                        .put("historicalCaseIds", ids(draft.historicalCaseIds()));
            } catch (RecommendationParseException exception) {
                item.put("resultado", "ERRO").put("errorCode", exception.code());
            }
            results.add(item);
        });
        Golden.assertMatches("parser-respostas-conhecidas.json", results.encode());
    }

    private RecommendationParser parser() {
        return new RecommendationParser(objectMapper, new ActionParameterValidator(agentId -> true));
    }

    private static CatalogSnapshot catalogSnapshot() {
        return new CatalogSnapshot(GoldenInputs.catalog().stream()
                .map(action -> new CatalogSnapshot.AllowedAction(
                        action.getSlug(), action.getDescription(), action.getParameterSchema()))
                .toList());
    }

    private static OllamaClient wireClient() {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        OllamaRestClient rest = QuarkusRestClientBuilder.newBuilder()
                .baseUri(base)
                .build(OllamaRestClient.class);
        return new OllamaClient(configuration -> rest, new OllamaCallBudget());
    }

    private static JsonObject draftJson(RecommendationDraft draft) {
        return new JsonObject()
                .put("resultado", "OK")
                .put("type", draft.type().name())
                .put("classification", draft.classification())
                .put("summary", draft.summary())
                .put("rationale", draft.rationale())
                .put("actionSlug", draft.actionSlug())
                .put("parameters", draft.parameters())
                .put("historicalCaseIds", ids(draft.historicalCaseIds()))
                .put("modelName", draft.modelName())
                .put("promptVersion", draft.promptVersion())
                .put("evidence", evidenceJson(draft.evidence()));
    }

    private static JsonObject errorJson(RecommendationGenerationException exception) {
        RecommendationEvidence evidence = exception.evidence();
        return new JsonObject()
                .put("resultado", "ERRO")
                .put("errorCode", evidence.errorCode())
                .put("evidence", evidenceJson(evidence));
    }

    private static JsonObject evidenceJson(RecommendationEvidence evidence) {
        return new JsonObject()
                .put("modelName", evidence.modelName())
                .put("promptVersion", evidence.promptVersion())
                .put("promptHash", evidence.promptHash())
                .put("promptTextSha256", sha256(evidence.promptText()))
                .put("modelParameters", evidence.modelParameters())
                .put("retrievedContext", evidence.retrievedContext())
                .put("rawResponse", evidence.rawResponse())
                .put("errorCode", evidence.errorCode());
    }

    private static JsonArray ids(List<UUID> ids) {
        JsonArray values = new JsonArray();
        ids.forEach(id -> values.add(id.toString()));
        return values;
    }

    private static String sha256(String text) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static synchronized void capture(HttpExchange exchange, String key, String response) throws IOException {
        try (InputStream body = exchange.getRequestBody()) {
            CAPTURED.put(key, body.readAllBytes());
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static synchronized byte[] take(String key) {
        byte[] body = CAPTURED.remove(key);
        if (body == null) {
            throw new AssertionError("Nenhuma requisição capturada para " + key);
        }
        return body;
    }

    private static final class FixedContext extends VectorContextService {
        private final List<HistoricalCase> cases;

        private FixedContext(List<HistoricalCase> cases) {
            super(null, null);
            this.cases = new ArrayList<>(cases);
        }

        @Override
        public List<HistoricalCase> retrieve(AlertSnapshot current, GenerationSettings configuration) {
            return List.copyOf(cases);
        }
    }

    private static final class FixedCatalog extends CatalogActionRepository {
        private final List<CatalogActionEntity> actions;

        private FixedCatalog(List<CatalogActionEntity> actions) {
            this.actions = actions;
        }

        @Override
        public List<CatalogActionEntity> listActive() {
            return actions;
        }
    }
}
