import { Subject, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';

import { Autosave, AutosaveRequest, AutosaveResult } from './autosave';

interface Draft {
  nota: number;
  texto?: string;
}

describe('Autosave', () => {
  let sent: AutosaveRequest<Draft>[];
  let responses: Subject<AutosaveResult>[];
  let ids: number;
  let autosave: Autosave<Draft>;

  beforeEach(() => {
    vi.useFakeTimers();
    sent = [];
    responses = [];
    ids = 0;
    autosave = new Autosave<Draft>(
      (request) => {
        sent.push(request);
        const response = new Subject<AutosaveResult>();
        responses.push(response);
        return response;
      },
      0,
      300,
      () => `op-${++ids}`,
    );
  });

  afterEach(() => {
    autosave.dispose();
    vi.useRealTimers();
  });

  it('agrupa mudanças dentro de 300 ms e envia um único snapshot completo', () => {
    autosave.change({ nota: 1 });
    vi.advanceTimersByTime(100);
    autosave.change({ nota: 2 });
    vi.advanceTimersByTime(100);
    autosave.change({ nota: 3, texto: 'final' });
    vi.advanceTimersByTime(299);
    expect(sent).toHaveLength(0);

    vi.advanceTimersByTime(1);

    expect(sent).toEqual([{ operationId: 'op-1', expectedRevision: 0, snapshot: { nota: 3, texto: 'final' } }]);
    expect(autosave.status()).toBe('saving');
  });

  it('mostra Salvo somente após a resposta do servidor e avança a revisão', () => {
    autosave.change({ nota: 4 });
    vi.advanceTimersByTime(300);
    expect(autosave.status()).toBe('saving');
    expect(autosave.savedAt()).toBeNull();

    responses[0].next({ revision: 1, savedAt: '2026-10-06T12:30:00Z' });
    responses[0].complete();

    expect(autosave.status()).toBe('saved');
    expect(autosave.savedAt()).toBe('2026-10-06T12:30:00Z');
    expect(autosave.revision).toBe(1);

    autosave.change({ nota: 5 });
    vi.advanceTimersByTime(300);
    expect(sent[1]).toEqual({ operationId: 'op-2', expectedRevision: 1, snapshot: { nota: 5 } });
  });

  it('não envia em paralelo: mudança durante o envio sai depois, com a revisão nova', () => {
    autosave.change({ nota: 1 });
    vi.advanceTimersByTime(300);
    autosave.change({ nota: 2 });
    vi.advanceTimersByTime(300);
    expect(sent).toHaveLength(1);

    responses[0].next({ revision: 1, savedAt: '2026-10-06T12:30:00Z' });
    responses[0].complete();

    expect(sent).toHaveLength(2);
    expect(sent[1].expectedRevision).toBe(1);
    expect(sent[1].snapshot).toEqual({ nota: 2 });
  });

  it('conflito 409 pausa o autosave até recarregar', () => {
    autosave.change({ nota: 1 });
    vi.advanceTimersByTime(300);
    responses[0].error(new HttpErrorResponse({ status: 409 }));

    expect(autosave.status()).toBe('conflict');
    autosave.change({ nota: 2 });
    vi.advanceTimersByTime(1000);
    expect(sent).toHaveLength(1);
  });

  it('erro de rede mantém a escolha e Tentar novamente reenvia com o mesmo operationId', () => {
    autosave.change({ nota: 1 });
    vi.advanceTimersByTime(300);
    responses[0].error(new HttpErrorResponse({ status: 0 }));

    expect(autosave.status()).toBe('error');
    expect(autosave.hasPending()).toBe(true);
    autosave.retry();

    expect(sent).toHaveLength(2);
    expect(sent[1]).toEqual(sent[0]);
  });

  it('mudança depois de um erro reenvia primeiro o pedido que falhou, com o mesmo operationId', () => {
    autosave.change({ nota: 1 });
    vi.advanceTimersByTime(300);
    responses[0].error(new HttpErrorResponse({ status: 0 }));

    autosave.change({ nota: 2 });
    vi.advanceTimersByTime(300);

    expect(sent[1]).toEqual(sent[0]);
    responses[1].next({ revision: 1, savedAt: '2026-10-06T12:32:00Z' });
    responses[1].complete();
    expect(sent[2]).toEqual({ operationId: 'op-2', expectedRevision: 1, snapshot: { nota: 2 } });
  });

  it('conflito continua contando como pendência para a guarda de navegação', () => {
    autosave.change({ nota: 1 });
    vi.advanceTimersByTime(300);
    responses[0].error(new HttpErrorResponse({ status: 409 }));

    expect(autosave.hasPending()).toBe(true);
  });

  it('flush envia imediatamente e só resolve após a confirmação', async () => {
    autosave.change({ nota: 3 });
    let done = false;
    const flushed = autosave.flush().then(() => (done = true));
    expect(sent).toHaveLength(1);
    await Promise.resolve();
    expect(done).toBe(false);

    responses[0].next({ revision: 1, savedAt: '2026-10-06T12:31:00Z' });
    responses[0].complete();
    await flushed;

    expect(done).toBe(true);
    expect(autosave.hasPending()).toBe(false);
  });

  it('flush rejeita quando o envio falha', async () => {
    const failing = new Autosave<Draft>(() => throwError(() => new HttpErrorResponse({ status: 500 })), 0, 300);
    failing.change({ nota: 1 });

    await expect(failing.flush()).rejects.toBeTruthy();
    expect(failing.status()).toBe('error');
    failing.dispose();
  });
});
