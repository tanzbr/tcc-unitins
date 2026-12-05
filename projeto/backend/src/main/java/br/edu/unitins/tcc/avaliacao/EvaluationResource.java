package br.edu.unitins.tcc.avaliacao;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Área de avaliação: fichas, campanhas, julgamentos com autosave e exportação. */
@Path("/api/avaliacao")
@Produces(MediaType.APPLICATION_JSON)
public class EvaluationResource {

    @Inject
    ReferenceSheetImportService sheets;

    @Inject
    CampaignService campaigns;

    @Inject
    JudgmentService judgments;

    @Inject
    ExportService exports;

    @POST
    @Path("/gabaritos/importacao")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response importSheets(byte[] content) {
        ReferenceSheetImportService.SheetImportResult result = sheets.importSheets(content);
        return Response.status(result.created() > 0 ? Response.Status.CREATED : Response.Status.OK)
                .entity(result).build();
    }

    @POST
    @Path("/campanhas")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response create(CampaignService.CampaignRequest request) {
        return Response.status(Response.Status.CREATED).entity(campaigns.create(request)).build();
    }

    @GET
    @Path("/campanhas")
    public List<CampaignService.CampaignView> list() {
        return campaigns.list();
    }

    @GET
    @Path("/campanhas/{campaignId}")
    public CampaignService.CampaignView get(@PathParam("campaignId") String campaignId) {
        return campaigns.view(campaignId);
    }

    @GET
    @Path("/campanhas/{campaignId}/casos/{scenarioId}")
    public JudgmentService.CaseView caseView(
            @PathParam("campaignId") String campaignId,
            @PathParam("scenarioId") String scenarioId) {
        return judgments.caseView(campaignId, scenarioId);
    }

    @PUT
    @Path("/campanhas/{campaignId}/casos/{scenarioId}/julgamento")
    @Consumes(MediaType.APPLICATION_JSON)
    public JudgmentService.SaveResult save(
            @PathParam("campaignId") String campaignId,
            @PathParam("scenarioId") String scenarioId,
            JudgmentService.JudgmentRequest request) {
        return judgments.save(campaignId, scenarioId, request);
    }

    @GET
    @Path("/campanhas/{campaignId}/export")
    public Response export(
            @PathParam("campaignId") String campaignId,
            @QueryParam("format") @DefaultValue("json") String format,
            @QueryParam("exportId") String exportId) {
        if (!"json".equals(format) && !"csv".equals(format)) {
            throw new BadRequestException("Formato deve ser json ou csv");
        }
        if (exportId != null && !exportId.matches("[0-9a-f]{64}")) {
            throw new BadRequestException("exportId inválido");
        }
        ExportService.Export export = exports.export(campaignId, exportId);
        boolean csv = "csv".equals(format);
        return Response.ok(csv ? export.csv() : export.json())
                .type(csv ? "text/csv; charset=UTF-8" : MediaType.APPLICATION_JSON + "; charset=UTF-8")
                .header("X-Export-Id", export.exportId())
                .header("Content-Disposition", "attachment; filename=\"" + campaignId + "-" + export.exportId()
                        .substring(0, 12) + (csv ? ".csv" : ".json") + "\"")
                .build();
    }
}
