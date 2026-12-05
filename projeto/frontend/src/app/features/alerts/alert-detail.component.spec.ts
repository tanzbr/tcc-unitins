import { registerLocaleData } from '@angular/common';
import localePt from '@angular/common/locales/pt';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';

import { AlertDetailComponent } from './alert-detail.component';
import { AlertDetail, AlertService, Decision, RecommendationView } from './alert.service';

registerLocaleData(localePt);

function recommendation(overrides: Partial<RecommendationView> = {}): RecommendationView {
  return {
    id: 'rec-ao-vivo',
    runLabel: 'ao-vivo',
    seed: 42,
    state: 'AGUARDANDO',
    type: 'COM_ACAO',
    classification: 'HIGH',
    summary: 'Bloquear endereço de origem',
    rationale: 'A origem apresentou tentativas repetidas.',
    actionSlug: 'bloquear-ip-firewall',
    parameters: { ip: '203.0.113.45', agentId: '001', timeoutSeconds: 60 },
    historicalCaseIds: [],
    retrievedContext: { cases: [] },
    rawResponse: '{"type":"WITH_ACTION"}',
    llmModel: 'mistral:7b-instruct-v0.3-q4_K_M',
    promptVersion: 'recommendation-v5',
    promptSha256: 'a'.repeat(64),
    modelOptions: { temperature: 0, seed: 42, topK: 10 },
    errorCode: null,
    configFingerprint: 'f'.repeat(64),
    createdAt: '2026-09-22T10:00:06Z',
    finishedAt: '2026-09-22T10:00:09Z',
    decision: null,
    ...overrides,
  };
}

function detail(recommendations: RecommendationView[], payload: Record<string, unknown> = {}): AlertDetail {
  return {
    id: 'alerta-1',
    externalId: 'wazuh-42',
    origin: 'WAZUH',
    scenarioId: null,
    ruleId: '5712',
    level: 10,
    description: 'sshd: brute force',
    agentId: '001',
    occurredAt: '2026-09-22T10:00:00Z',
    receivedAt: '2026-09-22T10:00:05Z',
    payload,
    recommendations,
  };
}

const approved: Decision = {
  id: 'decisao-1',
  recomendacaoId: 'rec-ao-vivo',
  resultado: 'APROVADA',
  justificativa: null,
  previaSimulada: {
    executada: false,
    metodo: 'PUT',
    endpoint: '/active-response?agents_list=001',
  },
  operador: 'pesquisador',
  criadaEm: '2026-09-22T10:01:00Z',
};

describe('AlertDetailComponent', () => {
  let fixture: ComponentFixture<AlertDetailComponent>;
  let decide: ReturnType<typeof vi.fn>;

  function create(value: AlertDetail): void {
    decide = vi.fn().mockReturnValue(of(approved));
    TestBed.configureTestingModule({
      imports: [AlertDetailComponent],
      providers: [
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'pt-BR' },
        { provide: AlertService, useValue: { detail: () => of(value), decide } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: value.id }) } } },
      ],
    });
    fixture = TestBed.createComponent(AlertDetailComponent);
    fixture.detectChanges();
  }

  function element(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function button(label: string): HTMLButtonElement {
    const found = Array.from(element().querySelectorAll('button')).find((item) =>
      item.textContent?.includes(label),
    );
    if (!found) throw new Error(`Botão não encontrado: ${label}`);
    return found as HTMLButtonElement;
  }

  it('rejeição sem justificativa mantém o envio desabilitado', () => {
    create(detail([recommendation()]));

    expect(button('Rejeitar').disabled).toBe(true);

    const textarea = element().querySelector('textarea') as HTMLTextAreaElement;
    textarea.value = '   ';
    textarea.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(button('Rejeitar').disabled).toBe(true);

    textarea.value = 'IP pertence a parceiro.';
    textarea.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(button('Rejeitar').disabled).toBe(false);
  });

  it('aprovação confirmada mostra a prévia rotulada como não executada', () => {
    create(detail([recommendation()]));

    button('Aprovar').click();
    fixture.detectChanges();
    button('Confirmar aprovação').click();
    fixture.detectChanges();

    expect(decide).toHaveBeenCalledWith('rec-ao-vivo', { resultado: 'APROVADA', justificativa: null });
    const preview = element().querySelector('[data-testid="previa-simulada"]') as HTMLElement;
    expect(preview.textContent).toContain('Prévia da chamada — não executada');
    expect(preview.textContent).toContain('/active-response?agents_list=001');
  });

  it('decisão existente exibe a prévia sem oferecer nova decisão', () => {
    create(detail([recommendation({ decision: approved })]));

    expect(element().textContent).toContain('Prévia da chamada — não executada');
    expect(Array.from(element().querySelectorAll('button')).some((item) => item.textContent?.includes('Aprovar'))).toBe(false);
  });

  it('recomendação da campanha não oferece decisão', () => {
    create(detail([recommendation({ id: 'rec-campanha', runLabel: 'principal-42' })]));

    expect(element().textContent).toContain('julgada na área de avaliação');
    expect(element().querySelector('textarea')).toBeNull();
  });

  it('permite alternar entre as rodadas do alerta', () => {
    create(detail([
      recommendation({ id: 'r42', runLabel: 'principal-42', summary: 'Resumo da principal' }),
      recommendation({ id: 'r43', runLabel: 'suplementar-43', seed: 43, summary: 'Resumo da suplementar' }),
    ]));

    expect(element().textContent).toContain('Resumo da principal');
    fixture.componentInstance.selectRun('suplementar-43');
    fixture.detectChanges();
    expect(element().textContent).toContain('Resumo da suplementar');
  });

  it('renderiza o conteúdo externo do alerta como texto', () => {
    create(detail([recommendation({ rawResponse: '<img src=x onerror="alert(1)">' })], {
      full_log: "<script>alert('x')</script>",
    }));

    expect(element().querySelector('script')).toBeNull();
    expect(element().querySelector('img')).toBeNull();
    expect(element().textContent).toContain("<script>alert('x')</script>");
    expect(element().textContent).toContain('<img src=x onerror="alert(1)">');
  });
});
