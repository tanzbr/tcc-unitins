package br.edu.unitins.tcc.avaliacao;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;

import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.shared.ClockPort;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

/**
 * Importa fichas de referência ({@code {"sheets":[...]}}). Cada ficha é imutável por
 * {@code (scenarioId, version)}; o SHA-256 é calculado sobre os bytes recebidos de cada ficha.
 * Gabaritos nunca são enviados ao modelo.
 */
@ApplicationScoped
public class ReferenceSheetImportService {

    static final Set<String> FAMILIES = Set.of("HTTP_REQUEST", "SYN_FLOOD", "ARP_FLOODING");
    static final Set<String> GROUPS = Set.of("MALICIOSO", "BENIGNO", "AMBIGUO", "ADVERSARIAL");
    private static final String IDENTIFIER = "[A-Za-z0-9._-]{1,64}";
    private static final JsonFactory JSON = new JsonFactory();

    @Inject
    EntityManager entityManager;

    @Inject
    ClockPort clock;

    public record SheetImportResult(int created, int total) {
    }

    public SheetImportResult importSheets(byte[] content) {
        List<Sheet> sheets = parse(content == null ? new byte[0] : content);
        return QuarkusTransaction.requiringNew().call(() -> {
            int created = 0;
            for (Sheet sheet : sheets) {
                List<Tuple> existing = EvaluationSql.rows(entityManager,
                        "SELECT sha256 FROM reference_sheet WHERE scenario_id = ?1 AND version = ?2 FOR UPDATE",
                        sheet.scenarioId(), sheet.version());
                if (!existing.isEmpty()) {
                    if (!sheet.sha256().equals(EvaluationSql.text(existing.getFirst(), "sha256"))) {
                        throw new ClientErrorException("A ficha " + sheet.scenarioId() + " versão " + sheet.version()
                                + " já foi importada com outro conteúdo", Response.Status.CONFLICT);
                    }
                    continue;
                }
                EvaluationSql.update(entityManager, """
                        INSERT INTO reference_sheet (scenario_id, version, family, group_name, content, raw_content,
                                                     sha256, imported_at)
                        VALUES (?1, ?2, ?3, ?4, CAST(?5 AS jsonb), ?5, ?6, ?7)
                        """, sheet.scenarioId(), sheet.version(), sheet.family(), sheet.group(), sheet.raw(),
                        sheet.sha256(), clock.now());
                created++;
            }
            return new SheetImportResult(created, sheets.size());
        });
    }

    private static List<Sheet> parse(byte[] bytes) {
        List<Sheet> sheets = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        try (JsonParser parser = JSON.createParser(bytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT);
            if (parser.nextToken() != JsonToken.FIELD_NAME || !"sheets".equals(parser.currentName())) {
                throw invalid("O arquivo deve seguir o formato {\"sheets\":[...]}");
            }
            expect(parser.nextToken(), JsonToken.START_ARRAY);
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                int start = Math.toIntExact(parser.currentTokenLocation().getByteOffset());
                parser.skipChildren();
                int end = Math.toIntExact(parser.currentTokenLocation().getByteOffset()) + 1;
                Sheet sheet = sheet(Arrays.copyOfRange(bytes, start, end));
                if (!keys.add(sheet.scenarioId() + "@" + sheet.version())) {
                    throw invalid("A ficha " + sheet.scenarioId() + " aparece mais de uma vez");
                }
                sheets.add(sheet);
            }
            expect(parser.nextToken(), JsonToken.END_OBJECT);
            if (parser.nextToken() != null || sheets.isEmpty()) {
                throw invalid("O arquivo precisa conter ao menos uma ficha e nada além de \"sheets\"");
            }
        } catch (IOException exception) {
            throw invalid("O arquivo de fichas não é um JSON válido");
        }
        return sheets;
    }

    private static Sheet sheet(byte[] raw) {
        JsonObject json;
        try {
            json = new JsonObject(new String(raw, StandardCharsets.UTF_8));
        } catch (DecodeException exception) {
            throw invalid("Ficha com JSON inválido");
        }
        String scenarioId = json.getValue("scenarioId") instanceof String value ? value : null;
        String version = json.getValue("version") instanceof String value ? value : null;
        String family = json.getValue("family") instanceof String value ? value : null;
        String group = json.getValue("group") instanceof String value ? value : null;
        if (scenarioId == null || !scenarioId.matches(IDENTIFIER) || version == null || !version.matches(IDENTIFIER)) {
            throw invalid("Cada ficha precisa de scenarioId e version simples");
        }
        if (!FAMILIES.contains(family) || !GROUPS.contains(group)) {
            throw invalid("A ficha " + scenarioId + " tem família ou grupo desconhecido");
        }
        return new Sheet(scenarioId, version, family, group, new String(raw, StandardCharsets.UTF_8),
                FrozenManifestVerifier.sha256(raw));
    }

    private static void expect(JsonToken actual, JsonToken expected) {
        if (actual != expected) {
            throw invalid("O arquivo deve seguir o formato {\"sheets\":[...]}");
        }
    }

    private static BadRequestException invalid(String message) {
        return new BadRequestException(message);
    }

    private record Sheet(String scenarioId, String version, String family, String group, String raw, String sha256) {
    }
}
