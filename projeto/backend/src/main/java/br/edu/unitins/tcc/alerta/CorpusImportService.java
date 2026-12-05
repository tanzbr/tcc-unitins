package br.edu.unitins.tcc.alerta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;

import br.edu.unitins.tcc.integrations.wazuh.WazuhSourceMapper;
import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.shared.ClockPort;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ServiceUnavailableException;

/**
 * Importa um lote do corpus capturado: {@code {"alerts":[{"scenarioId":"SYN-01","source":{...}}]}}.
 * O SHA-256 de cada alerta é calculado sobre os bytes UTF-8 do {@code _source} recebido, sem
 * reserialização. O lote é tudo ou nada e nenhum alerta é processado na importação.
 */
@ApplicationScoped
public class CorpusImportService {

    private static final JsonFactory JSON = new JsonFactory();

    private final AlertIngestionService ingestion;
    private final EntityManager entityManager;
    private final ClockPort clock;

    @Inject
    public CorpusImportService(AlertIngestionService ingestion, EntityManager entityManager, ClockPort clock) {
        this.ingestion = ingestion;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    public CorpusImportResult importBatch(byte[] content) {
        byte[] bytes = content == null ? new byte[0] : content;
        String fileSha256 = FrozenManifestVerifier.sha256(bytes);
        List<Entry> entries = parse(bytes);
        return QuarkusTransaction.requiringNew().call(() -> {
            int created = 0;
            for (Entry entry : entries) {
                if (ingestion.ingest(entry.alert(), AlertOrigin.CORPUS, entry.scenarioId(), entry.sha256(), entry.raw())
                        .created()) {
                    created++;
                }
            }
            if (created > 0) {
                entityManager.persist(new CorpusImportEntity(UUID.randomUUID(), fileSha256, clock.now(), created));
            }
            return new CorpusImportResult(created, entries.size(), fileSha256);
        });
    }

    private static List<Entry> parse(byte[] bytes) {
        List<Entry> entries = new ArrayList<>();
        Set<String> scenarios = new HashSet<>();
        Set<String> externalIds = new HashSet<>();
        try (JsonParser parser = JSON.createParser(bytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT);
            boolean found = false;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!"alerts".equals(field)) {
                    throw invalid("Campo não permitido no lote: " + field);
                }
                found = true;
                expect(parser.nextToken(), JsonToken.START_ARRAY);
                while (parser.nextToken() == JsonToken.START_OBJECT) {
                    Entry entry = entry(parser, bytes);
                    if (!scenarios.add(entry.scenarioId())) {
                        throw invalid("O cenário " + entry.scenarioId() + " aparece mais de uma vez no lote");
                    }
                    if (!externalIds.add(entry.alert().externalId())) {
                        throw invalid("O alerta " + entry.alert().externalId() + " aparece mais de uma vez no lote");
                    }
                    entries.add(entry);
                }
            }
            if (!found || entries.isEmpty()) {
                throw invalid("O lote precisa conter ao menos um alerta em \"alerts\"");
            }
            if (parser.nextToken() != null) {
                throw invalid("Conteúdo após o fim do lote");
            }
        } catch (IOException exception) {
            throw invalid("O lote do corpus não é um JSON válido");
        }
        return entries;
    }

    private static Entry entry(JsonParser parser, byte[] bytes) throws IOException {
        String scenarioId = null;
        byte[] source = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            JsonToken value = parser.nextToken();
            if ("scenarioId".equals(field) && value == JsonToken.VALUE_STRING) {
                scenarioId = parser.getText();
            } else if ("source".equals(field) && value == JsonToken.START_OBJECT) {
                int start = Math.toIntExact(parser.currentTokenLocation().getByteOffset());
                parser.skipChildren();
                int end = Math.toIntExact(parser.currentTokenLocation().getByteOffset()) + 1;
                source = Arrays.copyOfRange(bytes, start, end);
            } else {
                throw invalid("Campo inválido em um alerta do lote: " + field);
            }
        }
        if (scenarioId == null || !scenarioId.matches("[A-Za-z0-9._-]{1,64}") || source == null) {
            throw invalid("Cada alerta precisa de scenarioId simples e do documento source");
        }
        IncomingAlert alert;
        try {
            JsonObject document = new JsonObject(new String(source, StandardCharsets.UTF_8));
            requireTypes(document, scenarioId);
            alert = WazuhAlertSourceAdapter.normalize(WazuhSourceMapper.toAlert(document, null));
        } catch (ServiceUnavailableException | DecodeException | ClassCastException exception) {
            throw invalid("O documento source do cenário " + scenarioId + " está incompleto ou inválido");
        }
        return new Entry(scenarioId, alert, FrozenManifestVerifier.sha256(source), new String(source, StandardCharsets.UTF_8));
    }

    /** Tipos exigidos dos campos usados pelo gerador; tipos errados são entrada inválida (400). */
    private static void requireTypes(JsonObject source, String scenarioId) {
        Object rule = source.getValue("rule");
        Object agent = source.getValue("agent");
        boolean valid = source.getValue("id") instanceof String
                && source.getValue("timestamp") instanceof String
                && rule instanceof JsonObject ruleObject
                && ruleObject.getValue("id") instanceof String
                && ruleObject.getValue("description") instanceof String
                && (ruleObject.getValue("level") instanceof Integer || ruleObject.getValue("level") instanceof Long)
                && agent instanceof JsonObject agentObject
                && agentObject.getValue("id") instanceof String;
        if (!valid) {
            throw invalid("O documento source do cenário " + scenarioId
                    + " tem tipos inválidos: id, timestamp, rule.id, rule.description e agent.id devem ser texto,"
                    + " e rule.level, inteiro");
        }
    }

    private static void expect(JsonToken actual, JsonToken expected) {
        if (actual != expected) {
            throw invalid("O lote do corpus não segue o formato {\"alerts\":[...]}");
        }
    }

    private static BadRequestException invalid(String message) {
        return new BadRequestException(message);
    }

    private record Entry(String scenarioId, IncomingAlert alert, String sha256, String raw) {
    }
}
