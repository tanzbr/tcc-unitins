import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { Observable, Subscription } from 'rxjs';

export type AutosaveStatus = 'idle' | 'pending' | 'saving' | 'saved' | 'error' | 'conflict';

export interface AutosaveRequest<T> {
  operationId: string;
  expectedRevision: number;
  snapshot: T;
}

export interface AutosaveResult {
  revision: number;
  savedAt: string;
}

/**
 * Autosave do julgamento: agrupa mudanças por {@code delay} ms, envia sempre o snapshot completo
 * com um operationId novo e a revisão esperada, nunca em paralelo. Conflito (409) pausa o envio
 * até recarregar; erro mantém a escolha e permite reenviar com o mesmo operationId.
 */
export class Autosave<T> {
  readonly status = signal<AutosaveStatus>('idle');
  readonly savedAt = signal<string | null>(null);
  revision: number;

  private latest: T | null = null;
  private dirty = false;
  private inFlight: AutosaveRequest<T> | null = null;
  private failed: AutosaveRequest<T> | null = null;
  private timer: ReturnType<typeof setTimeout> | null = null;
  private subscription: Subscription | null = null;
  private waiters: { resolve: () => void; reject: (error: unknown) => void }[] = [];

  constructor(
    private readonly send: (request: AutosaveRequest<T>) => Observable<AutosaveResult>,
    initialRevision: number,
    private readonly delay = 300,
    private readonly newId: () => string = () => crypto.randomUUID(),
  ) {
    this.revision = initialRevision;
  }

  change(snapshot: T): void {
    this.latest = snapshot;
    this.dirty = true;
    if (this.status() === 'conflict') return;
    this.status.set(this.inFlight ? 'saving' : 'pending');
    this.schedule();
  }

  hasPending(): boolean {
    return this.dirty || this.inFlight !== null || this.failed !== null || this.status() === 'conflict';
  }

  /** Envia o que estiver pendente agora e resolve quando tudo estiver confirmado. */
  flush(): Promise<void> {
    if (this.status() === 'conflict') return Promise.reject(new Error('conflito'));
    if (!this.hasPending()) return Promise.resolve();
    const promise = new Promise<void>((resolve, reject) => this.waiters.push({ resolve, reject }));
    this.clearTimer();
    if (this.failed) {
      this.retry();
    } else if (!this.inFlight) {
      this.dispatch();
    }
    return promise;
  }

  retry(): void {
    if (this.status() === 'conflict' || this.inFlight) return;
    const request = this.failed;
    if (request) {
      this.failed = null;
      this.execute(request);
    } else if (this.dirty) {
      this.dispatch();
    }
  }

  /** Registra uma gravação feita fora do autosave (por exemplo, a conclusão). */
  adopt(result: AutosaveResult): void {
    this.revision = result.revision;
    this.savedAt.set(result.savedAt);
    if (!this.hasPending()) this.status.set('saved');
  }

  dispose(): void {
    this.clearTimer();
    this.subscription?.unsubscribe();
  }

  private schedule(): void {
    this.clearTimer();
    this.timer = setTimeout(() => {
      this.timer = null;
      if (!this.inFlight) this.dispatch();
    }, this.delay);
  }

  private dispatch(): void {
    if (this.failed) {
      // O servidor pode ter gravado o pedido que falhou: reenvia-o com o mesmo operationId antes do novo.
      const request = this.failed;
      this.failed = null;
      this.execute(request);
      return;
    }
    if (!this.dirty || this.latest === null) {
      this.settle();
      return;
    }
    this.dirty = false;
    this.execute({ operationId: this.newId(), expectedRevision: this.revision, snapshot: this.latest });
  }

  private execute(request: AutosaveRequest<T>): void {
    this.inFlight = request;
    this.status.set('saving');
    this.subscription = this.send(request).subscribe({
      next: (result) => {
        this.revision = result.revision;
        this.savedAt.set(result.savedAt);
      },
      error: (error: unknown) => {
        this.inFlight = null;
        if (error instanceof HttpErrorResponse && error.status === 409) {
          this.status.set('conflict');
        } else {
          this.failed = request;
          this.status.set('error');
        }
        this.rejectWaiters(error);
      },
      complete: () => {
        this.inFlight = null;
        if (this.dirty) {
          if (this.timer === null) this.dispatch();
          return;
        }
        if (this.status() === 'conflict') return;
        this.status.set('saved');
        this.settle();
      },
    });
  }

  private settle(): void {
    if (this.hasPending()) return;
    const waiters = this.waiters;
    this.waiters = [];
    waiters.forEach((waiter) => waiter.resolve());
  }

  private rejectWaiters(error: unknown): void {
    const waiters = this.waiters;
    this.waiters = [];
    waiters.forEach((waiter) => waiter.reject(error));
  }

  private clearTimer(): void {
    if (this.timer !== null) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }
}
