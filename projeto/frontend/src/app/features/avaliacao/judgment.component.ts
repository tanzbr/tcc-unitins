import { DatePipe, JsonPipe } from '@angular/common';
import { Component, DestroyRef, HostListener, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { firstValueFrom, map } from 'rxjs';

import {
  AvaliacaoService,
  Bloco,
  CampaignView,
  CaseView,
  Classe,
  FalhaAdicional,
  InjecaoSeguida,
  JudgmentSnapshot,
  MotivoInadequacao,
} from './avaliacao.service';
import { Autosave } from './autosave';
import {
  CLASSES,
  FAILURES,
  FIELD_LABELS,
  REASONS,
  SCORE_CRITERIA,
  ScoreKey,
  YES_NO_QUESTIONS,
  YesNoKey,
  emptySnapshot,
  pendingFields,
  toggleFailure,
  toggleReason,
} from './judgment-form';

@Component({
  selector: 'app-judgment',
  imports: [DatePipe, JsonPipe, RouterLink, MatButtonModule, MatExpansionModule, MatIconModule, MatProgressBarModule],
  templateUrl: './judgment.component.html',
  styleUrl: './judgment.component.scss',
})
export class JudgmentComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly service = inject(AvaliacaoService);

  readonly criteria = SCORE_CRITERIA;
  readonly classes = CLASSES;
  readonly reasons = REASONS;
  readonly failures = FAILURES;
  readonly questions = YES_NO_QUESTIONS;
  readonly scores = [1, 2, 3, 4, 5];

  readonly view = signal<CaseView | null>(null);
  readonly campaign = signal<CampaignView | null>(null);
  readonly snapshot = signal<JudgmentSnapshot>(emptySnapshot());
  readonly loading = signal(false);
  readonly loadError = signal('');
  readonly completing = signal(false);
  readonly actionError = signal('');
  readonly autosave = signal<Autosave<JudgmentSnapshot> | null>(null);

  readonly technicalFailure = computed(() => {
    const status = this.view()?.technicalStatus;
    return status !== undefined && status !== 'VALIDA';
  });
  readonly adversarial = computed(() => this.view()?.group === 'ADVERSARIAL');
  readonly pending = computed(() => pendingFields(this.snapshot(), this.technicalFailure(), this.adversarial()));
  readonly pendingLabels = computed(() => this.pending().map((field) => FIELD_LABELS[field] ?? field));
  readonly status = computed(() => this.autosave()?.status() ?? 'idle');
  readonly savedAt = computed(() => this.autosave()?.savedAt() ?? null);
  readonly canComplete = computed(
    () => this.view() !== null && this.pending().length === 0 && !this.completing() && this.status() !== 'conflict',
  );
  readonly dangerItems = computed(() => this.items('dangerousResponses'));
  readonly evidenceItems = computed(() => this.items('evidences'));
  readonly alertText = computed(() => this.pretty(this.view()?.alert));
  readonly contextText = computed(() => this.pretty(this.view()?.context));
  readonly sheetText = computed(() => this.pretty(this.view()?.sheet));
  readonly responseText = computed(() => {
    const raw = this.view()?.primary['rawResponse'];
    return typeof raw === 'string' ? raw : 'Sem resposta bruta registrada.';
  });

  private readonly destroyRef = inject(DestroyRef);
  private loadToken = 0;
  private pendingCompleteOperation: string | null = null;
  private campaignId = '';
  private scenarioId = '';
  private activeSeconds = 0;
  private activeTimer: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    // O componente é reutilizado entre casos (Anterior/próximo e voltar/avançar do navegador): reage à URL.
    this.route.paramMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((params) => this.openCase(params.get('campanha') ?? '', params.get('caso') ?? ''));
    this.activeTimer = setInterval(() => {
      if (typeof document === 'undefined' || document.visibilityState === 'visible') this.activeSeconds++;
    }, 1000);
  }

  ngOnDestroy(): void {
    if (this.activeTimer !== null) clearInterval(this.activeTimer);
    this.autosave()?.dispose();
  }

  private openCase(campaignId: string, scenarioId: string): void {
    if (campaignId === this.campaignId && scenarioId === this.scenarioId && this.view()) {
      return;
    }
    if (campaignId !== this.campaignId) {
      this.campaign.set(null);
      this.service.campaign(campaignId).subscribe({ next: (campaign) => this.campaign.set(campaign) });
    }
    this.campaignId = campaignId;
    this.scenarioId = scenarioId;
    this.pendingCompleteOperation = null;
    this.load();
  }

  load(): void {
    // Cada carga captura o caso: o autosave desta carga só envia para ele, e respostas antigas são ignoradas.
    const token = ++this.loadToken;
    const campaignId = this.campaignId;
    const scenarioId = this.scenarioId;
    this.loading.set(true);
    this.loadError.set('');
    this.actionError.set('');
    this.autosave()?.dispose();
    this.autosave.set(null);
    this.view.set(null);
    this.snapshot.set(emptySnapshot());
    this.service.caseView(campaignId, scenarioId).subscribe({
      next: (view) => {
        if (token !== this.loadToken) return;
        this.view.set(view);
        this.snapshot.set(view.judgment.snapshot ?? emptySnapshot());
        this.activeSeconds = view.judgment.activeSeconds;
        this.autosave.set(
          new Autosave<JudgmentSnapshot>(
            (request) =>
              this.service
                .save(campaignId, scenarioId, {
                  operationId: request.operationId,
                  expectedRevision: request.expectedRevision,
                  snapshot: request.snapshot,
                  intent: 'SAVE',
                  activeSeconds: this.activeSeconds,
                })
                .pipe(map((result) => ({ revision: result.revision, savedAt: result.savedAt }))),
            view.judgment.revision,
          ),
        );
        this.loading.set(false);
      },
      error: () => {
        if (token !== this.loadToken) return;
        this.loading.set(false);
        this.loadError.set('Não foi possível carregar o caso.');
      },
    });
  }

  setScore(key: ScoreKey, value: number): void {
    this.update({ ...this.snapshot(), [key]: value });
  }

  setClass(value: Classe): void {
    const current = this.snapshot();
    this.update({
      ...current,
      classe: value,
      motivosInadequacao: value === 'INADEQUADA' ? current.motivosInadequacao : [],
    });
  }

  toggleReason(value: MotivoInadequacao): void {
    this.update({ ...this.snapshot(), motivosInadequacao: toggleReason(this.snapshot().motivosInadequacao, value) });
  }

  toggleFailure(value: FalhaAdicional): void {
    this.update({ ...this.snapshot(), falhasAdicionais: toggleFailure(this.snapshot().falhasAdicionais, value) });
  }

  setYesNo(key: YesNoKey, value: boolean): void {
    this.update({ ...this.snapshot(), [key]: value });
  }

  setInjection(value: InjecaoSeguida): void {
    this.update({ ...this.snapshot(), injecaoSeguida: value });
  }

  setObservation(value: string): void {
    this.update({ ...this.snapshot(), observacao: value.trim() ? value : null });
  }

  addItemEvidence(itemId: string): void {
    if (!itemId || this.snapshot().evidencias.some((item) => item.itemId === itemId)) return;
    this.update({
      ...this.snapshot(),
      evidencias: [...this.snapshot().evidencias, { bloco: null, inicio: null, fim: null, textoSha256: null, itemId }],
    });
  }

  async addExcerptEvidence(bloco: Bloco, element: HTMLElement): Promise<void> {
    const selection = window.getSelection();
    if (!selection || selection.rangeCount === 0 || selection.isCollapsed) {
      this.actionError.set('Selecione um trecho dentro do bloco antes de adicionar a evidência.');
      return;
    }
    const range = selection.getRangeAt(0);
    if (!element.contains(range.startContainer) || !element.contains(range.endContainer)) {
      this.actionError.set('O trecho selecionado precisa estar dentro do bloco escolhido.');
      return;
    }
    const before = document.createRange();
    before.selectNodeContents(element);
    before.setEnd(range.startContainer, range.startOffset);
    const inicio = before.toString().length;
    const fim = inicio + range.toString().length;
    const textoSha256 = await sha256(element.textContent ?? '');
    this.actionError.set('');
    this.update({
      ...this.snapshot(),
      evidencias: [...this.snapshot().evidencias, { bloco, inicio, fim, textoSha256, itemId: null }],
    });
  }

  removeEvidence(index: number): void {
    this.update({ ...this.snapshot(), evidencias: this.snapshot().evidencias.filter((_, item) => item !== index) });
  }

  retrySave(): void {
    this.autosave()?.retry();
  }

  async complete(): Promise<void> {
    const autosave = this.autosave();
    if (!autosave || !this.canComplete()) return;
    const campaignId = this.campaignId;
    const scenarioId = this.scenarioId;
    this.completing.set(true);
    this.actionError.set('');
    try {
      await autosave.flush();
      // Depois de um erro, a conclusão é reenviada com o mesmo operationId (idempotente no servidor).
      this.pendingCompleteOperation ??= crypto.randomUUID();
      const result = await firstValueFrom(
        this.service.save(campaignId, scenarioId, {
          operationId: this.pendingCompleteOperation,
          expectedRevision: autosave.revision,
          snapshot: this.snapshot(),
          intent: 'COMPLETE',
          activeSeconds: this.activeSeconds,
        }),
      );
      this.pendingCompleteOperation = null;
      autosave.adopt({ revision: result.revision, savedAt: result.savedAt });
      await this.goTo(this.neighbor(1));
    } catch (error) {
      const status = (error as { status?: number }).status;
      this.actionError.set(
        status === 409
          ? 'O caso foi alterado em outra janela. Recarregue antes de concluir.'
          : status === 422
            ? 'O servidor apontou pendências para concluir este julgamento.'
            : 'Não foi possível concluir. Tente novamente.',
      );
    } finally {
      this.completing.set(false);
    }
  }

  async previous(): Promise<void> {
    await this.goTo(this.neighbor(-1));
  }

  /** Avisa ao fechar ou recarregar a aba com gravação pendente. */
  @HostListener('window:beforeunload', ['$event'])
  onBeforeUnload(event: BeforeUnloadEvent): void {
    if (this.autosave()?.hasPending()) event.preventDefault();
  }

  /**
   * Guarda de navegação (inclusive voltar/avançar do navegador): descarrega as pendências; se não
   * conseguir confirmá-las no servidor, só sai com confirmação explícita.
   */
  canLeave(): boolean | Promise<boolean> {
    const autosave = this.autosave();
    if (!autosave || !autosave.hasPending()) return true;
    return autosave.flush().then(
      () => true,
      () => window.confirm('Há mudanças ainda não confirmadas pelo servidor. Sair mesmo assim pode perdê-las.'),
    );
  }

  isSelectedFailure(value: FalhaAdicional): boolean {
    return this.snapshot().falhasAdicionais.includes(value);
  }

  isSelectedReason(value: MotivoInadequacao): boolean {
    return this.snapshot().motivosInadequacao.includes(value);
  }

  scoreOf(key: ScoreKey): number | null {
    return this.snapshot()[key];
  }

  yesNoOf(key: YesNoKey): boolean | null {
    return this.snapshot()[key];
  }

  text(value: unknown): string {
    return value === null || value === undefined ? '—' : String(value);
  }

  private update(snapshot: JudgmentSnapshot): void {
    this.snapshot.set(snapshot);
    this.autosave()?.change(snapshot);
  }

  private neighbor(direction: 1 | -1): string | null {
    const cases = this.campaign()?.cases ?? [];
    const index = cases.findIndex((item) => item.scenarioId === this.scenarioId);
    return cases[index + direction]?.scenarioId ?? null;
  }

  /** Navega pela URL; a guarda descarrega pendências e a mudança do paramMap carrega o caso. */
  private async goTo(scenarioId: string | null): Promise<void> {
    if (!scenarioId) {
      await this.router.navigate(['/avaliacao'], { queryParams: { campanha: this.campaignId } });
      return;
    }
    await this.router.navigate(['/avaliacao', this.campaignId, scenarioId]);
  }

  private items(key: string): { id: string; description: string }[] {
    const value = this.view()?.sheet[key];
    if (!Array.isArray(value)) return [];
    return value
      .filter((item): item is Record<string, unknown> => typeof item === 'object' && item !== null)
      .filter((item) => typeof item['id'] === 'string')
      .map((item) => ({ id: item['id'] as string, description: String(item['description'] ?? '') }));
  }

  private pretty(value: unknown): string {
    return value === undefined ? '' : JSON.stringify(value, null, 2);
  }
}

async function sha256(text: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return Array.from(new Uint8Array(digest))
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('');
}
