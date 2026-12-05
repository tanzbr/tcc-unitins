import { DatePipe, JsonPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { finalize } from 'rxjs';

import { alertLevelLabel, alertLevelTone } from '../../core/workspace/alert-level';
import {
  AlertDetail,
  AlertService,
  Decision,
  DecisionRequest,
  LIVE_RUN,
  RecommendationView,
} from './alert.service';
import { VectorContextPanelComponent } from './vector-context-panel/vector-context-panel.component';

@Component({
  selector: 'app-alert-detail',
  imports: [
    DatePipe,
    JsonPipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    CdkTrapFocus,
    VectorContextPanelComponent,
  ],
  templateUrl: './alert-detail.component.html',
  styleUrl: './alert-detail.component.scss',
})
export class AlertDetailComponent implements OnInit {
  private readonly alerts = inject(AlertService);
  private readonly route = inject(ActivatedRoute);

  readonly detail = signal<AlertDetail | null>(null);
  readonly selectedRun = signal<string | null>(null);
  readonly loadError = signal('');
  readonly loading = signal(false);
  readonly decisionError = signal('');
  readonly submitting = signal(false);
  readonly approvalConfirmationOpen = signal(false);
  readonly rejectionJustification = new FormControl('', { nonNullable: true });
  readonly justificationValue = toSignal(this.rejectionJustification.valueChanges, {
    initialValue: '',
  });
  readonly alertLevelLabel = alertLevelLabel;
  readonly alertLevelTone = alertLevelTone;
  readonly liveRun = LIVE_RUN;

  readonly recommendation = computed<RecommendationView | null>(() => {
    const recommendations = this.detail()?.recommendations ?? [];
    return (
      recommendations.find((item) => item.runLabel === this.selectedRun()) ??
      recommendations[0] ??
      null
    );
  });
  readonly canDecide = computed(() => {
    const recommendation = this.recommendation();
    return (
      recommendation !== null &&
      recommendation.runLabel === LIVE_RUN &&
      recommendation.state === 'AGUARDANDO' &&
      recommendation.decision === null
    );
  });
  readonly canReject = computed(
    () => !this.submitting() && this.justificationValue().trim().length > 0,
  );
  private alertId: string | null = null;

  ngOnInit(): void {
    this.alertId = this.route.snapshot.paramMap.get('id');
    this.reload();
  }

  reload(): void {
    if (!this.alertId) return;

    this.loading.set(true);
    this.loadError.set('');
    this.detail.set(null);
    this.alerts
      .detail(this.alertId)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (detail) => {
          this.detail.set(detail);
          if (!detail.recommendations.some((item) => item.runLabel === this.selectedRun())) {
            this.selectedRun.set(detail.recommendations[0]?.runLabel ?? null);
          }
        },
        error: () => this.loadError.set('Não foi possível carregar o alerta.'),
      });
  }

  selectRun(runLabel: string): void {
    this.selectedRun.set(runLabel);
    this.decisionError.set('');
  }

  approve(): void {
    if (!this.canDecide() || this.submitting()) return;
    this.decisionError.set('');
    this.approvalConfirmationOpen.set(true);
    queueMicrotask(() => document.getElementById('approval-confirmation-dialog')?.focus());
  }

  cancelApproval(): void {
    if (!this.submitting()) this.approvalConfirmationOpen.set(false);
  }

  onApprovalDialogKeydown(event: KeyboardEvent): void {
    if (event.key !== 'Escape') return;
    event.preventDefault();
    this.cancelApproval();
  }

  confirmApproval(): void {
    const recommendation = this.recommendation();
    if (!recommendation || !this.canDecide() || !this.approvalConfirmationOpen()) return;
    this.approvalConfirmationOpen.set(false);
    this.submitDecision(recommendation.id, { resultado: 'APROVADA', justificativa: null });
  }

  reject(): void {
    const recommendation = this.recommendation();
    const justification = this.rejectionJustification.value.trim();
    if (!recommendation || !this.canDecide()) return;
    if (!justification) {
      this.decisionError.set('Informe a justificativa da rejeição.');
      return;
    }
    this.submitDecision(recommendation.id, { resultado: 'REJEITADA', justificativa: justification });
  }

  private submitDecision(recommendationId: string, request: DecisionRequest): void {
    if (this.submitting()) return;

    this.submitting.set(true);
    this.rejectionJustification.disable();
    this.decisionError.set('');
    this.alerts
      .decide(recommendationId, request)
      .pipe(
        finalize(() => {
          this.submitting.set(false);
          this.rejectionJustification.enable();
        }),
      )
      .subscribe({
        next: (decision) => this.applyDecision(recommendationId, decision),
        error: () => this.decisionError.set('Não foi possível registrar a decisão.'),
      });
  }

  private applyDecision(recommendationId: string, decision: Decision): void {
    this.detail.update((current) =>
      current
        ? {
            ...current,
            recommendations: current.recommendations.map((item) =>
              item.id === recommendationId ? { ...item, decision } : item,
            ),
          }
        : current,
    );
  }
}
