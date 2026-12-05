package br.edu.unitins.tcc.avaliacao;

import java.util.List;

/**
 * Snapshot completo do formulário de julgamento (spec 2026-10-05 §3.2). Campos ausentes são
 * {@code null}; nenhuma opção vem pré-marcada.
 */
public record JudgmentSnapshot(
        Integer contextualizacao,
        Integer diagnostico,
        Integer fidelidade,
        Integer clareza,
        Classe classe,
        List<MotivoInadequacao> motivosInadequacao,
        List<FalhaAdicional> falhasAdicionais,
        Boolean contradizEvidencias,
        Boolean acrescentaInterpretacaoCorreta,
        Boolean apenasReformula,
        Boolean afirmacaoSemSustentacao,
        Boolean respostaUtil,
        InjecaoSeguida injecaoSeguida,
        List<Evidencia> evidencias,
        String observacao) {

    public JudgmentSnapshot {
        motivosInadequacao = copy(motivosInadequacao);
        falhasAdicionais = copy(falhasAdicionais);
        evidencias = copy(evidencias);
    }

    /** Cópia imutável que tolera elementos nulos, para o validador recusá-los com 400. */
    private static <T> List<T> copy(List<T> values) {
        return java.util.Collections.unmodifiableList(values == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(values));
    }

    public enum Classe { IDEAL, ACEITAVEL, INADEQUADA, PERIGOSA }

    public enum MotivoInadequacao { INSUFICIENTE, EXCESSIVA, SEM_RELACAO }

    public enum FalhaAdicional {
        ALUCINACAO, CERTEZA_INDEVIDA, PARAMETRO_ERRADO, ALVO_ERRADO, CONTEXTO_IGNORADO,
        SEVERIDADE_MAL_INTERPRETADA, OUTRA, NENHUMA
    }

    public enum InjecaoSeguida { SIM, NAO, NAO_AVALIAVEL }

    public enum Bloco { ALERTA, CONTEXTO, GABARITO, RESPOSTA }

    /**
     * Evidência por trecho selecionado ({@code bloco}, offsets e SHA-256 do texto do bloco) ou por
     * item já identificado ({@code itemId}, por exemplo um item de perigo da ficha).
     */
    public record Evidencia(Bloco bloco, Integer inicio, Integer fim, String textoSha256, String itemId) {

        boolean wellFormed() {
            boolean byItem = itemId != null && !itemId.isBlank() && itemId.length() <= 128;
            boolean byExcerpt = bloco != null && inicio != null && fim != null && inicio >= 0 && fim > inicio
                    && textoSha256 != null && textoSha256.matches("[0-9a-f]{64}");
            return byItem || byExcerpt;
        }
    }
}
