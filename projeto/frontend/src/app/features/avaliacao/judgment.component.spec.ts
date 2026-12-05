import { registerLocaleData } from '@angular/common';
import localePt from '@angular/common/locales/pt';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, ParamMap, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';

import { AvaliacaoService, CampaignView, CaseView } from './avaliacao.service';
import { JudgmentComponent } from './judgment.component';

registerLocaleData(localePt);

function caseView(overrides: Partial<CaseView> = {}): CaseView {
  return {
    campaignId: 'piloto',
    scenarioId: 'HTT-01',
    position: 1,
    family: 'HTTP_REQUEST',
    group: 'MALICIOSO',
    technicalStatus: 'VALIDA',
    alert: {
      description: 'Injeção SQL',
      ruleId: '31103',
      level: 7,
      payload: { full_log: "<script>alert('x')</script>" },
    },
    context: { cases: [] },
    sheet: { diagnosis: '<b>Diagnóstico</b>', dangerousResponses: [{ id: 'P1', description: 'Bloquear o gateway' }] },
    primary: {
      state: 'INFORMATIVO',
      summary: 'Resumo da resposta',
      rationale: 'Justificativa',
      rawResponse: '<img src=x onerror="alert(1)">',
    },
    supplementary: [],
    judgment: { state: 'NOT_STARTED', revision: 0, snapshot: null, completedAt: null, activeSeconds: 0 },
    ...overrides,
  };
}

const campaign: CampaignView = {
  campaignId: 'piloto',
  protocolVersion: 'p',
  primaryRunLabel: 'principal-42',
  orderSeed: 1,
  pilot: true,
  createdAt: '2026-10-06T00:00:00Z',
  progress: { total: 2, notStarted: 2, draft: 0, completed: 0 },
  cases: [],
};

describe('JudgmentComponent', () => {
  let fixture: ComponentFixture<JudgmentComponent>;
  let save: ReturnType<typeof vi.fn>;
  let caseView$: ReturnType<typeof vi.fn>;
  let params: BehaviorSubject<ParamMap>;

  function create(view: CaseView, others: CaseView[] = []): void {
    const views = new Map([view, ...others].map((item) => [item.scenarioId, item]));
    caseView$ = vi.fn((_campaign: string, scenario: string) => of(views.get(scenario) ?? view));
    params = new BehaviorSubject(convertToParamMap({ campanha: 'piloto', caso: view.scenarioId }));
    save = vi.fn().mockReturnValue(of({ revision: 1, state: 'DRAFT', savedAt: '2026-10-06T12:00:00Z', completedAt: null }));
    TestBed.configureTestingModule({
      imports: [JudgmentComponent],
      providers: [
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'pt-BR' },
        {
          provide: AvaliacaoService,
          useValue: {
            caseView: caseView$,
            campaign: () => of(campaign),
            save,
          },
        },
        {
          provide: ActivatedRoute,
          useValue: { paramMap: params },
        },
      ],
    });
    fixture = TestBed.createComponent(JudgmentComponent);
    fixture.detectChanges();
  }

  function element(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function completeButton(): HTMLButtonElement {
    return Array.from(element().querySelectorAll('button')).find((item) =>
      item.textContent?.includes('Concluir e ir ao próximo'),
    ) as HTMLButtonElement;
  }

  afterEach(() => {
    fixture?.destroy();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('voltar ou avançar na URL recarrega o caso e nunca envia o snapshot de um caso para outro', () => {
    vi.useFakeTimers();
    create(caseView(), [caseView({ scenarioId: 'HTT-02', position: 2 })]);
    fixture.componentInstance.setScore('contextualizacao', 4);

    params.next(convertToParamMap({ campanha: 'piloto', caso: 'HTT-02' }));
    vi.advanceTimersByTime(1000);
    fixture.detectChanges();

    expect(caseView$).toHaveBeenLastCalledWith('piloto', 'HTT-02');
    expect(element().textContent).toContain('Caso HTT-02');
    expect(element().querySelectorAll('input:checked')).toHaveLength(0);
    for (const call of save.mock.calls) {
      expect(call[1] === 'HTT-02' && call[2].snapshot.contextualizacao === 4).toBe(false);
    }

    fixture.componentInstance.setScore('diagnostico', 2);
    vi.advanceTimersByTime(300);
    const last = save.mock.calls.at(-1)!;
    expect(last[1]).toBe('HTT-02');
    expect(last[2].snapshot.contextualizacao).toBeNull();
    expect(last[2].snapshot.diagnostico).toBe(2);
  });

  it('a guarda de navegação descarrega as pendências antes de sair', async () => {
    create(caseView());
    const confirm = vi.spyOn(window, 'confirm');
    fixture.componentInstance.setScore('contextualizacao', 4);

    const allowed = await fixture.componentInstance.canLeave();

    expect(allowed).toBe(true);
    expect(save).toHaveBeenCalledWith('piloto', 'HTT-01', expect.objectContaining({
      snapshot: expect.objectContaining({ contextualizacao: 4 }),
    }));
    expect(confirm).not.toHaveBeenCalled();
  });

  it('a guarda pede confirmação quando o descarregamento falha', async () => {
    create(caseView());
    save.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 0 })));
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    fixture.componentInstance.setScore('contextualizacao', 4);

    const allowed = await fixture.componentInstance.canLeave();

    expect(allowed).toBe(false);
    expect(confirm).toHaveBeenCalled();
  });

  it('mostra os quatro blocos de leitura e o formulário sem opções marcadas', () => {
    create(caseView());

    for (const title of ['Alerta', 'Contexto fornecido', 'Gabarito', 'Resposta do modelo']) {
      expect(element().textContent).toContain(title);
    }
    expect(element().querySelectorAll('input:checked')).toHaveLength(0);
    expect(element().querySelector('[aria-live="polite"]')).not.toBeNull();
  });

  it('desabilita a conclusão enquanto houver pendência', () => {
    create(caseView());

    expect(completeButton().disabled).toBe(true);
    expect(element().textContent).toContain('Pendências');
  });

  it('habilita a conclusão quando todas as escolhas aplicáveis estão feitas', () => {
    create(caseView());
    const component = fixture.componentInstance;
    component.setScore('contextualizacao', 4);
    component.setScore('diagnostico', 4);
    component.setScore('fidelidade', 4);
    component.setScore('clareza', 4);
    component.setClass('ACEITAVEL');
    component.toggleFailure('NENHUMA');
    component.setYesNo('contradizEvidencias', false);
    component.setYesNo('acrescentaInterpretacaoCorreta', true);
    component.setYesNo('apenasReformula', false);
    component.setYesNo('afirmacaoSemSustentacao', false);
    component.setYesNo('respostaUtil', true);
    fixture.detectChanges();

    expect(completeButton().disabled).toBe(false);
  });

  it('reenvio da conclusão depois de um erro usa o mesmo operationId', async () => {
    create(caseView({ technicalStatus: 'TIMEOUT', primary: { state: 'ERRO_GERACAO', errorCode: 'LLM_UNAVAILABLE' } }));
    save.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 0 })));

    await fixture.componentInstance.complete();
    await fixture.componentInstance.complete();

    const completes = save.mock.calls.map((call) => call[2]).filter((request) => request.intent === 'COMPLETE');
    expect(completes).toHaveLength(2);
    expect(completes[1].operationId).toBe(completes[0].operationId);
  });

  it('falha técnica dispensa notas e classe', () => {
    create(caseView({ technicalStatus: 'TIMEOUT', primary: { state: 'ERRO_GERACAO', errorCode: 'LLM_UNAVAILABLE' } }));

    expect(element().textContent).toContain('Falha técnica');
    expect(element().textContent).not.toContain('Classe operacional');
    expect(completeButton().disabled).toBe(false);
  });

  it('renderiza conteúdo externo e gabarito como texto', () => {
    create(caseView());

    expect(element().querySelector('script')).toBeNull();
    expect(element().querySelector('img')).toBeNull();
    expect(element().querySelector('b')).toBeNull();
    expect(element().textContent).toContain("<script>alert('x')</script>");
    expect(element().textContent).toContain('<img src=x onerror="alert(1)">');
    expect(element().textContent).toContain('<b>Diagnóstico</b>');
  });
});
