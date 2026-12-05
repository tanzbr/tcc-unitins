package br.edu.unitins.tcc.historico;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.edu.unitins.tcc.acao.CatalogActionEntity;
import br.edu.unitins.tcc.acao.CatalogActionRepository;
import br.edu.unitins.tcc.recomendacao.FrozenManifestVerifier;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.shared.ClockPort;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

/**
 * Importa o conjunto histórico fixo e versionado. Os embeddings de documento são calculados antes
 * da transação; a gravação é tudo ou nada. Decisões e alertas processados nunca entram aqui.
 */
@ApplicationScoped
public class HistoricalImportService {

    /** Versão da entrada do embedding (texto canônico com prefixo de propósito). */
    public static final int INPUT_VERSION = 1;
    private static final Set<String> DECISIONS = Set.of("APROVADA", "REJEITADA");

    private final HistoricalCaseRepository repository;
    private final CatalogActionRepository catalog;
    private final EmbeddingPort embeddings;
    private final GenerationSettings settings;
    private final ClockPort clock;
    private final ObjectMapper mapper;

    @Inject
    public HistoricalImportService(
            HistoricalCaseRepository repository,
            CatalogActionRepository catalog,
            EmbeddingPort embeddings,
            GenerationSettings settings,
            ClockPort clock,
            ObjectMapper mapper) {
        this.repository = repository;
        this.catalog = catalog;
        this.embeddings = embeddings;
        this.settings = settings;
        this.clock = clock;
        this.mapper = mapper.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    public HistoricalImportResult importFile(byte[] content) {
        String sha256 = FrozenManifestVerifier.sha256(content == null ? new byte[0] : content);
        HistoricalFileDto file = parse(content);
        List<Instant> occurredAt = validate(file);

        var existing = repository.findImport(file.version());
        if (existing.isPresent()) {
            return existingResult(existing.get(), sha256);
        }

        List<float[]> vectors = new ArrayList<>();
        List<String> canonicalHashes = new ArrayList<>();
        for (HistoricalFileDto.Case item : file.cases()) {
            CanonicalAlertText canonical = AlertCanonicalText.from(
                    item.ruleId(), item.level(), item.description(), item.agentId(), new JsonObject(item.payload()));
            vectors.add(embeddings.embed(canonical.text(), EmbeddingPurpose.DOCUMENT, item.id(), settings));
            canonicalHashes.add(canonical.sha256());
        }

        return QuarkusTransaction.requiringNew().call(() -> {
            var concurrent = repository.findImportForUpdate(file.version());
            if (concurrent.isPresent()) {
                return existingResult(concurrent.get(), sha256);
            }
            repository.deactivateAll();
            repository.persistImport(new HistoricalImportEntity(
                    file.version(), sha256, settings.embeddingModel(), INPUT_VERSION, clock.now()));
            for (int index = 0; index < file.cases().size(); index++) {
                repository.insertCase(file.version(), file.cases().get(index), occurredAt.get(index),
                        canonicalHashes.get(index), vectors.get(index), INPUT_VERSION, settings.embeddingModel());
            }
            return new HistoricalImportResult(file.version(), sha256, file.cases().size(), true);
        });
    }

    private HistoricalImportResult existingResult(HistoricalImportEntity existing, String sha256) {
        if (!existing.isActive()) {
            throw new ClientErrorException("A versão " + existing.getVersion()
                    + " está inativa e não pode ser reativada; importe uma nova versão do histórico",
                    Response.Status.CONFLICT);
        }
        if (!existing.getFileSha256().equals(sha256)) {
            throw new ClientErrorException(
                    "A versão " + existing.getVersion() + " já foi importada com outro conteúdo",
                    Response.Status.CONFLICT);
        }
        return new HistoricalImportResult(existing.getVersion(), sha256,
                Math.toIntExact(repository.countCases(existing.getVersion())), false);
    }

    private HistoricalFileDto parse(byte[] content) {
        try {
            HistoricalFileDto file = mapper.readValue(content, HistoricalFileDto.class);
            if (file == null) {
                throw new BadRequestException("O arquivo histórico está vazio");
            }
            return file;
        } catch (java.io.IOException exception) {
            throw new BadRequestException("O arquivo histórico não é um JSON válido no formato esperado");
        }
    }

    private List<Instant> validate(HistoricalFileDto file) {
        if (file.version() == null || !file.version().matches("[A-Za-z0-9._-]{1,64}")) {
            throw new BadRequestException("A versão do arquivo histórico é obrigatória e deve ser um identificador simples");
        }
        if (file.cases() == null || file.cases().isEmpty()) {
            throw new BadRequestException("O arquivo histórico precisa conter ao menos um caso");
        }
        Set<String> slugs = new HashSet<>(catalog.listAll().stream().map(CatalogActionEntity::getSlug).toList());
        Set<UUID> ids = new HashSet<>();
        List<Instant> occurredAt = new ArrayList<>();
        for (HistoricalFileDto.Case item : file.cases()) {
            if (item == null || item.id() == null || !ids.add(item.id())) {
                throw new BadRequestException("Cada caso histórico precisa de um id único");
            }
            if (blank(item.ruleId()) || item.level() == null || item.level() < 0 || blank(item.description())
                    || blank(item.factualSummary()) || item.payload() == null) {
                throw new BadRequestException("O caso " + item.id() + " não contém todos os campos obrigatórios");
            }
            if (item.previousDecision() != null && !DECISIONS.contains(item.previousDecision())) {
                throw new BadRequestException("A decisão anterior do caso " + item.id() + " deve ser APROVADA, REJEITADA ou nula");
            }
            if (item.previousAction() != null && !slugs.contains(item.previousAction())) {
                throw new BadRequestException("A ação anterior do caso " + item.id() + " não pertence ao catálogo");
            }
            occurredAt.add(instant(item));
        }
        return occurredAt;
    }

    private static Instant instant(HistoricalFileDto.Case item) {
        try {
            return Instant.parse(item.occurredAt());
        } catch (DateTimeParseException | NullPointerException exception) {
            throw new BadRequestException("A data do caso " + item.id() + " deve estar em ISO-8601 UTC");
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
