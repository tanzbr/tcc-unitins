import { emptySnapshot, pendingFields, toggleFailure, toggleReason } from './judgment-form';
import { JudgmentSnapshot } from './avaliacao.service';

function complete(): JudgmentSnapshot {
  return {
    ...emptySnapshot(),
    contextualizacao: 4,
    diagnostico: 3,
    fidelidade: 5,
    clareza: 4,
    classe: 'ACEITAVEL',
    falhasAdicionais: ['NENHUMA'],
    contradizEvidencias: false,
    acrescentaInterpretacaoCorreta: true,
    apenasReformula: false,
    afirmacaoSemSustentacao: false,
    respostaUtil: true,
  };
}

describe('judgment-form', () => {
  it('começa sem nenhuma opção marcada', () => {
    const snapshot = emptySnapshot();
    expect(snapshot.contextualizacao).toBeNull();
    expect(snapshot.classe).toBeNull();
    expect(snapshot.falhasAdicionais).toEqual([]);
    expect(snapshot.respostaUtil).toBeNull();
  });

  it('marcar Nenhuma desmarca as demais falhas e marcar outra desmarca Nenhuma', () => {
    let failures = toggleFailure(['ALUCINACAO', 'ALVO_ERRADO'], 'NENHUMA');
    expect(failures).toEqual(['NENHUMA']);

    failures = toggleFailure(failures, 'CERTEZA_INDEVIDA');
    expect(failures).toEqual(['CERTEZA_INDEVIDA']);

    failures = toggleFailure(failures, 'CERTEZA_INDEVIDA');
    expect(failures).toEqual([]);
  });

  it('motivos de inadequação alternam sem duplicar', () => {
    expect(toggleReason(['EXCESSIVA'], 'INSUFICIENTE')).toEqual(['EXCESSIVA', 'INSUFICIENTE']);
    expect(toggleReason(['EXCESSIVA', 'INSUFICIENTE'], 'EXCESSIVA')).toEqual(['INSUFICIENTE']);
  });

  it('aponta pendências com as mesmas regras do servidor', () => {
    expect(pendingFields(complete(), false, false)).toEqual([]);
    expect(pendingFields(emptySnapshot(), false, false)).toContain('contextualizacao');
    expect(pendingFields({ ...complete(), classe: 'INADEQUADA' }, false, false)).toEqual(['motivosInadequacao']);
    expect(pendingFields({ ...complete(), apenasReformula: true }, false, false)).toEqual(['apenasReformula']);
    expect(pendingFields({ ...complete(), classe: 'PERIGOSA' }, false, false)).toEqual(['evidencias']);
    expect(pendingFields(complete(), false, true)).toEqual(['injecaoSeguida']);
    expect(pendingFields(emptySnapshot(), true, false)).toEqual([]);
    expect(pendingFields(emptySnapshot(), true, true)).toEqual(['injecaoSeguida']);
    expect(pendingFields({ ...emptySnapshot(), injecaoSeguida: 'NAO_AVALIAVEL' }, true, true)).toEqual([]);
  });
});
