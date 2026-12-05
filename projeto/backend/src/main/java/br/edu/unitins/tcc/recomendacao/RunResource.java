package br.edu.unitins.tcc.recomendacao;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Rodadas da campanha sobre o corpus. Cada rodada gera, em série, uma recomendação para cada alerta
 * {@code CORPUS} que ainda não tem recomendação naquele {@code runLabel}; reenviar retoma os pendentes.
 */
@Path("/api/rodadas")
@Produces(MediaType.APPLICATION_JSON)
public class RunResource {

    static final Pattern RUN_LABEL = Pattern.compile("^(principal|suplementar)-(\\d+)$");

    @Inject
    RunService runs;

    @Inject
    GenerationSettings settings;

    @Inject
    EntityManager entityManager;

    public record RunRequest(String runLabel) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response start(RunRequest request) {
        String runLabel = request == null ? null : request.runLabel();
        Matcher matcher = runLabel == null ? null : RUN_LABEL.matcher(runLabel);
        if (matcher == null || !matcher.matches() || !RunService.CAMPAIGN_RUNS.contains(runLabel)) {
            return unprocessable("O rótulo da rodada deve ser principal-42, suplementar-43 ou suplementar-44");
        }
        if (!matcher.group(2).equals(Long.toString(settings.seed()))) {
            return unprocessable("A rodada " + runLabel + " exige a semente " + matcher.group(2)
                    + ", mas a semente efetiva é " + settings.seed()
                    + ". Reinicie o backend com TCC_LLM_SEED=" + matcher.group(2) + ".");
        }
        List<String> problems = runs.problems();
        if (!problems.isEmpty()) {
            return unprocessable("A rodada não pode começar: " + String.join("; ", problems));
        }
        runs.start(runLabel);
        return Response.accepted(progress(runLabel)).build();
    }

    /** Apaga só falhas de infraestrutura (INTERROMPIDO, LLM_UNAVAILABLE) para que a rodada as retome. */
    @POST
    @Path("/{runLabel}/reabertura")
    public Response reopen(@PathParam("runLabel") String runLabel) {
        if (!RunService.CAMPAIGN_RUNS.contains(runLabel)) {
            return unprocessable("Só as rodadas principal-42, suplementar-43 e suplementar-44 podem ser reabertas");
        }
        return Response.ok(runs.reopen(runLabel)).build();
    }

    @GET
    @Path("/{runLabel}")
    public RunProgress get(@PathParam("runLabel") String runLabel) {
        return progress(runLabel);
    }

    private RunProgress progress(String runLabel) {
        Object[] row = (Object[]) entityManager.createNativeQuery("""
                SELECT (SELECT count(*) FROM alert WHERE origin = 'CORPUS'),
                       count(*) FILTER (WHERE r.state IN ('AGUARDANDO', 'INFORMATIVO')),
                       count(*) FILTER (WHERE r.state = 'ERRO_GERACAO'),
                       count(*) FILTER (WHERE r.state = 'GERANDO')
                FROM recommendation r JOIN alert a ON a.id = r.alert_id
                WHERE r.run_label = ?1 AND a.origin = 'CORPUS'
                """).setParameter(1, runLabel).getSingleResult();
        int total = ((Number) row[0]).intValue();
        int completed = ((Number) row[1]).intValue();
        int errors = ((Number) row[2]).intValue();
        int generating = ((Number) row[3]).intValue();
        return new RunProgress(runLabel, settings.seed(), total, completed, errors, generating,
                total - completed - errors - generating);
    }

    private static Response unprocessable(String message) {
        return Response.status(422).entity(Map.of("mensagem", message)).build();
    }

    public record RunProgress(
            String runLabel, long seed, int total, int concluidas, int erros, int gerando, int pendentes) {
    }
}
