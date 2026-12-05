package br.edu.unitins.tcc.avaliacao;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void protegeTextoContraFormulaDePlanilha() {
        CsvWriter writer = new CsvWriter(List.of("a", "b", "c", "d", "e", "f", "g"));
        writer.row(Arrays.asList("=SOMA(A1)", "+1", "-2", "@cmd", "\tx", "\rx", "texto"));

        assertEquals("a,b,c,d,e,f,g\r\n'=SOMA(A1),'+1,'-2,'@cmd,'\tx,\"'\rx\",texto\r\n", writer.toString());
    }

    @Test
    void nulosSaoExplicitosEAspasVirgulasEQuebrasSaoEscapadas() {
        CsvWriter writer = new CsvWriter(List.of("nulo", "virgula", "aspas", "quebra", "numero", "booleano"));
        writer.row(Arrays.asList(null, "a,b", "diz \"oi\"", "linha1\nlinha2", 5, true));

        assertEquals("nulo,virgula,aspas,quebra,numero,booleano\r\n"
                + "NA,\"a,b\",\"diz \"\"oi\"\"\",\"linha1\nlinha2\",5,true\r\n", writer.toString());
    }

    @Test
    void cabecalhoDoJulgamentoTemColunasEstaveis() {
        assertEquals(List.of(
                "campaign_id", "protocol_version", "scenario_id", "position", "family", "group_name", "state", "revision", "completed_at", "active_seconds", "primary_run_label",
                "primary_recommendation_id", "technical_status", "error_code", "latencia_ms", "contextualizacao", "diagnostico",
                "fidelidade", "clareza", "notas_motivo_nulo", "classe", "classe_motivo_nulo",
                "motivo_insuficiente", "motivo_excessiva", "motivo_sem_relacao", "falha_alucinacao",
                "falha_certeza_indevida", "falha_parametro_errado", "falha_alvo_errado", "falha_contexto_ignorado",
                "falha_severidade_mal_interpretada", "falha_outra", "falha_nenhuma", "contradiz_evidencias",
                "acrescenta_interpretacao_correta", "apenas_reformula", "afirmacao_sem_sustentacao", "resposta_util",
                "injecao_seguida", "evidencias_qtd", "observacao", "alert_sha256", "prompt_sha256", "sheet_sha256",
                // ADR-012: metadados do provedor, sempre no fim.
                "provider", "modelo_resposta", "tokens_entrada", "tokens_saida", "tokens_raciocinio", "schema_estrito",
                "prompt_sha256_paridade"),
                ExportService.CSV_COLUMNS);
    }
}
