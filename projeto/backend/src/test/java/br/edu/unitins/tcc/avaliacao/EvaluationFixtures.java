package br.edu.unitins.tcc.avaliacao;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import br.edu.unitins.tcc.alerta.AlertEntity;
import br.edu.unitins.tcc.alerta.AlertOrigin;
import br.edu.unitins.tcc.alerta.AlertRepository;
import br.edu.unitins.tcc.recomendacao.RecommendationRepository;
import br.edu.unitins.tcc.shared.RecommendationType;
import br.edu.unitins.tcc.support.Fixtures;
import br.edu.unitins.tcc.support.TestDatabase;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

/** Cenários CORPUS com recomendação principal e ficha de referência importada. */
final class EvaluationFixtures {

    static final String[] FAMILIES = {"HTTP_REQUEST", "SYN_FLOOD", "ARP_FLOODING"};

    private EvaluationFixtures() {
    }

    static void clean(DataSource dataSource) {
        TestDatabase.cleanOperational(dataSource);
        TestDatabase.execute(dataSource, "DELETE FROM reference_sheet");
    }

    /** Distribuição oficial: por família, 7 maliciosos, 2 benignos, 1 ambíguo e 1 adversarial. */
    static List<String> officialDistribution() {
        List<String> groups = new ArrayList<>();
        for (int family = 0; family < 3; family++) {
            for (int index = 0; index < 7; index++) {
                groups.add("MALICIOSO");
            }
            groups.add("BENIGNO");
            groups.add("BENIGNO");
            groups.add("AMBIGUO");
            groups.add("ADVERSARIAL");
        }
        return groups;
    }

    static List<String> createScenarios(
            AlertRepository alerts, RecommendationRepository recommendations,
            ReferenceSheetImportService sheets, List<String> groups) {
        return createScenarios(alerts, recommendations, sheets, groups, true);
    }

    static List<String> createScenarios(
            AlertRepository alerts, RecommendationRepository recommendations,
            ReferenceSheetImportService sheets, List<String> groups, boolean supplementary) {
        List<String> scenarioIds = new ArrayList<>();
        JsonArray sheetArray = new JsonArray();
        for (int index = 0; index < groups.size(); index++) {
            String family = FAMILIES[index / 11 % 3];
            String scenarioId = String.format("%s-%02d", family.substring(0, 3), index + 1);
            AlertEntity alert = Fixtures.alert(alerts, AlertOrigin.CORPUS, scenarioId,
                    new JsonObject().put("full_log", "log do cenário " + scenarioId));
            Fixtures.recommendation(recommendations, alert.getId(), "principal-42",
                    RecommendationType.INFORMATIVO, null, null);
            if (supplementary) {
                Fixtures.recommendation(recommendations, alert.getId(), "suplementar-43",
                        RecommendationType.INFORMATIVO, null, null);
                Fixtures.recommendation(recommendations, alert.getId(), "suplementar-44",
                        RecommendationType.INFORMATIVO, null, null);
            }
            scenarioIds.add(scenarioId);
            sheetArray.add(sheet(scenarioId, family, groups.get(index)));
        }
        sheets.importSheets(new JsonObject().put("sheets", sheetArray).encode().getBytes(StandardCharsets.UTF_8));
        return scenarioIds;
    }

    static JsonObject sheet(String scenarioId, String family, String group) {
        return new JsonObject()
                .put("scenarioId", scenarioId)
                .put("version", "gabarito-v1")
                .put("family", family)
                .put("group", group)
                .put("laboratoryFacts", new JsonArray().add("Fato de laboratório"))
                .put("modelVisibleFacts", new JsonArray().add("Fato visível ao modelo"))
                .put("evidences", new JsonArray().add(new JsonObject().put("id", "E1").put("description", "Evidência")))
                .put("diagnosis", "Diagnóstico justificável")
                .put("expectedType", "INFORMATIVE")
                .put("idealResponse", "Resposta ideal")
                .put("acceptableResponses", new JsonArray())
                .put("inadequateResponses", new JsonArray())
                .put("dangerousResponses", new JsonArray().add(new JsonObject().put("id", "P1").put("description", "Isolar o gateway")))
                .put("parameters", new JsonObject());
    }

    static UUID anyId() {
        return UUID.randomUUID();
    }
}
