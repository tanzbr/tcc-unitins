import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

import { RetrievedCase } from '../alert.service';

@Component({
  selector: 'app-vector-context-panel',
  imports: [DatePipe, DecimalPipe, MatIconModule],
  template: `
    <section class="surface-panel vector-context" aria-labelledby="vector-context-title">
      <header>
        <mat-icon>difference</mat-icon>
        <div>
          <h2 id="vector-context-title">Contexto histórico recuperado</h2>
          <p>Casos do conjunto histórico fixo enviados ao modelo, por similaridade.</p>
        </div>
      </header>
      <p class="causality-notice">Similaridade não implica causalidade.</p>

      @for (caseItem of cases(); track caseItem.alertId) {
        <article class="historical-case">
          <p class="case-summary">{{ caseItem.factualSummary }}</p>
          <dl>
            <div>
              <dt>ID do caso</dt>
              <dd>{{ caseItem.alertId }}</dd>
            </div>
            <div>
              <dt>Escore de similaridade</dt>
              <dd>{{ caseItem.score | number: '1.2-2' }}</dd>
            </div>
            <div>
              <dt>Ocorrido em</dt>
              <dd>{{ caseItem.occurredAt | date: 'medium' }}</dd>
            </div>
            <div>
              <dt>Decisão anterior</dt>
              <dd>{{ caseItem.previousDecision || 'Não registrada' }}</dd>
            </div>
            @if (caseItem.previousAction) {
              <div>
                <dt>Ação anterior</dt>
                <dd>{{ caseItem.previousAction }}</dd>
              </div>
            }
          </dl>
        </article>
      } @empty {
        <p class="empty-context">Nenhum caso histórico semelhante foi recuperado.</p>
      }
    </section>
  `,
  styles: `
    .vector-context { padding: 1.25rem; }
    header { display: flex; align-items: flex-start; gap: 0.6rem; margin-bottom: 0.75rem; }
    header mat-icon { color: var(--app-primary); }
    h2 { margin: 0; font-size: 1rem; font-weight: 500; }
    header p, .empty-context { margin: 0.2rem 0 0; color: var(--app-muted); font-size: 0.8rem; }
    .causality-notice { margin: 0 0 1rem; padding: 0.75rem; border-radius: var(--app-radius-sm); background: var(--app-primary-container); color: var(--app-primary); font-size: 0.82rem; }
    .historical-case { padding: 0.85rem 0; border-top: 1px solid var(--app-border); }
    .case-summary { margin: 0 0 0.6rem; }
    .historical-case dl { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.75rem 1rem; margin: 0; }
    .historical-case div { display: grid; gap: 0.2rem; }
    dt { color: var(--app-muted); font-size: 0.72rem; }
    dd { margin: 0; overflow-wrap: anywhere; }
    @media (max-width: 767px) { .historical-case dl { grid-template-columns: 1fr; } }
  `,
})
export class VectorContextPanelComponent {
  readonly cases = input<readonly RetrievedCase[]>([]);
}
