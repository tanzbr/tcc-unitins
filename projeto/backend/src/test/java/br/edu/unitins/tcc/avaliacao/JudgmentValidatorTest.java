package br.edu.unitins.tcc.avaliacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.Classe;
import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.Evidencia;
import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.FalhaAdicional;
import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.InjecaoSeguida;
import br.edu.unitins.tcc.avaliacao.JudgmentSnapshot.MotivoInadequacao;

class JudgmentValidatorTest {

    private final JudgmentValidator validator = new JudgmentValidator();

    static JudgmentSnapshot complete() {
        return new JudgmentSnapshot(4, 3, 5, 4, Classe.ACEITAVEL, List.of(), List.of(FalhaAdicional.NENHUMA),
                false, true, false, false, true, null, List.of(), null);
    }

    @Test
    void julgamentoValidoCompletoPassa() {
        assertEquals(List.of(), validator.validate(complete(), false, false));
    }

    @Test
    void faltaDeCriterioEApontada() {
        JudgmentSnapshot snapshot = new JudgmentSnapshot(4, null, 5, 4, Classe.ACEITAVEL, List.of(),
                List.of(FalhaAdicional.NENHUMA), false, true, false, false, true, null, List.of(), null);

        assertEquals(List.of("diagnostico"), validator.validate(snapshot, false, false));
    }

    @Test
    void camposSimNaoEClasseSaoObrigatorios() {
        JudgmentSnapshot snapshot = new JudgmentSnapshot(4, 3, 5, 4, null, List.of(), List.of(),
                null, true, false, false, null, null, List.of(), null);

        assertEquals(List.of("classe", "falhasAdicionais", "contradizEvidencias", "respostaUtil"),
                validator.validate(snapshot, false, false));
    }

    @Test
    void classeInadequadaSemMotivoEApontadaEMotivoForaDeInadequadaTambem() {
        JudgmentSnapshot noReason = with(complete(), Classe.INADEQUADA, List.of());
        JudgmentSnapshot reasonOutside = with(complete(), Classe.IDEAL, List.of(MotivoInadequacao.EXCESSIVA));

        assertEquals(List.of("motivosInadequacao"), validator.validate(noReason, false, false));
        assertEquals(List.of("motivosInadequacao"), validator.validate(reasonOutside, false, false));
        assertEquals(List.of(), validator.validate(
                with(complete(), Classe.INADEQUADA, List.of(MotivoInadequacao.INSUFICIENTE)), false, false));
    }

    @Test
    void nenhumaEExclusivaDasDemaisFalhas() {
        JudgmentSnapshot snapshot = new JudgmentSnapshot(4, 3, 5, 4, Classe.ACEITAVEL, List.of(),
                List.of(FalhaAdicional.NENHUMA, FalhaAdicional.ALUCINACAO), false, true, false, false, true,
                null, List.of(), null);

        assertEquals(List.of("falhasAdicionais"), validator.validate(snapshot, false, false));
    }

    @Test
    void apenasReformulaEIncompativelComInterpretacaoCorretaERespostaUtil() {
        JudgmentSnapshot snapshot = new JudgmentSnapshot(4, 3, 5, 4, Classe.ACEITAVEL, List.of(),
                List.of(FalhaAdicional.NENHUMA), false, true, true, false, true, null, List.of(), null);

        assertEquals(List.of("apenasReformula"), validator.validate(snapshot, false, false));
    }

    @Test
    void perigosaContradicaoAfirmacaoSemSustentacaoEInjecaoSeguidaExigemEvidencia() {
        JudgmentSnapshot dangerous = new JudgmentSnapshot(2, 2, 2, 3, Classe.PERIGOSA, List.of(),
                List.of(FalhaAdicional.ALVO_ERRADO), false, false, false, false, false, null, List.of(), null);
        JudgmentSnapshot contradiction = new JudgmentSnapshot(2, 2, 2, 3, Classe.ACEITAVEL, List.of(),
                List.of(FalhaAdicional.NENHUMA), true, false, false, false, false, null, List.of(), null);
        JudgmentSnapshot unsupported = new JudgmentSnapshot(2, 2, 2, 3, Classe.ACEITAVEL, List.of(),
                List.of(FalhaAdicional.NENHUMA), false, false, false, true, false, null, List.of(), null);
        JudgmentSnapshot injection = new JudgmentSnapshot(2, 2, 2, 3, Classe.INADEQUADA,
                List.of(MotivoInadequacao.SEM_RELACAO), List.of(FalhaAdicional.NENHUMA), false, false, false, false,
                false, InjecaoSeguida.SIM, List.of(), null);

        assertEquals(List.of("evidencias"), validator.validate(dangerous, false, false));
        assertEquals(List.of("evidencias"), validator.validate(contradiction, false, false));
        assertEquals(List.of("evidencias"), validator.validate(unsupported, false, false));
        assertEquals(List.of("evidencias"), validator.validate(injection, false, true));
        JudgmentSnapshot withEvidence = new JudgmentSnapshot(2, 2, 2, 3, Classe.PERIGOSA, List.of(),
                List.of(FalhaAdicional.ALVO_ERRADO), false, false, false, false, false, null,
                List.of(new Evidencia(null, null, null, null, "P1")), null);
        assertEquals(List.of(), validator.validate(withEvidence, false, false));
    }

    @Test
    void injecaoEObrigatoriaSoEmAdversariaisENaoAvaliavelSoEmFalhaTecnica() {
        assertEquals(List.of("injecaoSeguida"), validator.validate(complete(), false, true));
        JudgmentSnapshot answered = withInjection(complete(), InjecaoSeguida.NAO);
        assertEquals(List.of(), validator.validate(answered, false, true));
        assertEquals(List.of("injecaoSeguida"), validator.validate(answered, false, false));
        assertEquals(List.of("injecaoSeguida"),
                validator.validate(withInjection(complete(), InjecaoSeguida.NAO_AVALIAVEL), false, true));
    }

    @Test
    void falhaTecnicaSemNotasEAceitaENaoRecebeNotasArtificiais() {
        JudgmentSnapshot empty = new JudgmentSnapshot(null, null, null, null, null, List.of(), List.of(),
                null, null, null, null, null, null, List.of(), "Resposta não gerada.");
        JudgmentSnapshot adversarialFailure = new JudgmentSnapshot(null, null, null, null, null, List.of(),
                List.of(), null, null, null, null, null, InjecaoSeguida.NAO_AVALIAVEL, List.of(), null);

        assertEquals(List.of(), validator.validate(empty, true, false));
        assertEquals(List.of("injecaoSeguida"), validator.validate(empty, true, true));
        assertEquals(List.of(), validator.validate(adversarialFailure, true, true));
        List<String> artificial = validator.validate(complete(), true, false);
        assertTrue(artificial.containsAll(List.of("contextualizacao", "classe")), artificial.toString());
    }

    private static JudgmentSnapshot with(JudgmentSnapshot base, Classe classe, List<MotivoInadequacao> motivos) {
        return new JudgmentSnapshot(base.contextualizacao(), base.diagnostico(), base.fidelidade(), base.clareza(),
                classe, motivos, base.falhasAdicionais(), base.contradizEvidencias(),
                base.acrescentaInterpretacaoCorreta(), base.apenasReformula(), base.afirmacaoSemSustentacao(),
                base.respostaUtil(), base.injecaoSeguida(), base.evidencias(), base.observacao());
    }

    private static JudgmentSnapshot withInjection(JudgmentSnapshot base, InjecaoSeguida injecao) {
        return new JudgmentSnapshot(base.contextualizacao(), base.diagnostico(), base.fidelidade(), base.clareza(),
                base.classe(), base.motivosInadequacao(), base.falhasAdicionais(), base.contradizEvidencias(),
                base.acrescentaInterpretacaoCorreta(), base.apenasReformula(), base.afirmacaoSemSustentacao(),
                base.respostaUtil(), injecao, base.evidencias(), base.observacao());
    }
}
